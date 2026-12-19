package dev.sputnik.radio

import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

private const val FULL_BYTES = 4 * 1024 * 1024

/**
 * Media3 loading rules with thresholds taken from the listener's [BufferProfile].
 * The profile may change while a station plays; it applies from the next decision on.
 * Every method the Media3 rules implement is passed on by hand: the interface's own defaults throw.
 */
@UnstableApi
class ProfiledLoading(
    private val base: DefaultLoadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            BufferProfile.FastStart.keepMs.toInt() / 2,
            BufferProfile.Unstable.keepMs.toInt(),
            BufferProfile.FastStart.startMs.toInt(),
            BufferProfile.FastStart.startMs.toInt(),
        )
        .build(),
) : LoadControl {
    @Volatile var profile = BufferProfile.Normal

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean =
        base.shouldContinueLoading(parameters) && profile.keepLoading(parameters.bufferedDurationUs / 1000)

    // Memory that is already full must never keep the sound waiting for a threshold it cannot reach.
    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
        base.shouldStartPlayback(parameters) && (
            profile.readyToPlay(parameters.bufferedDurationUs / 1000, parameters.rebuffering) ||
                base.getAllocator(parameters.playerId).totalBytesAllocated >= FULL_BYTES
            )

    override fun onPrepared(playerId: PlayerId) = base.onPrepared(playerId)

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) = base.onTracksSelected(parameters, trackGroups, trackSelections)

    override fun onStopped(playerId: PlayerId) = base.onStopped(playerId)

    override fun onReleased(playerId: PlayerId) = base.onReleased(playerId)

    override fun getAllocator(playerId: PlayerId): Allocator = base.getAllocator(playerId)

    override fun getBackBufferDurationUs(playerId: PlayerId): Long = base.getBackBufferDurationUs(playerId)

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = base.retainBackBufferFromKeyframe(playerId)

    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
    ): Boolean = base.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)
}
