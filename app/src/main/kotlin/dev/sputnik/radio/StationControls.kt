package dev.sputnik.radio

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/** Media3 sees one live item. A skip selects another station with its own network policy. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class StationControls(player: Player, private val radio: RadioPlayer, private val open: (String) -> Unit = {}) : ForwardingPlayer(player) {
    override fun getAvailableCommands(): Player.Commands {
        val commands = super.getAvailableCommands().buildUpon()
        if (radio.canSkip) {
            commands.add(Player.COMMAND_SEEK_TO_NEXT)
            commands.add(Player.COMMAND_SEEK_TO_PREVIOUS)
        } else {
            commands.remove(Player.COMMAND_SEEK_TO_NEXT)
            commands.remove(Player.COMMAND_SEEK_TO_PREVIOUS)
        }
        return commands.build()
    }

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    override fun seekToNext() = radio.command(Command.Skip(1))
    override fun seekToPrevious() = radio.command(Command.Skip(-1))
    override fun stop() = radio.command(Command.Stop)

    // A car or a headset names what it wants; the radio decides how to play it, as it does for a tap in the app.
    private fun choose(items: List<MediaItem>, at: Int = 0) { (items.getOrNull(at) ?: items.firstOrNull())?.mediaId?.let(open) }
    override fun setMediaItem(mediaItem: MediaItem) = choose(listOf(mediaItem))
    override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) = choose(listOf(mediaItem))
    override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) = choose(listOf(mediaItem))
    override fun setMediaItems(mediaItems: List<MediaItem>) = choose(mediaItems)
    override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) = choose(mediaItems)
    override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) = choose(mediaItems, startIndex)
}
