package dev.sputnik.radio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Which of the results are shown. */
internal enum class ResultKind(val tag: String) { ALL("resultsAll"), STATIONS("resultsStations"), PODCASTS("resultsPodcasts") }

/** How many of each kind the mixed page of results shows before asking for more. */
internal const val FIRST_RESULTS = 4

private class Topic(val label: Int, val icon: Int, val ground: Color, val tone: Color, val term: String)

private val topics = listOf(
    Topic(R.string.genre_news, R.drawable.genre_news, Color(0xFF1C3A5E), Color(0xFF9CCBFF), "news"),
    Topic(R.string.genre_pop, R.drawable.music_note, Color(0xFF5C2A3A), Color(0xFFFFB8C9), "pop"),
    Topic(R.string.genre_rock, R.drawable.genre_rock, Color(0xFF3F2A5C), Color(0xFFD5B8FF), "rock"),
    Topic(R.string.genre_jazz, R.drawable.genre_jazz, Color(0xFF4A3A14), Color(0xFFFFDE8A), "jazz"),
    Topic(R.string.genre_classical, R.drawable.genre_classical, Color(0xFF1E3F52), Color(0xFFA5E4FF), "classical"),
    Topic(R.string.genre_sport, R.drawable.genre_sport, Color(0xFF14483F), Color(0xFF8FF2D2), "sports"),
)

/** Something to choose from before a word is typed. */
@Composable
internal fun BrowseTiles(country: String, modifier: Modifier = Modifier, topic: (String) -> Unit, home: () -> Unit, charts: () -> Unit) {
    val tiles = buildList<@Composable (Modifier) -> Unit> {
        topics.forEach { one -> add { BrowseTile(stringResource(one.label), one.icon, one.ground, one.tone, "genre-${one.term}", it) { topic(one.term) } } }
        if (country.isNotBlank()) add { BrowseTile(country, R.drawable.flag, Color(0xFF3F2A5C), Color(0xFFD5B8FF), "browseCountry", it, home) }
        add { BrowseTile(stringResource(R.string.browse_podcasts), R.drawable.podcasts, Color(0xFF1C3A5E), Color(0xFF9CCBFF), "browsePodcasts", it, charts) }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.browse), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleMedium)
        tiles.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { it(Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// The same dark ground in both looks: the coloured sign needs something it stands out on.
@Composable
private fun BrowseTile(label: String, icon: Int, ground: Color, tone: Color, tag: String, modifier: Modifier, open: () -> Unit) {
    Surface(onClick = open, modifier = modifier.heightIn(min = 72.dp).testTag(tag), shape = RoundedCornerShape(16.dp), color = ground, contentColor = Color.White) {
        Box(Modifier.padding(start = 14.dp, top = 12.dp, end = 10.dp, bottom = 8.dp)) {
            Text(label, Modifier.padding(end = 34.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(painterResource(icon), null, Modifier.align(Alignment.BottomEnd).size(28.dp), tint = tone)
        }
    }
}

@Composable
internal fun ResultPills(kind: ResultKind, stations: Int, podcasts: Int, choose: (ResultKind) -> Unit) = Pills(
    listOf(
        Triple(stringResource(R.string.view_all), ResultKind.ALL.tag, kind == ResultKind.ALL),
        Triple(stringResource(R.string.results_stations, stations), ResultKind.STATIONS.tag, kind == ResultKind.STATIONS),
        Triple(stringResource(R.string.results_podcasts, podcasts), ResultKind.PODCASTS.tag, kind == ResultKind.PODCASTS),
    ),
) { choose(ResultKind.entries[it]) }

/** The way to the results that are not on the page. */
@Composable
internal fun MoreResults(label: String, tag: String, modifier: Modifier = Modifier, open: () -> Unit) {
    Box(modifier.clickable(onClick = open).heightIn(min = 48.dp).padding(horizontal = 20.dp).testTag(tag), Alignment.CenterStart) { Text(label, fontWeight = FontWeight.Bold) }
}
