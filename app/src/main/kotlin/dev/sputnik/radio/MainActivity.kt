package dev.sputnik.radio

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.MediaStore
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Asked at every request, so the switch under Settings › Security takes effect without a restart. */
private var plainStreams: () -> Boolean = { false }
private val feeds by lazy { BroadcasterFeeds(plain = { plainStreams() }) }
private val browser by lazy { RadioBrowser(plain = { plainStreams() }) }
private val podcastDirectory by lazy { PodcastDirectory(plain = { plainStreams() }) }

/** Where podcasts come from. Tests replace it so that no test depends on the network. */
internal var podcastSource: () -> PodcastCatalog = { podcastDirectory }

/** Where stations come from. Tests replace these so that no test depends on the network. */
internal var stationSources: () -> StationDirectory = { CombinedDirectory(listOf(feeds, browser)) }
internal var stationLookup: () -> StationLookup = {
    StationLookup { id -> if (id.startsWith(OFFICIAL)) feeds.byId(id) else browser.byId(id) }
}

/**
 * The player is let go while the app is out of sight, and found again a moment after its return. Until then what was
 * last known stays on display, so that the open player does not close behind the listener's back.
 */
@Composable
internal fun stillKnown(playback: Playback?): Playback {
    val last = remember { mutableStateOf(Playback(connected = false)) }
    if (playback != null) SideEffect { last.value = playback }
    return playback ?: last.value.copy(connected = false)
}

class MainActivity : AppCompatActivity() {
    private val model by viewModels<RadioModel> {
        viewModelFactory {
            initializer {
                val policy = ListeningPreferences(applicationContext)
                plainStreams = { policy.plain }
                val directory = stationSources()
                RadioModel(
                    directory, LocalFavorites(applicationContext), featuredStations,
                    queries = LocalRecents(applicationContext),
                    resolve = ResolveStream(HttpStreamProbe(), plain = { policy.plain })::resolve,
                    popular = directory,
                    cache = LocalCatalog(applicationContext),
                    country = Locale.getDefault().country,
                    appearance = LocalAppearance(applicationContext),
                    shelves = LocalShelves(applicationContext),
                    lookup = stationLookup(),
                    searches = LocalSearches(applicationContext),
                    policy = policy,
                )
            }
        }
    }

    private var radio by mutableStateOf<RadioPlayer?>(null)
    private var bound = false
    private var pending: ((RadioPlayer) -> Unit)? = null
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val connected = (binder as PlaybackBinder).radio
            radio = connected
            pending?.invoke(connected)
            pending = null
        }

        override fun onServiceDisconnected(name: ComponentName) {
            radio = null
        }
    }

    /** A tap on a widget asks for a station; it starts as soon as the player is connected. */
    private fun playRequested(intent: Intent?) {
        if (intent?.action != PLAY_STATION) return
        val wanted = intent.getStringExtra(STATION_ID)
        intent.action = null
        val start: (RadioPlayer) -> Unit = { player ->
            resume(wanted, model.state.value.saved, player.state.value.listened)?.let { player.resume(it.queue, it.station) }
        }
        radio?.let(start) ?: run { pending = start }
    }

    /** "Play … on Sputnik", said to the phone's assistant. Without a name the last station comes back. */
    private fun spokenRequest(intent: Intent?) {
        if (intent?.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        val words = intent.getStringExtra(SearchManager.QUERY).orEmpty().trim()
        intent.action = null
        val start: (RadioPlayer) -> Unit = { player ->
            val listened = player.state.value.listened
            val known = model.state.value.saved
            if (words.isEmpty()) resume(null, known, listened)?.let { player.resume(it.queue, it.station) }
            else named(words, known + listened.stations + featuredStations).let { found -> found.firstOrNull()?.let { player.resume(found, it) } }
        }
        radio?.let(start) ?: run { pending = start }
    }

    /** A station link shared to the app, or opened with it, shows that station's card. */
    private fun linkReceived(intent: Intent?) {
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return
        intent?.action = null
        // A song shared from the recognition app becomes the current title; anything else is tried as a station link.
        sharedTrack(text)?.let { return radio?.command(Command.Recognized(it)) ?: Unit }
        model.openShared(text)
    }

    private var showPodcast by mutableStateOf<Podcast?>(null)

    /** A tap on a "new episodes" notification names a followed show; its page opens. */
    private fun podcastRequested(intent: Intent?) {
        if (intent?.action != OPEN_PODCAST) return
        val wanted = intent.getStringExtra(PODCAST_ID)
        intent.action = null
        showPodcast = LocalPodcasts(applicationContext).library.subscriptions.firstOrNull { it.podcast.id == wanted }?.podcast
    }

    private var showWarnings by mutableStateOf(false)

    private fun warningsRequested(intent: Intent?) {
        if (intent?.action != OPEN_WARNINGS) return
        intent.action = null
        showWarnings = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        playRequested(intent)
        spokenRequest(intent)
        linkReceived(intent)
        podcastRequested(intent)
        warningsRequested(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) playRequested(intent)
        if (savedInstanceState == null) spokenRequest(intent)
        if (savedInstanceState == null) linkReceived(intent)
        if (savedInstanceState == null) podcastRequested(intent)
        if (savedInstanceState == null) warningsRequested(intent)
        // A ringing alarm may show its buttons above the lock screen.
        if (intent?.action == SHOW_ALARM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        // Downloads follow the same rules as listening: no unencrypted addresses unless allowed, and the Wi-Fi and roaming limits.
        val listening = ListeningPreferences(applicationContext)
        val episodeFiles = LocalEpisodeFiles(applicationContext, plain = { listening.plain }, rules = { listening.profiles })
        val ownTranscripts = LocalOwnTranscripts(applicationContext, episodeFiles)
        val stationSites = StationSites(filesDir.resolve("station-sites.json"), { listening.siteInfo }, { listening.siteInfo = it }, { listening.plain })
        val newestEpisodes = LocalNewest(filesDir.resolve("newest-episodes.json"), podcastSource())
        val episodeNews = LocalEpisodeNews(applicationContext) { listening.profiles.wifiOnly }
        // The Wi-Fi rule may have changed since the check for new episodes was scheduled.
        episodeNews.schedule()
        // While the app is on screen; the player does the same while it plays.
        val warningWatch = WarningWatch.of(applicationContext)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    warningWatch.due()
                    delay(30_000)
                }
            }
        }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { LocalFavorites.changes.collect { model.reloadFavorites() } } }
        setContent {
            val warnings by warningWatch.state.collectAsStateWithLifecycle()
            val state = stillKnown(radio?.state?.collectAsStateWithLifecycle()?.value)
            RadioScreen(
                model = model,
                playback = state,
                onPlay = { station, stream ->
                    val queue = model.state.value.visible
                    val start: (RadioPlayer) -> Unit = { it.start(queue, station, stream) }
                    radio?.let(start) ?: run { pending = start }
                },
                onToggle = { radio?.command(Command.Toggle) },
                onStop = { radio?.command(Command.Stop) },
                onLanguage = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it)) },
                command = { radio?.command(it) },
                podcasts = podcastSource(),
                episodeFiles = episodeFiles,
                ownTranscripts = ownTranscripts,
                live = LocalLiveCaptions.of(applicationContext),
                pages = stationSites,
                newestEpisodes = newestEpisodes,
                downloadPlace = episodeFiles,
                episodeNews = episodeNews,
                showPodcast = showPodcast,
                podcastShown = { showPodcast = null },
                warnings = warnings,
                chooseDistrict = warningWatch::choose,
                warningText = warningWatch::text,
                showWarnings = showWarnings,
                warningsShown = { showWarnings = false },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        val intent = Intent(this, PlaybackService::class.java).setAction(LOCAL_PLAYBACK)
        bound = bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    override fun onStop() {
        StationShortcuts.publish(applicationContext, model.state.value.let { it.shelves.arrange(it.saved) })
        PlayerWidget.redraw(this)
        if (bound) unbindService(connection)
        bound = false
        radio = null
        pending = null
        super.onStop()
    }
}
