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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
 * Speech becomes text by Android itself, on the phone, for any app that plays sound. Sputnik cannot switch it on;
 * it explains what it does and opens the right page.
 */
@Composable
internal fun CaptionsDialog(dismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.captions)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.captions_what))
                Text(stringResource(R.string.captions_how))
                Text(stringResource(R.string.captions_limits), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(onClick = { dismiss(); context.openCaptions() }, modifier = Modifier.testTag("openCaptions")) { Text(stringResource(R.string.captions_open)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
}
