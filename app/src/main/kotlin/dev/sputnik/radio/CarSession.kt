package dev.sputnik.radio

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.util.concurrent.Executor

internal const val ANDROID_AUTO = "com.google.android.projection.gearhead"

/** What another app may do with the player. */
internal enum class Reach { EVERYTHING, TRANSPORT }

/**
 * Android itself, Sputnik and Android Auto may browse the listener's stations and start any of them. Every other app,
 * such as a watch or a car maker's own display, may play, pause and skip, which Android offers for all players anyway.
 * [packages] are those that really belong to the caller; its [name] alone could be made up. Before Android 9 the
 * system does not say who calls, but lets only trusted apps get this far.
 */
internal fun reachOf(name: String, packages: List<String>, trusted: Boolean, own: String): Reach =
    if (trusted || own in packages || ANDROID_AUTO in packages && name == ANDROID_AUTO || name == ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME) Reach.EVERYTHING
    else Reach.TRANSPORT

/** Buttons beside play and skip on a car display. */
internal enum class CarButton(val action: String) { STAR("dev.sputnik.radio.STAR"), BACK("dev.sputnik.radio.BACK"), ON("dev.sputnik.radio.ON") }

@androidx.annotation.OptIn(UnstableApi::class)
internal fun carButtons(playback: Playback, favorite: Boolean, name: (Int) -> String): List<CommandButton> {
    fun button(which: CarButton, icon: Int, label: Int) = CommandButton.Builder(icon).setDisplayName(name(label)).setSessionCommand(SessionCommand(which.action, Bundle.EMPTY)).build()
    return when {
        playback.station == null -> emptyList()
        playback.episode != null -> listOf(
            button(CarButton.BACK, CommandButton.ICON_SKIP_BACK_15, R.string.jump_back), button(CarButton.ON, CommandButton.ICON_SKIP_FORWARD_30, R.string.jump_forward),
        )
        favorite -> listOf(button(CarButton.STAR, CommandButton.ICON_STAR_FILLED, R.string.car_drop))
        else -> listOf(button(CarButton.STAR, CommandButton.ICON_STAR_UNFILLED, R.string.car_keep))
    }
}

/** Answers a car display: lists to browse and what to play. Lists are put together on [aside], as some come from the web. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class CarSession(
    private val own: String, private val library: CarLibrary, private val aside: Executor,
    private val packagesOf: (Int) -> List<String> = { emptyList() },
    private val press: (CarButton) -> Unit = {},
) : MediaLibrarySession.Callback {
    /**
     * Says in full what each side may do. Left to itself, the library lets every app that Android does not list as
     * trusted only look on: Android Auto then showed the station, but none of its buttons did anything.
     */
    override fun onConnect(session: MediaSession, controller: ControllerInfo): MediaSession.ConnectionResult {
        val whole = MediaSession.ConnectionResult.AcceptedResultBuilder(session)
        return when (reachOf(controller.packageName, packagesOf(controller.uid), controller.isTrusted, own)) {
            Reach.EVERYTHING -> whole.setAvailableSessionCommands(
                MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().apply { CarButton.entries.forEach { add(SessionCommand(it.action, Bundle.EMPTY)) } }.build(),
            ).build()
            Reach.TRANSPORT -> whole.setAvailableSessionCommands(SessionCommands.EMPTY).setAvailablePlayerCommands(transport).build()
        }
    }

    override fun onCustomCommand(session: MediaSession, controller: ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
        val button = CarButton.entries.firstOrNull { it.action == customCommand.customAction } ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        press(button)
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    private fun <T : Any> later(work: () -> LibraryResult<T>): ListenableFuture<LibraryResult<T>> {
        val answer = SettableFuture.create<LibraryResult<T>>()
        aside.execute { answer.set(runCatching(work).getOrElse { LibraryResult.ofError(SessionError.ERROR_IO) }) }
        return answer
    }

    private fun page(all: List<MediaItem>, page: Int, size: Int): ImmutableList<MediaItem> =
        ImmutableList.copyOf(all.drop((page.toLong() * size).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).take(size))

    override fun onGetLibraryRoot(session: MediaLibrarySession, browser: ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(library.root(), params))

    override fun onGetItem(session: MediaLibrarySession, browser: ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> =
        later { library.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE) }

    override fun onGetChildren(
        session: MediaLibrarySession, browser: ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        later { library.children(parentId)?.let { LibraryResult.ofItemList(page(it, page, pageSize), params) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE) }

    override fun onSearch(session: MediaLibrarySession, browser: ControllerInfo, query: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> {
        session.notifySearchResultChanged(browser, query, library.find(query).size, params)
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession, browser: ControllerInfo, query: String, page: Int, pageSize: Int, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = later { LibraryResult.ofItemList(page(library.find(query), page, pageSize), params) }

    /** Only names what to play; [StationControls] hands it to the radio, which knows addresses, limits and mirrors. */
    override fun onAddMediaItems(mediaSession: MediaSession, controller: ControllerInfo, mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> {
        val named = mediaItems.mapNotNull { item ->
            if (item.mediaId.isNotEmpty()) item else item.requestMetadata.searchQuery?.let { library.find(it).firstOrNull() } ?: library.find("").firstOrNull()
        }
        return Futures.immediateFuture(named)
    }

    /** "Play" on a headset or in the car while nothing is loaded: the last station again. */
    override fun onPlaybackResumption(mediaSession: MediaSession, controller: ControllerInfo, isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val last = library.find("").firstOrNull() ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
        return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(listOf(last), 0, 0))
    }

    private companion object {
        /** Playing, pausing, skipping and seeing what is on; not choosing something else. */
        val transport: Player.Commands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
            .removeAll(Player.COMMAND_SET_MEDIA_ITEM, Player.COMMAND_CHANGE_MEDIA_ITEMS, Player.COMMAND_SET_PLAYLIST_METADATA, Player.COMMAND_RELEASE).build()
    }
}
