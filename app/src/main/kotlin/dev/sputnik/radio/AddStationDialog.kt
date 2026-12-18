package dev.sputnik.radio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

internal val Rejection.explanation get() = when (this) {
    Rejection.ADDRESS_EMPTY, Rejection.ADDRESS_MALFORMED, Rejection.ADDRESS_SCHEME,
    Rejection.ADDRESS_CREDENTIALS, Rejection.ADDRESS_TOO_LONG, Rejection.UNSAFE_REFERENCE -> R.string.add_error_address
    Rejection.INSECURE -> R.string.add_error_insecure
    Rejection.WEB_PAGE -> R.string.add_error_page
    Rejection.NOT_FOUND, Rejection.SERVER_REFUSED, Rejection.UNREACHABLE -> R.string.add_error_unreachable
    Rejection.UNSUPPORTED, Rejection.EMPTY_PLAYLIST -> R.string.add_error_format
    Rejection.TOO_MANY_REDIRECTS, Rejection.PLAYLIST_LOOP, Rejection.PLAYLIST_TOO_DEEP -> R.string.add_error_loop
}

@Composable
internal fun AddStationDialog(adding: Adding, add: (String) -> Unit, dismiss: () -> Unit) {
    var address by remember { mutableStateOf("") }
    LaunchedEffect(adding) {
        if (adding == Adding.Done) dismiss()
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.add_station)) },
        text = {
            Column {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it.trim() },
                    label = { Text(stringResource(R.string.address)) },
                    singleLine = true,
                    isError = adding is Adding.Failed,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth().testTag("address"),
                )
                val note = when (adding) {
                    is Adding.Failed -> adding.reason.explanation
                    Adding.Checking -> R.string.checking
                    else -> R.string.add_info
                }
                Text(
                    stringResource(note), Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (adding is Adding.Failed) MaterialTheme.colorScheme.error else LocalContentColor.current,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { add(address) },
                enabled = address.isNotEmpty() && adding != Adding.Checking,
                modifier = Modifier.testTag("addConfirm"),
            ) { Text(stringResource(R.string.add)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
