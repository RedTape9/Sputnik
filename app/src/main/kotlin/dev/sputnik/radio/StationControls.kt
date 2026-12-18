package dev.sputnik.radio

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/** Media3 sees one live item. A skip selects another station with its own network policy. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class StationControls(player: Player, private val radio: RadioPlayer) : ForwardingPlayer(player) {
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
}
