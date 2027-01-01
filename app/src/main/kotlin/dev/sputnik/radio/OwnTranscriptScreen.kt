package dev.sputnik.radio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withContext

/** Languages are named the way their own speakers name them. */
internal val Spoken.ownName: String get() = when (this) { Spoken.RU -> "Русский"; Spoken.EN -> "English"; Spoken.DE -> "Deutsch" }

internal val TranscriptProblem.explained: Int get() = when (this) {
    TranscriptProblem.EPISODE -> R.string.own_transcript_no_episode
    TranscriptProblem.NETWORK -> R.string.own_transcript_no_network
    TranscriptProblem.WIFI_ONLY -> R.string.own_transcript_wifi_only
    TranscriptProblem.SPACE -> R.string.own_transcript_no_space
    TranscriptProblem.SOUND -> R.string.own_transcript_no_sound
    TranscriptProblem.MEMORY -> R.string.own_transcript_no_memory
    TranscriptProblem.BUSY -> R.string.live_busy
}

/** The way to a text the phone writes itself: the offer, the progress, and the text as soon as there is some. */
@Composable
internal fun OwnTranscriptPage(on: EpisodeOnAir, own: OwnTranscripts, command: (Command) -> Unit, dismiss: () -> Unit) {
    val all by own.work.collectAsState()
    val key = transcriptKey(on.podcast, on.episode)
    val work = all.firstOrNull { it.key == key }
    var reading by remember { mutableStateOf(false) }
    val made by produceState<Pair<Boolean, OwnTranscript?>>(false to null, key, work?.share, work?.step) {
        value = true to withContext(podcastLoading) { own.read(on.podcast, on.episode) }
    }
    val text = made.second
    when {
        !made.first -> Unit
        text != null && (text.complete || reading) -> TranscriptScreen(
            on, { text.text }, command,
            when {
                text.published -> null
                text.complete -> R.string.own_transcript_note
                else -> R.string.own_transcript_note_unfinished
            },
            // While the phone is still writing, the text would only come back.
            delete = if (work?.busy == true) null else {
                { own.remove(on.podcast, on.episode); dismiss() }
            },
            deleteInfo = if (text.published) R.string.transcript_delete_published else R.string.transcript_delete_info,
            dismiss = dismiss,
        )
        else -> OwnTranscriptDialog(on, own, work, text, { reading = true }, dismiss)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OwnTranscriptDialog(on: EpisodeOnAir, own: OwnTranscripts, work: TranscriptWork?, made: OwnTranscript?, read: () -> Unit, dismiss: () -> Unit) {
    val busy = work?.busy == true
    val planned = work?.step == TranscriptStep.PLANNED
    var spoken by remember { mutableStateOf(made?.spoken ?: guessSpoken(on.podcast, on.episode).takeIf { it in own.languages } ?: own.languages.firstOrNull() ?: Spoken.EN) }
    val ready = remember(work?.step) { own.ready(on.podcast, on.episode) }
    val missing = remember(spoken, work?.step) { own.missing(spoken) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(if (busy || planned) R.string.own_transcript_busy else R.string.own_transcript_make)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (planned) {
                    Text(stringResource(R.string.write_waiting), Modifier.testTag("transcriptPlanned"))
                } else if (busy) {
                    val step = stringResource(
                        when (work?.step) {
                            TranscriptStep.EPISODE -> R.string.own_transcript_episode_coming
                            TranscriptStep.FETCHING -> R.string.own_transcript_fetching
                            TranscriptStep.WRITING -> R.string.own_transcript_writing
                            else -> R.string.own_transcript_waiting
                        },
                    )
                    Text(work?.share?.let { "$step: ${(it * 100).toInt()} %" } ?: step, Modifier.testTag("transcriptProgress"))
                    val share = work?.share
                    if (share == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else LinearProgressIndicator({ share }, Modifier.fillMaxWidth())
                    Text(stringResource(R.string.own_transcript_go_on), style = MaterialTheme.typography.bodySmall)
                } else {
                    work?.problem?.let { Text(stringResource(it.explained), Modifier.testTag("transcriptProblem"), color = MaterialTheme.colorScheme.error) }
                    Text(stringResource(R.string.own_transcript_what))
                    if (!ready) Text(stringResource(R.string.own_transcript_episode_first), Modifier.testTag("episodeFirst"))
                    Text(stringResource(R.string.own_transcript_language), fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Spoken.entries.filter { it in own.languages }.forEach { one ->
                            FilterChip(selected = one == spoken, onClick = { spoken = one }, label = { Text(one.ownName) }, modifier = Modifier.heightIn(min = 48.dp).testTag("spoken-${one.name}"))
                        }
                    }
                    Text(
                        if (missing > 0) stringResource(R.string.own_transcript_fetch, (missing + 999_999) / 1_000_000) else stringResource(R.string.own_transcript_ready),
                        Modifier.testTag("transcriptFetch"),
                    )
                    Text(stringResource(R.string.own_transcript_limits), style = MaterialTheme.typography.bodySmall)
                }
                if (made != null && made.text.lines.isNotEmpty()) {
                    OutlinedButton(onClick = read, modifier = Modifier.fillMaxWidth().testTag("readSoFar")) { Text(stringResource(R.string.own_transcript_read, clock(made.doneMs))) }
                }
            }
        },
        confirmButton = {
            if (planned) TextButton(onClick = { own.cancelLater(on.podcast, on.episode) }, modifier = Modifier.testTag("cancelPlan")) { Text(stringResource(R.string.write_forget)) }
            else if (busy) TextButton(onClick = { if (work?.step == TranscriptStep.EPISODE) own.cancelLater(on.podcast, on.episode) else own.stop() }, modifier = Modifier.testTag("stopTranscript")) { Text(stringResource(R.string.own_transcript_stop)) }
            else Button(onClick = { if (ready) own.start(on.podcast, on.episode, spoken) else own.fetchAndStart(on.podcast, on.episode, spoken) }, modifier = Modifier.testTag("startTranscript")) {
                Text(
                    stringResource(
                        when {
                            !ready -> R.string.own_transcript_fetch_start
                            made != null && made.spoken == spoken -> R.string.own_transcript_continue
                            else -> R.string.own_transcript_start
                        },
                    ),
                )
            }
        },
        dismissButton = { TextButton(onClick = dismiss, modifier = Modifier.testTag("transcriptLater")) { Text(stringResource(R.string.close)) } },
    )
}
