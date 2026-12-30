package dev.sputnik.radio

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalTime

/** What the start page shows. The places are at the bottom of the screen; up here is only what to see of this one. */
internal enum class StartView(val label: Int, val tag: String) {
    ALL(R.string.view_all, "startAll"), RADIO(R.string.view_radio, "startRadio"), PODCASTS(R.string.podcasts, "startPodcasts")
}

/** The hour of the day; tests set it so that pictures of the page stay the same. */
internal var hourOfDay: () -> Int = { LocalTime.now().hour }

private fun greeting(hour: Int) = when (hour) {
    in 4..10 -> R.string.good_morning
    in 11..17 -> R.string.good_day
    else -> R.string.good_evening
}

@Composable
internal fun StartHeader(view: StartView, choose: (StartView) -> Unit, settings: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        PageTitle(stringResource(greeting(hourOfDay()))) {
            IconButton(onClick = settings, modifier = Modifier.testTag("settings")) { Icon(painterResource(R.drawable.gear), stringResource(R.string.settings)) }
        }
        Pills(StartView.entries.map { Triple(stringResource(it.label), it.tag, it == view) }, Modifier.padding(top = 8.dp)) { choose(StartView.entries[it]) }
    }
}

/** The name of a page and, at its right, the tools that belong to it. */
@Composable
internal fun PageTitle(title: String, tools: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        tools()
    }
}

/** The heading of a shelf with the way to all of it. */
@Composable
internal fun ShelfTitle(title: String, action: String? = null, tag: String = "", modifier: Modifier = Modifier, act: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (action != null) TextButton(onClick = act, modifier = Modifier.heightIn(min = 48.dp).testTag(tag)) {
            Text(action, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** The stations the listener chose, two in a row and at the very top: one tap and it plays. */
@Composable
internal fun QuickStations(stations: List<Station>, playing: String?, play: (Station) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        stations.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { station -> QuickTile(station, station.id == playing, Modifier.weight(1f).fillMaxHeight()) { play(station) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun QuickTile(station: Station, playing: Boolean, modifier: Modifier, play: () -> Unit) {
    val spoken = stringResource(R.string.play_station, station.name)
    val colours = MaterialTheme.colorScheme
    Surface(
        onClick = play, shape = RoundedCornerShape(12.dp), color = if (playing) colours.secondaryContainer else colours.surface,
        // The list below names the station; the tile speaks as one action so screen readers do not hear it twice.
        modifier = modifier.heightIn(min = 58.dp).testTag("shelf-${station.id}").clearAndSetSemantics {
            contentDescription = spoken
            role = Role.Button
            onClick { play(); true }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StationAvatar(station, 58.dp, RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
            Text(
                station.name, Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (playing) SoundBars(Modifier.padding(end = 10.dp))
        }
    }
}

/** Marks what is on the air right now. */
@Composable
internal fun SoundBars(modifier: Modifier = Modifier) =
    Icon(painterResource(R.drawable.sound_bars), null, modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)

/** The episode that was begun last, ready to go on. */
@Composable
internal fun ContinueCard(library: PodcastLibrary, modifier: Modifier = Modifier, play: (Started) -> Unit) {
    val next = library.unfinished.firstOrNull() ?: return
    val progress = library.progressOf(next.podcast, next.episode)
    Column(modifier) {
        ShelfTitle(stringResource(R.string.podcast_continue))
        Surface(
            onClick = { play(next) }, modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().testTag("continueEpisode"),
            shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PodcastArt(next.podcast, 60.dp)
                Column(Modifier.padding(horizontal = 12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(next.episode.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(next.podcast.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        progress?.share?.let { ThinBar(it, Modifier.weight(1f)) }
                        leftOf(progress, next.episode)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                    }
                }
                Icon(painterResource(R.drawable.play_circle), null, Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
internal fun ThinBar(share: Float, modifier: Modifier = Modifier) =
    LinearProgressIndicator({ share }, modifier.height(4.dp).clip(CircleShape), trackColor = MaterialTheme.colorScheme.secondaryContainer, gapSize = 0.dp, drawStopIndicator = {})

/** "Today", "yesterday" or "3 days ago", then the date. */
internal fun dayOf(at: Long, now: Long = System.currentTimeMillis()): String =
    DateUtils.getRelativeTimeSpanString(minOf(at, now), now, DateUtils.DAY_IN_MILLIS, DateUtils.FORMAT_ABBREV_ALL).toString()

/** The followed shows, the one with the latest episode first, each with the number of episodes not seen yet. */
@Composable
internal fun FollowedShelf(library: PodcastLibrary, newest: Newest, all: () -> Unit, modifier: Modifier = Modifier, open: (Podcast) -> Unit) {
    if (library.subscriptions.isEmpty()) return
    val latest = remember(library, newest) { newest.leading(library).associateBy { it.podcast.id } }
    val shows = remember(library.subscriptions, latest) { library.subscriptions.map { it.podcast }.sortedByDescending { latest[it.id]?.episode?.publishedAt ?: 0 } }
    Column(modifier) {
        ShelfTitle(stringResource(R.string.new_episodes_title), stringResource(R.string.show_all), "allFollowed", act = all)
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shows, key = { it.id }) { show ->
                val episode = latest[show.id]?.episode
                val facts = listOfNotNull(episode?.publishedAt?.let { dayOf(it) }, episode?.durationMs?.let { stringResource(R.string.minutes_short, (it / 60_000).toInt().coerceAtLeast(1)) })
                CoverTile(show, facts.joinToString(", ").ifEmpty { show.author }, "followed-${show.id}", newest.fresh(library, show.id)) { open(show) }
            }
        }
    }
}

/** A show as a picture with its name below. */
@Composable
internal fun CoverTile(show: Podcast, below: String, tag: String, fresh: Int = 0, size: Dp = 118.dp, open: () -> Unit) {
    Column(Modifier.width(size).testTag(tag).clickable(role = Role.Button, onClick = open)) {
        CoverWithCount(show, size, fresh)
        Text(show.title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(below, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The picture of a show; the number in its corner says how many episodes are new. */
@Composable
internal fun CoverWithCount(show: Podcast, size: Dp, fresh: Int) {
    val spoken = if (fresh > 0) stringResource(R.string.new_count, show.title, fresh) else null
    Box(if (spoken == null) Modifier else Modifier.semantics { contentDescription = spoken }) {
        PodcastArt(show, size, 14.dp)
        if (fresh > 0) Surface(Modifier.align(Alignment.TopEnd).padding(5.dp).testTag("fresh-${show.id}"), shape = CircleShape, color = Fresh, contentColor = OnFresh, shadowElevation = 3.dp) {
            Text(if (fresh > 99) "99+" else "$fresh", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
        }
    }
}

/** A few shows side by side. */
@Composable
internal fun CoverShelf(title: String, shows: List<Podcast>, all: () -> Unit, modifier: Modifier = Modifier, open: (Podcast) -> Unit) {
    if (shows.isEmpty()) return
    Column(modifier) {
        ShelfTitle(title, stringResource(R.string.show_all), "podcastsOpen", act = all)
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shows, key = { it.id }) { show -> CoverTile(show, show.author, "best-${show.id}") { open(show) } }
        }
    }
}

/** A show in a list, with its own words. */
@Composable
internal fun ShowLine(podcast: Podcast, following: Boolean, follow: () -> Unit, tag: String, modifier: Modifier = Modifier, open: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = open).padding(start = 8.dp, top = 8.dp, bottom = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PodcastArt(podcast, 72.dp, 14.dp)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(podcast.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                podcast.about.ifBlank { podcast.author }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = follow, modifier = Modifier.testTag("followRow-${podcast.id}")) {
            if (following) Icon(Icons.Default.Check, stringResource(R.string.podcast_unfollow_named, podcast.title), tint = MaterialTheme.colorScheme.primary)
            else Icon(Icons.Default.Add, stringResource(R.string.podcast_follow_named, podcast.title))
        }
    }
}

/** Nothing followed yet: one calm invitation instead of an empty shelf. */
@Composable
internal fun PodcastInvite(modifier: Modifier = Modifier, open: () -> Unit) {
    Column(modifier) {
        ShelfTitle(stringResource(R.string.podcasts))
        Surface(onClick = open, modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().testTag("podcastsInvite"), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
            Text(stringResource(R.string.podcasts_invite), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
