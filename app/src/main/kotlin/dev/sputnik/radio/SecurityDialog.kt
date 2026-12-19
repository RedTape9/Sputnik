package dev.sputnik.radio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** The one security choice the listener has: whether stations may be played over unencrypted http. */
@Composable
fun SecurityDialog(plain: Boolean, onPlain: (Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_security)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth().toggleable(plain, role = Role.Switch, onValueChange = onPlain).testTag("plainStreams"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.plain_streams), Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = plain, onCheckedChange = null)
                }
                Text(
                    stringResource(if (plain) R.string.plain_streams_on else R.string.plain_streams_off),
                    Modifier.testTag("plainStreamsState"), style = MaterialTheme.typography.bodyMedium,
                )
                Text(stringResource(R.string.plain_streams_risk), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("securityClose")) { Text(stringResource(R.string.close)) } },
    )
}
