package dev.sputnik.radio

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The page of Android Auto's own settings; null when Android Auto is not on this phone. */
internal fun Context.carSettings(): Intent? =
    listOf(
        Intent("com.google.android.projection.gearhead.SETTINGS").setPackage(ANDROID_AUTO),
        Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(ANDROID_AUTO),
    ).firstOrNull { it.resolveActivity(packageManager) != null } ?: packageManager.getLaunchIntentForPackage(ANDROID_AUTO)

/** What Sputnik does in the car, and how Android Auto is told to show an app from outside the Play Store. */
@Composable
internal fun CarDialog(dismiss: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { context.carSettings() }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.car)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.car_what))
                Text(stringResource(R.string.car_why), fontWeight = FontWeight.Bold)
                listOf(R.string.car_step1, R.string.car_step2, R.string.car_step3, R.string.car_step4).forEachIndexed { index, step ->
                    Row {
                        Text("${index + 1}.", Modifier.width(24.dp), fontWeight = FontWeight.Bold)
                        Text(stringResource(step), Modifier.weight(1f))
                    }
                }
                if (settings == null) Text(stringResource(R.string.car_missing), Modifier.testTag("carMissing"), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            if (settings != null) Button(onClick = { runCatching { context.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }, modifier = Modifier.testTag("carSettings")) { Text(stringResource(R.string.car_open)) }
        },
        dismissButton = { TextButton(onClick = dismiss, modifier = Modifier.testTag("carClose")) { Text(stringResource(R.string.close)) } },
    )
}
