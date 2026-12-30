package dev.sputnik.radio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What the listener collected. Stations and podcasts are lists on this page; the other two open as pages of their own. */
internal enum class Shelf(val label: Int, val icon: Int, val tag: String) {
    STATIONS(R.string.library_stations, R.drawable.star_outline, "libraryStations"),
    PODCASTS(R.string.podcasts, R.drawable.podcasts, "libraryPodcasts"),
    SAVED(R.string.library_saved, R.drawable.download, "libraryDownloads"),
    SONGS(R.string.library_songs, R.drawable.music_note, "librarySongs"),
}

@Composable
internal fun ShelfTiles(chosen: Shelf, counts: Map<Shelf, Int>, modifier: Modifier = Modifier, choose: (Shelf) -> Unit) {
    val colours = MaterialTheme.colorScheme
    Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Shelf.entries.forEach { shelf ->
            val here = shelf == chosen
            Surface(
                onClick = { choose(shelf) }, modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 74.dp).testTag(shelf.tag).semantics { selected = here },
                shape = RoundedCornerShape(16.dp), color = if (here) colours.primary else colours.surface, contentColor = if (here) colours.onPrimary else colours.onSurface,
            ) {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
                    Icon(painterResource(shelf.icon), null, Modifier.size(23.dp))
                    Text(
                        stringResource(shelf.label), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 13.sp, stepSize = 0.5.sp),
                    )
                    val count = counts[shelf] ?: 0
                    if (count > 0) Text("$count", style = MaterialTheme.typography.labelSmall, color = if (here) colours.onPrimary else colours.onSurfaceVariant)
                }
            }
        }
    }
}

/** The followed shows: as pictures, or their episodes in one list. */
internal enum class ShowsAs(val label: Int, val tag: String) { SHOWS(R.string.library_shows, "showsCovers"), EPISODES(R.string.library_episodes, "showsEpisodes") }

/** Followed shows as pictures, three in a row, or the latest episodes of all of them. */
internal fun LazyListScope.followedShows(library: PodcastLibrary, newest: Newest, showsAs: ShowsAs, columns: Int, play: (Started) -> Unit, open: (Podcast) -> Unit) {
    val width = Modifier.widthIn(max = ContentWidth).fillMaxWidth()
    if (library.subscriptions.isEmpty()) {
        item { Box(width.padding(horizontal = 20.dp)) { Notice(R.string.library_no_shows) } }
        return
    }
    if (showsAs == ShowsAs.EPISODES) {
        val episodes = newest.open(library)
        if (episodes.isEmpty()) item { Box(width.padding(horizontal = 20.dp)) { Notice(R.string.podcast_no_episodes) } }
        itemsIndexed(episodes, key = { _, it -> "latest-${it.key}" }) { index, entry -> EpisodeLine(entry, library, "latest-$index", width.padding(horizontal = 12.dp)) { play(entry) } }
        return
    }
    items(library.subscriptions.map { it.podcast }.chunked(columns), key = { "shows-${it.first().id}" }) { row ->
        Row(width.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { show ->
                BoxWithConstraints(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = show.title) { open(show) }.testTag("following-${show.id}")) {
                    CoverWithCount(show, maxWidth, newest.fresh(library, show.id))
                }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun EpisodeLine(entry: Started, library: PodcastLibrary, tag: String, modifier: Modifier, play: () -> Unit) {
    val seenAt = library.subscriptions.firstOrNull { it.podcast.id == entry.podcast.id }?.seenAt ?: Long.MAX_VALUE
    val published = entry.episode.publishedAt ?: 0
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClickLabel = stringResource(R.string.play), onClick = play).heightIn(min = 68.dp).padding(8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PodcastArt(entry.podcast, 52.dp, 12.dp)
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Text(entry.episode.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (published > seenAt) NewMark()
                Text(
                    listOfNotNull(published.takeIf { it > 0 }?.let { dayOf(it) }, leftOf(library.progressOf(entry.podcast, entry.episode), entry.episode), entry.podcast.title).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** "New" as a small mark of its own, so it is not told by colour alone. */
@Composable
internal fun NewMark(modifier: Modifier = Modifier) = Surface(modifier, shape = RoundedCornerShape(6.dp), color = Fresh, contentColor = OnFresh) {
    Text(stringResource(R.string.badge_new), Modifier.padding(horizontal = 6.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
}

/** The way to everything that was listened to, below the stations that were chosen. */
@Composable
internal fun HeardEntry(modifier: Modifier = Modifier, open: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = open).heightIn(min = 68.dp).padding(horizontal = 8.dp).testTag("libraryHeard"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(Modifier.size(48.dp), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) { Box(contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.history), null, Modifier.size(22.dp)) } }
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Text(stringResource(R.string.library_heard), fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.heard_info), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
    }
}
