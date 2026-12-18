package dev.sputnik.radio

import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface Command {
    data class Network(val profiles: Profiles) : Command
    data class Choose(val stream: Stream?) : Command
    data class Skip(val direction: Int) : Command
    data class Sleep(val durationMs: Long) : Command
    data object Toggle : Command
    data object Stop : Command
    data object CancelSleep : Command
    data object Extend : Command
}

/** Service-owned controller. All commands, player events and network updates run on the main thread. */
class RadioPlayer(
    private val player: Player,
    private val preferences: ListeningPreferences,
    private val now: () -> Long,
) : Player.Listener {
    private val timer = SleepTimer()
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

    private val current = MutableStateFlow(Playback(profiles = profiles))
    val state = current.asStateFlow()
    val canSkip get() = queue.size > 1

    init {
        player.addListener(this)
    }

    fun start(queue: List<Station>, station: Station, selected: Stream?) {
        this.queue = queue.toList()
        if (station.streams.size > 1) preferences.setPin(station.id, selected?.url)
        tune(station)
    }

    private fun tune(target: Station) {
        station = target
        pinned = preferences.pin(target.id)
        requested = true
        reconcile(force = true)
    }

    fun command(command: Command) {
        when (command) {
            is Command.Network -> {
                preferences.profiles = command.profiles
                profiles = command.profiles
                reconcile()
            }
            is Command.Skip -> station?.let { adjacent(queue, it.id, command.direction) }?.let(::tune)
            is Command.Choose -> station?.let {
                preferences.setPin(it.id, command.stream?.url)
                tune(it)
            }
            Command.Toggle -> {
                if (requested && player.playerError == null && player.playbackState != Player.STATE_ENDED) {
                    requested = false
                    player.pause()
                } else {
                    requested = true
                    reconcile(force = true)
                }
            }
            Command.Stop -> stop()
            is Command.Sleep -> if (station != null) timer.start(now(), command.durationMs)
            Command.Extend -> timer.extend(600_000L)
            Command.CancelSleep -> timer.cancel()
        }
        tick()
    }

    fun connectionChanged(connection: Connection?) {
        if (this.connection == connection) return
        this.connection = connection
        reconcile()
    }

    private fun reconcile(force: Boolean = false) {
        adaptation = Adaptation()
        val target = station
        if (target != null) {
            val decision = profiles.select(target.streams, connection, pinned)
            blocked = decision.blocked
            val selected = decision.stream
            when {
                selected == null -> {
                    stream = null
                    started = false
                    player.pause()
                    player.stop()
                    player.clearMediaItems()
                }
                force || selected != stream -> replace(target, selected)
            }
        }
        publish()
    }

    private fun replace(target: Station, next: Stream) {
        stream = next
        started = false
        player.setMediaItem(target.mediaItem(next))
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
        if (next != null) replace(target, next)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_BUFFERING && started) {
            started = false
            adapt(stall = true)
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            started = true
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
        val countdown = timer.read(now())
        if (countdown?.expired == true) stop()
        remaining = countdown?.takeUnless { it.expired }?.remainingMs
        val volume = if (remaining == null) 1f else countdown?.volume ?: 1f
        if (player.volume != volume) player.volume = volume
        if (player.isPlaying) adapt(stall = false)
        publish()
    }

    private fun stop() {
        requested = false
        station = null
        stream = null
        pinned = null
        blocked = null
        started = false
        queue = emptyList()
        timer.cancel()
        player.pause()
        player.stop()
        player.clearMediaItems()
    }

    private fun publish() {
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
        )
    }

    fun release() {
        player.removeListener(this)
    }
}
