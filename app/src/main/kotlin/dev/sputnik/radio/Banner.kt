package dev.sputnik.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Night = Color(0xFF0F1117)
private val OnNight = Color(0xFFE3E5EC)

/** The colour that says "new"; it comes from the lamp in Sputnik's own icon. */
internal val Fresh = Color(0xFFF2B48C)
internal val OnFresh = Color(0xFF161A2E)

/**
 * A square picture made into a wide ground: loaded tiny, drawn large and softened, and darkened so that white text
 * can be read on any of them.
 */
@Composable
internal fun SoftPicture(address: String, ground: Color, modifier: Modifier = Modifier, fade: Boolean = false) {
    val context = LocalContext.current
    Box(modifier.clipToBounds().background(ground)) {
        if (address.isNotBlank()) AsyncImage(
            model = remember(address) { ImageRequest.Builder(context).data(address).size(32).build() }, contentDescription = null,
            imageLoader = logoLoader(context), contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().blur(28.dp),
        )
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Night.copy(alpha = .55f), if (fade) MaterialTheme.colorScheme.background else Night.copy(alpha = .78f)))))
    }
}

/** Wide pictures to leaf through. They stay put until the listener moves them: nothing slides away while it is read. */
@Composable
internal fun Stage(count: Int, tag: String, modifier: Modifier = Modifier, page: @Composable (Int) -> Unit) {
    if (count == 0) return
    val place = rememberPagerState { count }
    Box(modifier.fillMaxWidth().testTag(tag)) {
        HorizontalPager(place, Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { page(it) }
        if (count > 1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(count) { index ->
                val here = index == place.currentPage
                Box(Modifier.size(if (here) 18.dp else 6.dp, 6.dp).clip(CircleShape).background(Color.White.copy(alpha = if (here) 1f else .45f)))
            }
        }
    }
}

@Composable
private fun Kicker(text: String) = Text(text, color = OnNight, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun Said(text: String, lines: Int) = Text(text, color = OnNight, style = MaterialTheme.typography.bodyMedium, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** One show with its picture, its own words and a way to listen at once. */
@Composable
internal fun PodcastBanner(index: Int, podcast: Podcast, busy: Boolean, listen: () -> Unit, open: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 244.dp).clickable(role = Role.Button, onClick = open).testTag("stage-$index")) {
        SoftPicture(podcast.artwork, tintFor(podcast.title).container, Modifier.matchParentSize())
        Row(Modifier.widthIn(max = ContentWidth).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 34.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PodcastArt(podcast, 122.dp, 16.dp)
                Button(
                    onClick = listen, enabled = !busy, modifier = Modifier.width(122.dp).heightIn(min = 48.dp).testTag("stageListen-$index"), contentPadding = PaddingValues(horizontal = 10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = OnFresh, disabledContainerColor = Color.White.copy(alpha = .6f), disabledContentColor = OnFresh),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = OnFresh, strokeWidth = 2.dp) else Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp))
                    Text(stringResource(R.string.listen_now), Modifier.padding(start = 4.dp), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Kicker(stringResource(R.string.podcast_rank, index + 1))
                Text(podcast.title, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Said(podcast.about.ifBlank { podcast.author }, 5)
            }
        }
    }
}

/**
 * One station. A wide picture from its own website fills the banner; a square one or a logo becomes a soft ground
 * with the logo in front, the way shows look.
 */
@Composable
internal fun StationBanner(index: Int, station: Station, page: StationPage?, details: () -> Unit, play: () -> Unit) {
    var wide by remember(page?.picture) { mutableStateOf(false) }
    val context = LocalContext.current
    Box(Modifier.fillMaxWidth().heightIn(min = 244.dp).clickable(role = Role.Button, onClick = details).testTag("stageStation-$index")) {
        SoftPicture(station.logo, tintOf(station).container, Modifier.matchParentSize())
        val picture = page?.picture.orEmpty()
        if (picture.isNotEmpty()) {
            AsyncImage(
                model = picture, contentDescription = null, imageLoader = logoLoader(context), contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().alpha(if (wide) 1f else 0f),
                onSuccess = { done -> done.result.drawable.let { wide = it.intrinsicWidth >= 600 && it.intrinsicWidth >= it.intrinsicHeight * 1.4 } },
            )
            if (wide) Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.1f to Color.Transparent, 0.72f to Night.copy(alpha = .9f))))
        }
        Row(
            Modifier.widthIn(max = ContentWidth).align(if (wide) Alignment.BottomStart else Alignment.CenterStart).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 34.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!wide) StationAvatar(station, 96.dp, RoundedCornerShape(16.dp), MaterialTheme.typography.headlineMedium)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Kicker(station.place.ifBlank { null }?.let { stringResource(R.string.station_from, it) } ?: stringResource(R.string.popular))
                Text(station.name, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Said(page?.about.orEmpty().ifBlank { station.inShort() }, if (wide) 3 else 4)
            }
            FilledIconButton(
                onClick = play, modifier = Modifier.size(56.dp).testTag("stagePlay-$index"),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = OnFresh),
            ) { Icon(Icons.Default.PlayArrow, stringResource(R.string.play_station, station.name), Modifier.size(30.dp)) }
        }
    }
}

/** What a station's website says; asked for off the main thread the first time the station is on display. */
@Composable
internal fun rememberPage(pages: StationPages, station: Station): StationPage? =
    produceState<StationPage?>(null, pages, station.homepage, pages.asking) { value = withContext(podcastLoading) { pages.page(station) } }.value

/** Plays a show's latest episode. The show is asked for it first; [busy] is the one being asked. */
internal class NewestPlayer(private val start: (Podcast) -> Unit) {
    var busy by mutableStateOf<String?>(null)
    fun play(podcast: Podcast) { if (busy == null) start(podcast) }
}

@Composable
internal fun rememberNewestPlayer(catalog: PodcastCatalog, command: (Command) -> Unit, open: (Podcast) -> Unit): NewestPlayer {
    val scope = rememberCoroutineScope()
    val send by rememberUpdatedState(command)
    val show by rememberUpdatedState(open)
    return remember(catalog) {
        lateinit var player: NewestPlayer
        player = NewestPlayer { podcast ->
            player.busy = podcast.id
            scope.launch {
                val newest = try {
                    withContext(podcastLoading) { catalog.episodes(podcast) }.let { all -> all.maxByOrNull { it.publishedAt ?: 0 } }
                } catch (_: IOException) {
                    null
                }
                player.busy = null
                // A show that does not answer explains itself on its own page.
                if (newest == null) show(podcast) else send(Command.PlayEpisode(podcast, newest))
            }
        }
        player
    }
}
