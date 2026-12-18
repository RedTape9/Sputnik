package dev.sputnik.radio

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

fun Station.mediaItem(stream: Stream): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(stream.url)
    .apply { if (stream.hls) setMimeType(MimeTypes.APPLICATION_M3U8) }
    .setMediaMetadata(MediaMetadata.Builder().setTitle(name).setStation(name).build())
    .build()

data class Playback(
    val stationId: String? = null,
    val title: String = "",
    val active: Boolean = false,
    val buffering: Boolean = false,
    val error: Boolean = false,
    val connected: Boolean = true,
)

fun Player.snapshot() = Playback(
    stationId = currentMediaItem?.mediaId,
    title = currentMediaItem?.mediaMetadata?.title?.toString().orEmpty(),
    active = playWhenReady && playerError == null && playbackState != Player.STATE_ENDED,
    buffering = playbackState == Player.STATE_BUFFERING,
    error = playerError != null,
)

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private lateinit var session: MediaSession

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        session = MediaSession.Builder(this, player).build()
        addSession(session)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        removeSession(session)
        session.player.release()
        session.release()
        super.onDestroy()
    }
}
