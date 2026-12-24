package dev.sputnik.radio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect

/** The part of the captions dialog that lets Sputnik itself write along: which language, and what it takes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiveChoice(live: LiveCaptions, spoken: Spoken, choose: (Spoken) -> Unit) {
    val missing = remember(spoken) { live.missing(spoken) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.live_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.live_what))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spoken.entries.filter { it in live.languages }.forEach { one ->
                FilterChip(selected = one == spoken, onClick = { choose(one) }, label = { Text(one.ownName) }, modifier = Modifier.heightIn(min = 48.dp).testTag("live-${one.name}"))
            }
        }
        Text(
            if (missing > 0) stringResource(R.string.own_transcript_fetch, (missing + 999_999) / 1_000_000) else stringResource(R.string.own_transcript_ready),
            Modifier.testTag("liveFetch"),
        )
        Text(stringResource(R.string.live_limits), style = MaterialTheme.typography.bodySmall)
    }
}

/** What is being said, in place of the picture. The newest words are always in sight. */
@Composable
internal fun LiveCard(text: LiveText, live: LiveCaptions, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    LifecycleStartEffect(live) {
        live.watched(true)
        onStopOrDispose { live.watched(false) }
    }
    // Reading needs no touch, so the screen would go dark in the middle of a sentence.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Surface(modifier.testTag("liveCard"), shape = RoundedCornerShape(20.dp), color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.captions), null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                Text(
                    stringResource(R.string.captions) + text.spoken?.let { ": " + it.ownName }.orEmpty(), Modifier.weight(1f).padding(start = 8.dp),
                    style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                IconButton(onClick = live::stop, modifier = Modifier.testTag("liveStop")) { Icon(Icons.Default.Close, stringResource(R.string.live_stop)) }
            }
            val scroll = rememberScrollState()
            LaunchedEffect(text.lines, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (text.step) {
                    LiveStep.FETCHING -> {
                        Text(stringResource(R.string.own_transcript_fetching) + text.share?.let { ": ${(it * 100).toInt()} %" }.orEmpty(), Modifier.testTag("liveStatus"))
                        LinearProgressIndicator({ text.share ?: 0f }, Modifier.fillMaxWidth())
                    }
                    LiveStep.STARTING -> Text(stringResource(R.string.live_starting), Modifier.testTag("liveStatus"))
                    LiveStep.FAILED -> text.problem?.let { Text(stringResource(it.explained), Modifier.testTag("liveStatus"), color = colors.error) }
                    else -> if (text.lines.isEmpty()) Text(stringResource(R.string.live_listening), Modifier.testTag("liveStatus"), color = colors.onSurfaceVariant)
                }
                text.lines.forEachIndexed { at, line ->
                    val newest = at == text.lines.lastIndex
                    Text(
                        line.text, if (newest) Modifier.testTag("liveNewest") else Modifier, style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (newest) FontWeight.Medium else null, color = if (newest) colors.onSurface else colors.onSurfaceVariant,
                    )
                }
            }
            if (text.slow) Text(stringResource(R.string.live_slow), Modifier.padding(horizontal = 16.dp, vertical = 6.dp).testTag("liveSlow"), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            else Spacer(Modifier.height(10.dp))
        }
    }
}
