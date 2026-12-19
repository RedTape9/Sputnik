package dev.sputnik.radio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val topics = listOf(
    R.string.help_silent to R.string.help_silent_answer,
    R.string.help_data to R.string.help_data_answer,
    R.string.help_add to R.string.help_add_answer,
    R.string.help_favorites to R.string.help_favorites_answer,
    R.string.help_privacy to R.string.help_privacy_answer,
)

/** Short answers to the questions listeners ask most, available offline in the app language. */
@Composable
internal fun HelpDialog(dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.help)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                topics.forEach { (question, answer) ->
                    Text(stringResource(question), fontWeight = FontWeight.Bold)
                    Text(stringResource(answer), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
    )
}
