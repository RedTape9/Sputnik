package dev.sputnik.radio

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Android's own page for Live Caption; the system's settings open it the same way. */
internal const val LIVE_CAPTION = "com.android.settings.action.live_caption"

/** Live Caption came with Android 10. Whether a phone really has it only shows when its page is opened. */
internal val captionsPossible: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

/** Opens the Live Caption page, or the accessibility settings on phones that keep it elsewhere. */
internal fun Context.openCaptions() {
    for (action in listOf(LIVE_CAPTION, Settings.ACTION_ACCESSIBILITY_SETTINGS)) {
        try {
            return startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            // Not on this phone: the next, more general page.
        } catch (_: SecurityException) {
            // A maker that keeps the page to itself.
        }
    }
}

/**
 * Speech becomes text by Android itself, on the phone, for any app that plays sound. Sputnik cannot switch that on;
 * it opens the right page. It can keep the captions away from its own sound, and that is what the switch does.
 */
@Composable
internal fun CaptionsDialog(allowed: Boolean, allow: (Boolean) -> Unit, live: LiveCaptions = NoLiveCaptions, guess: Spoken? = null, dismiss: () -> Unit) {
    val context = LocalContext.current
    val own = live.languages.isNotEmpty()
    var spoken by remember { mutableStateOf(live.state.value.spoken ?: guess?.takeIf { it in live.languages } ?: live.languages.firstOrNull() ?: Spoken.EN) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.captions)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (own) {
                    LiveChoice(live, spoken) { spoken = it }
                    if (captionsPossible) {
                        HorizontalDivider()
                        Text(stringResource(R.string.live_android), style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (captionsPossible) Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(allowed, role = Role.Switch, onValueChange = allow).testTag("captionsSwitch"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.captions_switch), Modifier.weight(1f).padding(end = 12.dp), fontWeight = FontWeight.Bold)
                    Switch(checked = allowed, onCheckedChange = null)
                }
                if (!captionsPossible) Unit else if (allowed) {
                    Text(stringResource(R.string.captions_how))
                    Text(stringResource(R.string.captions_quality))
                    Text(stringResource(R.string.captions_what), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.captions_limits), style = MaterialTheme.typography.bodySmall)
                    if (own) OutlinedButton(onClick = { dismiss(); context.openCaptions() }, modifier = Modifier.testTag("openCaptions")) { Text(stringResource(R.string.captions_open)) }
                } else {
                    Text(stringResource(R.string.captions_blocked), Modifier.testTag("captionsBlocked"))
                }
            }
        },
        confirmButton = {
            if (own) Button(onClick = { live.start(spoken); dismiss() }, modifier = Modifier.testTag("liveStart")) { Text(stringResource(R.string.live_start)) }
            else if (allowed) Button(onClick = { dismiss(); context.openCaptions() }, modifier = Modifier.testTag("openCaptions")) { Text(stringResource(R.string.captions_open)) }
        },
        dismissButton = { TextButton(onClick = dismiss, modifier = Modifier.testTag("captionsClose")) { Text(stringResource(R.string.close)) } },
    )
}
