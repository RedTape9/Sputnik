package dev.sputnik.radio

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.util.concurrent.Executor

private const val ANDROID_AUTO = "com.google.android.projection.gearhead"

/** Android itself, Sputnik and Android Auto may see the listener's stations and steer the player; other apps may not. */
internal fun mayConnect(name: String, verified: Boolean, trusted: Boolean, own: String): Boolean = trusted || name == own || verified && name == ANDROID_AUTO

/** Answers a car display: lists to browse and what to play. Lists are put together on [aside], as some come from the web. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class CarSession(private val own: String, private val library: CarLibrary, private val aside: Executor) : MediaLibrarySession.Callback {
    override fun onConnect(session: MediaSession, controller: ControllerInfo): MediaSession.ConnectionResult =
        if (mayConnect(controller.packageName, controller.isPackageNameVerified, controller.isTrusted, own)) super.onConnect(session, controller)
        else MediaSession.ConnectionResult.reject()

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
}
