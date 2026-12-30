package dev.sputnik.radio

import android.net.Uri
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService

fun Station.mediaItem(stream: Stream): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(stream.url)
    // A TV or speaker that takes over needs to be told the type; the phone's own player only acts on it for HLS.
    .setMimeType(stream.mediaType().let { if (it == "application/x-mpegURL") MimeTypes.APPLICATION_M3U8 else it })
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(name).setStation(name)
            .apply { if (logo.isNotEmpty()) setArtworkUri(Uri.parse(logo)) }
            .build(),
    )
    .build()

/** An episode in the player: where the listener is, how long it is, and how fast it plays. */
data class EpisodeOnAir(val podcast: Podcast, val episode: Episode, val positionMs: Long, val durationMs: Long?, val speed: Float)

data class Playback(
    val stationId: String? = null,
    val title: String = "",
    val active: Boolean = false,
    val buffering: Boolean = false,
    val error: Boolean = false,
    val connected: Boolean = true,
    val station: Station? = null,
    val stream: Stream? = null,
    val blocked: Block? = null,
    val remainingMs: Long? = null,
    val profiles: Profiles = Profiles(),
    val pinned: Boolean = false,
    val connection: Connection? = null,
    val canSkip: Boolean = false,
    val detectedKbps: Int? = null,
    val failure: Failure? = null,
    val retry: Int? = null,
    val track: Track? = null,
    val history: TrackHistory = TrackHistory(),
    val songs: Songs = Songs(),
    val listened: ListeningHistory = ListeningHistory(),
    val technical: Technical = Technical(),
    val data: DataUse = DataUse(),
    val dataWarning: Boolean = false,
    val troubled: Set<String> = emptySet(),
    /** The TV or speaker that is playing instead of the phone, if any. */
    val castDevice: String? = null,
    /** Shows the listener follows and how far they got in their episodes. */
    val podcasts: PodcastLibrary = PodcastLibrary(),
    /** The episode that is loaded instead of a live station, with the place in it. */
    val episode: EpisodeOnAir? = null,
    /** Whether Android may write captions for what Sputnik plays. */
    val captions: Boolean = true,
    /** Whether all stations are brought to the same loudness. */
    val evenSound: Boolean = true,
    val news: NewsWish = NewsWish(),
    /** While the news are on: the station it goes back to, and when. */
    val newsHome: Station? = null,
    val newsLeftMs: Long? = null,
)

@androidx.annotation.OptIn(UnstableApi::class)
private fun Player.audioFormat(): Format? =
    currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        ?.let { group -> (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) }

@androidx.annotation.OptIn(UnstableApi::class)
fun Player.snapshot() = Playback(
    detectedKbps = audioFormat()?.averageBitrate?.takeIf { it >= 1000 }?.div(1000),
    technical = audioFormat().let { format ->
        Technical(
            format = format?.sampleMimeType,
            channels = format?.channelCount?.takeIf { it > 0 },
            sampleRate = format?.sampleRate?.takeIf { it > 0 },
            bufferedMs = totalBufferedDuration.takeIf { currentMediaItem != null },
        )
    },
    stationId = currentMediaItem?.mediaId,
    title = currentMediaItem?.mediaMetadata?.title?.toString().orEmpty(),
    active = playWhenReady && playerError == null && playbackState != Player.STATE_ENDED,
    buffering = playbackState == Player.STATE_BUFFERING,
    error = playerError != null,
)

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private lateinit var session: MediaLibrarySession
    private val aside = Executors.newSingleThreadExecutor()
    private lateinit var radio: RadioPlayer
    private lateinit var controls: StationControls
    private var shownButtons: List<Any?>? = null

    private fun pressed(button: CarButton) {
        when (button) {
            CarButton.BACK -> radio.command(Command.Jump(-15_000))
            CarButton.ON -> radio.command(Command.Jump(30_000))
            CarButton.STAR -> {
                val station = radio.state.value.takeIf { it.episode == null }?.station ?: return
                val kept = LocalFavorites(this)
                val saved = kept.load()
                kept.save(if (saved.any { it.id == station.id }) saved.filterNot { it.id == station.id } else saved + station)
                tellOutside()
            }
        }
    }

    /** Brings the song and the buttons of car displays and the lock screen up to date when they changed. */
    private fun tellOutside() {
        controls.tellSong()
        val state = radio.state.value
        val now = listOf(state.station?.id, state.episode != null, LocalFavorites.changes.value)
        if (now == shownButtons) return
        shownButtons = now
        session.setMediaButtonPreferences(carButtons(state, LocalFavorites(this).load().any { it.id == state.station?.id }, ::getString))
        session.notifyChildrenChanged(CarLibrary.FAVORITES, Int.MAX_VALUE, null)
    }
    private lateinit var connectivity: ConnectivityManager
    private var release: () -> Unit = {}
    private val handler = Handler(Looper.getMainLooper())
    private val loaded = AtomicLong()

    /** Counts what the player downloads. Loading runs on other threads, so the sum is only handed over by the ticker. */
    private val counter = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            if (isNetwork) loaded.addAndGet(bytesTransferred.toLong())
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            radio.transferred(loaded.getAndSet(0))
            radio.tick()
            tellOutside()
            PlayerWidget.show(this@PlaybackService, radio.state.value.toWidgetView())
            // Asks every few minutes, and only when the listener has chosen a district.
            if (radio.state.value.active) WarningWatch.of(this@PlaybackService).due()
            handler.postDelayed(this, if ((radio.state.value.remainingMs ?: Long.MAX_VALUE) <= 15_000) 250 else 1000)
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (network == connectivity.activeNetwork) radio.connectionChanged(caps.toConnection())
        }

        override fun onLost(network: Network) {
            refreshNetwork()
        }
    }

    private fun refreshNetwork() {
        val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        radio.connectionChanged(caps?.toConnection())
    }

    override fun onCreate() {
        super.onCreate()
        val loading = ProfiledLoading()
        val policy = ListeningPreferences(this)
        val levels = LevelProcessor(LocalLevels(this))
        val live = LocalLiveCaptions.of(this)
        val player = ExoPlayer.Builder(this, OwnSoundPath(this, levels, SoundTap { live.ear }))
            .setLoadControl(loading)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, guardedHttp(counter) { policy.plain })))
            .setAudioAttributes(soundFor(policy.captions), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        // Wrapped so that one tap on the cast button moves playback to a TV or speaker and back.
        // Without Google Play services the phone simply plays on its own.
        val output: Player = runCatching {
            val remote = RemoteCastPlayer.Builder(this).setMediaItemConverter(RadioCastConverter()).build()
            CastPlayer.Builder(this).setLocalPlayer(player).setRemotePlayer(remote).build()
        }.getOrDefault(player)
        release = { if (output !== player) output.release(); player.release() }
        radio = RadioPlayer(
            output, ListeningPreferences(this), LocalTracks(this), LocalListening(this),
            podcasts = LocalPodcasts(this),
            savedCopy = LocalEpisodeFiles(this)::local,
            applyBuffer = { loading.profile = it },
            // On the phone's own player: a cast device's sound is never captioned here.
            applyCaptions = { player.setAudioAttributes(soundFor(it), true) },
            applyEvenSound = { levels.on = it },
            nextStation = { levels.expect(it); live.afresh() },
            castName = { CastSupport.deviceName(this) }, now = SystemClock::elapsedRealtime,
        )
        val library = carLibrary(policy)
        controls = StationControls(output, radio) { id ->
            library.chosen(id)?.let { radio.resume(it.stations, it.station) } ?: library.entry(id)?.let { radio.command(Command.PlayEpisode(it.podcast, it.episode)) }
        }
        session = MediaLibrarySession.Builder(this, controls, CarSession(
            packageName, library, aside,
            packagesOf = { uid -> packageManager.getPackagesForUid(uid)?.toList().orEmpty() }, press = ::pressed,
        )).build()
        addSession(session)
        connectivity = getSystemService(ConnectivityManager::class.java)
        connectivity.registerDefaultNetworkCallback(networkCallback, handler)
        refreshNetwork()
        PlaybackLink.commands = radio::command
        handler.post(ticker)
    }

    private fun carLibrary(policy: StreamPolicy): CarLibrary {
        fun drawing(name: Int) = Uri.parse("android.resource://$packageName/$name")
        val directory = PodcastDirectory({ policy.plain })
        return CarLibrary(
            CarNames(getString(R.string.app_name), getString(R.string.favorites), getString(R.string.library_heard), getString(R.string.podcasts), getString(R.string.downloaded), getString(R.string.new_episodes_title)),
            favorites = { LocalFavorites(this).load() }, heard = { radio.state.value.listened.stations }, podcasts = { radio.state.value.podcasts },
            kept = { LocalEpisodeFiles(this).let { files -> files.kept().filter { files.state(it.podcast, it.episode) == Saved.YES } } },
            fresh = { runCatching { NewestStorage.decode(filesDir.resolve("newest-episodes.json").readText()).open(radio.state.value.podcasts) }.getOrDefault(emptyList()) },
            episodes = directory::episodes, picture = { CarPictures.of(this, it) },
            icon = { name ->
                drawing(
                    when (name) {
                        "star" -> R.drawable.star_outline
                        "recent" -> R.drawable.history
                        "podcasts" -> R.drawable.podcasts
                        "new" -> R.drawable.genre_news
                        else -> R.drawable.downloaded
                    },
                )
            },
        )
    }

    override fun onBind(intent: Intent?): IBinder? =
        if (intent?.action == LOCAL_PLAYBACK) PlaybackBinder(radio) else super.onBind(intent)

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        connectivity.unregisterNetworkCallback(networkCallback)
        handler.removeCallbacksAndMessages(null)
        PlaybackLink.commands = null
        PlayerWidget.show(this, null)
        radio.release()
        removeSession(session)
        release()
        session.release()
        aside.shutdown()
        super.onDestroy()
    }
}

/**
 * Android's captions listen in on the sound an app plays. An app cannot switch them on or off, but it can close
 * its own sound to them. That closes it to screen recordings as well, which is why it stays open otherwise.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun soundFor(captions: Boolean): AudioAttributes =
    if (captions) AudioAttributes.DEFAULT else AudioAttributes.Builder().setAllowedCapturePolicy(C.ALLOW_CAPTURE_BY_NONE).build()

const val LOCAL_PLAYBACK = "dev.sputnik.radio.CONTROL"
class PlaybackBinder(val radio: RadioPlayer) : android.os.Binder()

private fun NetworkCapabilities.toConnection(): Connection? {
    if (!hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return null
    return Connection(
        wifi = hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        metered = !hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        roaming = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            !hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING),
    )
}
