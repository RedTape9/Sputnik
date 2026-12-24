package dev.sputnik.radio

import androidx.media3.common.DeviceInfo
import java.util.TimeZone
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface Command {
    data class Network(val profiles: Profiles) : Command
    data class Choose(val stream: Stream?) : Command
    data class Skip(val direction: Int) : Command
    data class Sleep(val durationMs: Long) : Command
    data class SaveSong(val track: Track) : Command
    data object ClearTracks : Command
    data class ForgetStation(val id: String) : Command
    data class RecordStations(val enabled: Boolean) : Command
    data object ClearStations : Command
    data object ClearStatistics : Command
    data class Buffer(val profile: BufferProfile) : Command
    data class Captions(val allowed: Boolean) : Command
    data class DataLimit(val limitMb: Int?, val atLimit: AtLimit) : Command
    data object ResetData : Command
    data class Recognized(val track: Track) : Command
    data class RestoreStations(val history: ListeningHistory) : Command
    data object Toggle : Command
    data object Stop : Command
    data object CancelSleep : Command
    data object Extend : Command

    /** Podcasts: an episode to play, moving within it, and what the listener follows and has heard. */
    data class PlayEpisode(val podcast: Podcast, val episode: Episode) : Command
    data class Seek(val positionMs: Long) : Command
    data class Jump(val deltaMs: Long) : Command
    data class Speed(val value: Float) : Command
    data class Follow(val podcast: Podcast, val newestAt: Long) : Command
    data class Unfollow(val podcastId: String) : Command
    data class SeenEpisodes(val podcastId: String, val newestAt: Long) : Command
    data class MarkEpisode(val podcast: Podcast, val episode: Episode, val done: Boolean) : Command

    /** The queue: episodes that start by themselves, one after the other, when the one before is over. */
    data class Enqueue(val podcast: Podcast, val episode: Episode) : Command
    data class Dequeue(val podcast: Podcast, val episode: Episode) : Command
    data class EvenSound(val on: Boolean) : Command
    data class News(val wish: NewsWish) : Command

    /** Back to the station that was on before the news. */
    data object NewsOver : Command
    data object NewsLonger : Command

    /** Keeps the news station on; there is no way back any more. */
    data object NewsStay : Command
    data class RestoreSongs(val songs: Songs) : Command
    data class RestorePodcasts(val library: PodcastLibrary) : Command
}

private const val SAVE_EVERY_MS = 60_000L
private const val COUNT_EVERY_BYTES = 512 * 1024L
private const val DAY_MS = 86_400_000L
private const val NOTE_PROGRESS_EVERY_MS = 10_000L

/** Service-owned controller. All commands, player events and network updates run on the main thread. */
@androidx.annotation.OptIn(UnstableApi::class)
class RadioPlayer(
    private val player: Player,
    private val preferences: ListeningPreferences,
    private val library: TrackLibrary,
    private val log: StationLog,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val applyBuffer: (BufferProfile) -> Unit = {},
    private val castName: () -> String? = { null },
    private val podcasts: PodcastShelf = RememberedPodcasts(),
    private val savedCopy: (Podcast, Episode) -> String? = { _, _ -> null },
    private val applyCaptions: (Boolean) -> Unit = {},
    private val applyEvenSound: (Boolean) -> Unit = {},
    /** Hears which station the sound that follows belongs to. */
    private val nextStation: (String) -> Unit = {},
    private val now: () -> Long,
) : Player.Listener {
    private val timer = SleepTimer()
    private val reconnect = Reconnect()
    private var nowPlaying = NowPlaying()
    private var history = library.history
    private var songs = library.songs
    private var listened = log.history
    private var adaptation = Adaptation()
    private var queue = emptyList<Station>()
    private var station: Station? = null
    private var stream: Stream? = null
    private var connection: Connection? = null
    private var profiles = preferences.profiles
    private var blocked: Block? = null
    private var remaining: Long? = null
    private var requested = false
    private var started = false
    private var pinned: String? = null
    private var audibleSince: Long? = null
    private var unsaved = 0L
    private var buffer = preferences.buffer
    private var stalls = 0
    private var switched: SwitchReason? = null
    private var wake: Pair<Long, Int>? = null
    private var data = preferences.dataUse
    private var troubled = preferences.troubled
    private var recognizedAt: Long? = null
    private var uncounted = 0L
    private var uncountedMobile = false
    // An episode travels through the player as a station of its own kind; [show] says which episode that is.
    private var show: Started? = null
    private var shelf = podcasts.library
    private var speed = 1f
    private var notedAt = 0L
    private var captions = preferences.captions
    private var evenSound = preferences.evenSound
    private var wish = preferences.news
    private val hourNews = HourNews()

    private val current = MutableStateFlow(
        Playback(profiles = profiles, history = history, songs = songs, listened = listened, technical = Technical(buffer = buffer), data = data, troubled = troubled, podcasts = shelf, captions = captions, evenSound = evenSound, news = wish),
    )
    val state = current.asStateFlow()
    val canSkip get() = if (show != null) shelf.queue.isNotEmpty() else queue.size > 1

    init {
        player.addListener(this)
        applyBuffer(buffer)
        applyCaptions(captions)
        applyEvenSound(evenSound)
    }

    fun start(queue: List<Station>, station: Station, selected: Stream?) {
        wake = null
        this.queue = queue.toList()
        if (station.streams.size > 1) preferences.setPin(station.id, selected?.url)
        tune(station)
    }

    /** Starts a station again as it was last heard, keeping a manual stream choice. */
    fun resume(queue: List<Station>, station: Station) {
        this.queue = queue.toList()
        tune(station)
    }

    /** Starts a station for an alarm: quiet at first, and off again after the scheduled time if one is set. */
    fun wake(queue: List<Station>, station: Station, rampSeconds: Int, stopAfterMinutes: Int?) {
        wake = now() to rampSeconds
        resume(queue, station)
        if (stopAfterMinutes != null) timer.start(now(), stopAfterMinutes * 60_000L) else timer.cancel()
        tick()
    }

    /** Plays an episode from where the listener left it. It is no station: nothing of it enters the radio history. */
    private fun play(started: Started) {
        noteProgress()
        measure(audible = false)
        wake = null
        hourNews.end()
        show = started
        // An episode that was waiting in the queue has had its turn.
        keep(shelf.dequeue(started.podcast, started.episode))
        // A copy kept on the device is played instead of the address on the web; it needs no connection.
        val source = savedCopy(started.podcast, started.episode)?.let { started.episode.copy(audio = it) } ?: started.episode
        val carried = source.asStation(started.podcast)
        queue = listOf(carried)
        station = carried
        pinned = null
        requested = true
        stalls = 0
        switched = null
        reconnect.cancel()
        reconcile(force = true)
    }

    /** Remembers the place in the episode that is loaded right now, so it can be picked up there. */
    private fun noteProgress() {
        val on = show ?: return
        if (player.currentMediaItem?.mediaId != on.episode.asStation(on.podcast).id) return
        val position = player.currentPosition
        if (position <= 0) return
        keep(shelf.heard(on.podcast, on.episode, position, player.duration.takeIf { it > 0 }, wallClock()))
    }

    private fun keep(library: PodcastLibrary) {
        if (library == shelf) return
        shelf = library
        podcasts.library = library
    }

    /** [byClock] when the hour, not the listener, changes the station. */
    private fun tune(target: Station, byClock: Boolean = false) {
        if (!byClock) hourNews.end()
        noteProgress()
        show = null
        if (player.playbackParameters.speed != 1f) player.setPlaybackSpeed(1f)
        measure(audible = false)
        if (target.id != station?.id) {
            stalls = 0
            switched = null
        }
        station = target
        pinned = preferences.pin(target.id)
        requested = true
        remember(listened.record(target, wallClock()))
        reconnect.cancel()
        reconcile(force = true)
    }

    fun command(command: Command) {
        when (command) {
            is Command.Network -> {
                preferences.profiles = command.profiles
                profiles = command.profiles
                reconcile()
            }
            is Command.Skip -> if (hourNews.home != null) {
                // The news station has no neighbours; both directions lead home.
                newsOver()
            } else if (show != null) {
                // Within podcasts "next" means the next episode in the queue; there is no way back to the one before.
                if (command.direction > 0) shelf.queue.firstOrNull()?.let(::play)
            } else {
                station?.let { adjacent(queue, it.id, command.direction) }?.let(::tune)
            }
            is Command.Choose -> station?.let {
                preferences.setPin(it.id, command.stream?.url)
                tune(it)
            }
            Command.Toggle -> {
                val failing = reconnect.state != Recovery.Idle || player.playerError != null
                reconnect.cancel()
                if (requested && !failing && player.playbackState != Player.STATE_ENDED) {
                    requested = false
                    player.pause()
                } else if (show != null && !failing && player.currentMediaItem != null && player.playbackState == Player.STATE_READY) {
                    // A paused episode simply goes on; only live radio has to be fetched anew.
                    requested = true
                    player.play()
                } else {
                    requested = true
                    reconcile(force = true)
                }
            }
            Command.Stop -> stop()
            is Command.PlayEpisode -> play(Started(command.podcast, command.episode))
            is Command.Seek -> if (show != null) player.seekTo(command.positionMs.coerceAtLeast(0))
            is Command.Jump -> if (show != null) {
                val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                player.seekTo((player.currentPosition + command.deltaMs).coerceIn(0, end))
            }
            is Command.Speed -> {
                speed = command.value.coerceIn(0.5f, 3f)
                if (show != null) player.setPlaybackSpeed(speed)
            }
            is Command.Follow -> keep(shelf.follow(command.podcast, command.newestAt))
            is Command.Unfollow -> keep(shelf.unfollow(command.podcastId))
            is Command.SeenEpisodes -> keep(shelf.seen(command.podcastId, command.newestAt))
            is Command.MarkEpisode -> keep(shelf.mark(command.podcast, command.episode, command.done, wallClock()))
            is Command.Enqueue -> keep(shelf.enqueue(command.podcast, command.episode))
            is Command.Dequeue -> keep(shelf.dequeue(command.podcast, command.episode))
            is Command.RestoreSongs -> {
                songs = command.songs
                library.songs = songs
            }
            is Command.RestorePodcasts -> keep(command.library)
            is Command.Sleep -> if (station != null) timer.start(now(), command.durationMs)
            Command.Extend -> timer.extend(600_000L)
            Command.CancelSleep -> timer.cancel()
            is Command.SaveSong -> {
                songs = songs.toggle(command.track)
                library.songs = songs
            }
            is Command.ForgetStation -> remember(listened.forget(command.id))
            is Command.RecordStations -> remember(listened.recording(command.enabled))
            Command.ClearStations -> remember(listened.clear())
            Command.ClearStatistics -> remember(listened.clearStats())
            is Command.DataLimit -> {
                count()
                keep(data.copy(limitMb = command.limitMb, atLimit = command.atLimit))
                reconcile()
            }
            is Command.Recognized -> recognized(command.track)
            Command.ResetData -> {
                uncounted = 0
                keep(data.reset())
                reconcile()
            }
            is Command.Buffer -> {
                preferences.buffer = command.profile
                buffer = command.profile
                applyBuffer(buffer)
            }
            is Command.Captions -> {
                preferences.captions = command.allowed
                captions = command.allowed
                applyCaptions(captions)
            }
            is Command.EvenSound -> {
                preferences.evenSound = command.on
                evenSound = command.on
                applyEvenSound(evenSound)
            }
            is Command.News -> {
                preferences.news = command.wish
                wish = command.wish
            }
            Command.NewsOver -> newsOver()
            Command.NewsLonger -> hourNews.longer(5)
            Command.NewsStay -> hourNews.end()
            is Command.RestoreStations -> remember(command.history)
            Command.ClearTracks -> {
                history = history.clear()
                library.history = history
            }
        }
        tick()
    }

    private fun newsOver() {
        val home = hourNews.home ?: return
        hourNews.end()
        tune(home, byClock = true)
    }

    private fun localClock(): Long = wallClock().let { it + TimeZone.getDefault().getOffset(it) }

    /** Goes to the news on the hour and comes back. A paused radio is left as it is. */
    private fun news() {
        if (!requested || !player.playWhenReady) return
        if (hourNews.home != null) {
            val failed = reconnect.state is Recovery.GaveUp || blocked != null
            hourNews.over(localClock(), failed)?.let { tune(it, byClock = true) }
        } else if (show == null && wake == null && blocked == null) {
            hourNews.due(localClock(), wish, station)?.let { tune(it, byClock = true) }
        }
    }

    fun connectionChanged(connection: Connection?) {
        if (this.connection == connection) return
        this.connection = connection
        reconcile()
        if (connection != null && reconnect.networkAvailable()) retry()
    }

    private fun remember(history: ListeningHistory) {
        if (history == listened) return
        listened = history
        log.history = history
    }

    /** Adds up the time sound was actually coming out; storage is touched once a minute and when the sound ends. */
    private fun measure(audible: Boolean = audibleSince != null) {
        val at = now()
        audibleSince?.let { unsaved += at - it }
        audibleSince = if (audible) at else null
        if (audible && unsaved < SAVE_EVERY_MS) return
        val target = station
        // Listening time is a radio statistic; episodes keep their own progress instead.
        if (target != null && show == null && unsaved > 0) remember(listened.heard(target, today(), unsaved))
        unsaved = 0
    }

    /** Bytes the player loaded since the last call; they belong to the network that is active right now. */
    fun transferred(bytes: Long) {
        val network = connection ?: return
        if (bytes <= 0) return
        if (uncounted > 0 && uncountedMobile != network.counted) count()
        uncountedMobile = network.counted
        uncounted += bytes
        if (uncounted >= COUNT_EVERY_BYTES) count()
    }

    private fun count() {
        if (uncounted <= 0) return
        keep(data.add(today(), uncounted, uncountedMobile))
        uncounted = 0
        // Crossing the limit takes effect at once when the listener chose to stop there.
        if (blocked != Block.DATA_LIMIT && data.blocks(today(), connection)) reconcile()
    }

    private fun mark(id: String, failed: Boolean) {
        val marks = if (failed) troubled + id else troubled - id
        if (marks == troubled) return
        troubled = marks
        preferences.troubled = marks
    }

    private fun keep(use: DataUse) {
        if (use == data) return
        data = use
        preferences.dataUse = use
    }

    private fun today(): Long = localClock().floorDiv(DAY_MS)

    private fun retry() {
        player.prepare()
        player.play()
    }

    /** Mirrors come only from the current station, and a manual stream choice is never replaced. */
    private fun mirrors(target: Station, current: Stream): List<Stream> {
        val profile = connection?.let(profiles::forNetwork)
        return if (pinned != null || profile == null) listOf(current) else target.streams.filter(profile::permits)
    }

    override fun onPlayerError(error: PlaybackException) {
        val target = station ?: return
        val failed = stream ?: return
        if (!requested) return
        val failure = classify(error.toSignal(online = connection != null))
        val recovery = reconnect.failed(now(), failure, failed, mirrors(target, failed))
        if (recovery is Recovery.Switch) {
            switched = SwitchReason.Failure
            replace(target, recovery.stream)
        }
        if (recovery is Recovery.GaveUp && show == null) mark(target.id, failed = true)
        publish()
    }

    override fun onMetadata(metadata: Metadata) {
        nowPlaying = nowPlaying.onTitle(metadata.streamTitle() ?: return)
        recognizedAt = null
        noteTrack()
    }

    /** A song named by a recognition app counts like a title from the stream, but only for a few minutes. */
    private fun recognized(track: Track) {
        val target = station ?: return
        nowPlaying = nowPlaying.onStation(target.id).copy(track = track)
        recognizedAt = now()
        noteTrack()
    }

    private fun noteTrack() {
        val target = station ?: return
        nowPlaying.track?.let { track ->
            val recorded = history.record(track, target, wallClock())
            if (recorded !== history) library.history = recorded
            history = recorded
        }
        publish()
    }

    private fun reconcile(force: Boolean = false) {
        adaptation = Adaptation()
        val target = station
        if (target != null) {
            // A bitrate limit is about live streams; an episode is one file of unknown rate and would always be refused by it.
            val rules = if (show == null) profiles else profiles.copy(wifi = profiles.wifi.copy(limit = null), mobile = profiles.mobile.copy(limit = null))
            val onDevice = show != null && target.streams.singleOrNull()?.url?.let { it.startsWith("file:") || it.startsWith("content:") } == true
            val decision = if (onDevice) Selection(target.streams.single()) else rules.select(target.streams, connection, pinned)
            val overLimit = decision.stream != null && data.blocks(today(), connection)
            blocked = if (overLimit) Block.DATA_LIMIT else decision.blocked
            val selected = decision.stream.takeUnless { overLimit }
            when {
                selected == null -> {
                    stream = null
                    started = false
                    player.pause()
                    player.stop()
                    player.clearMediaItems()
                }
                force || selected != stream -> {
                    if (!force && stream != null) switched = SwitchReason.Network
                    replace(target, selected)
                }
            }
        }
        publish()
    }

    private fun replace(target: Station, next: Stream) {
        stream = next
        started = false
        nextStation(target.id)
        nowPlaying = NowPlaying(target.id)
        noteProgress()
        val from = show?.let { shelf.resumeAt(it.podcast, it.episode) }
        if (from == null) player.setMediaItem(target.mediaItem(next)) else player.setMediaItem(target.mediaItem(next), from)
        if (show != null) player.setPlaybackSpeed(speed)
        if (requested) {
            player.prepare()
            player.play()
        } else {
            // A paused player must not start loading when a network becomes available.
            player.stop()
        }
    }

    private fun adapt(stall: Boolean) {
        val target = station ?: return
        val currentStream = stream ?: return
        val profile = profiles.forNetwork(connection ?: return)
        if (!requested || profile.mode != Mode.AUTO || pinned != null) return
        val allowed = target.streams.filter(profile::permits)
        val next = if (stall) adaptation.stall(now(), allowed, currentStream)
        else adaptation.recover(now(), allowed, currentStream)
        if (next != null) {
            switched = if (stall) SwitchReason.Stalls else SwitchReason.Recovered
            replace(target, next)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED && show != null) {
            // The episode is over: it counts as heard, and the next one in the queue starts by itself.
            noteProgress()
            val next = shelf.queue.firstOrNull()
            if (next != null && requested) play(next) else requested = false
        }
        if (playbackState == Player.STATE_BUFFERING && started) {
            started = false
            stalls++
            adapt(stall = true)
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        measure(isPlaying)
        if (!isPlaying) noteProgress()
        if (isPlaying) {
            started = true
            reconnect.playing()
            if (show == null) station?.let { mark(it.id, failed = false) }
            adaptation.playingSince(now())
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        // Notification controls, audio focus and unplugging headphones may also pause playback.
        if (station != null && blocked == null && playWhenReady == player.playWhenReady) {
            requested = playWhenReady
            if (!playWhenReady) started = false
        }
    }

    override fun onEvents(player: Player, events: Player.Events) = publish()

    fun tick() {
        measure()
        if (recognizedAt?.let { recognitionExpired(it, now()) } == true) {
            recognizedAt = null
            nowPlaying = nowPlaying.copy(track = null)
        }
        val countdown = timer.read(now())
        if (countdown?.expired == true) stop()
        remaining = countdown?.takeUnless { it.expired }?.remainingMs
        val rising = wake?.let { (since, seconds) -> rampVolume(now() - since, seconds) } ?: 1f
        if (rising >= 1f) wake = null
        val volume = rising * if (remaining == null) 1f else countdown?.volume ?: 1f
        if (player.volume != volume) player.volume = volume
        if (player.isPlaying) adapt(stall = false)
        if (show != null && player.isPlaying && now() - notedAt >= NOTE_PROGRESS_EVERY_MS) {
            notedAt = now()
            noteProgress()
        }
        if (reconnect.due(now())) retry()
        news()
        publish()
    }

    private fun stop() {
        noteProgress()
        show = null
        hourNews.end()
        if (player.playbackParameters.speed != 1f) player.setPlaybackSpeed(1f)
        measure(audible = false)
        count()
        wake = null
        requested = false
        station = null
        stream = null
        pinned = null
        blocked = null
        started = false
        queue = emptyList()
        nowPlaying = NowPlaying()
        reconnect.cancel()
        timer.cancel()
        player.pause()
        player.stop()
        player.clearMediaItems()
    }

    private val Recovery.failure get() = when (this) {
        is Recovery.Waiting -> failure
        is Recovery.GaveUp -> failure
        else -> null
    }

    private fun publish() {
        val recovery = reconnect.state
        current.value = player.snapshot().copy(
            stationId = station?.id,
            title = station?.name.orEmpty(),
            station = station,
            stream = stream,
            profiles = profiles,
            connection = connection,
            pinned = pinned != null,
            blocked = blocked,
            remainingMs = remaining,
            canSkip = canSkip,
            failure = recovery.failure,
            retry = (recovery as? Recovery.Waiting)?.attempt,
            track = nowPlaying.track,
            history = history,
            songs = songs,
            listened = listened,
            data = data,
            troubled = troubled,
            castDevice = if (player.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE) castName().orEmpty() else null,
            dataWarning = station != null && data.warns(today(), connection),
            podcasts = shelf,
            captions = captions,
            evenSound = evenSound,
            news = wish,
            newsHome = hourNews.home,
            newsLeftMs = hourNews.untilMs?.let { (it - localClock()).coerceAtLeast(0) },
            episode = show?.let {
                EpisodeOnAir(it.podcast, it.episode, player.currentPosition.coerceAtLeast(0), player.duration.takeIf { length -> length > 0 } ?: it.episode.durationMs, speed)
            },
        ).let { it.copy(technical = it.technical.copy(stalls = stalls.takeIf { station != null }, lastSwitch = switched, buffer = buffer)) }
    }

    fun release() {
        measure(audible = false)
        count()
        player.removeListener(this)
    }
}
