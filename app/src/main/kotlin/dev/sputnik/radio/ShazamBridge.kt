package dev.sputnik.radio

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

const val SHAZAM = "com.shazam.android"
private const val START_TAGGING = "com.shazam.android.intent.actions.START_TAGGING"

/** How a song gets recognized when the station does not name it. */
interface Recognizer {
    /** The recognition app is installed. */
    val available: Boolean

    /** Opens the recognition app, asking it to start listening at once. */
    fun start()
}

/**
 * Hands over to Shazam. The title comes back when the listener shares the song from there to this app.
 * Reading Shazam's notification instead would need notification access, and Android refuses to install
 * apps from outside the Play Store that ask for it.
 */
class ShazamRecognizer(private val context: Context) : Recognizer {
    override val available: Boolean get() = context.packageManager.getLaunchIntentForPackage(SHAZAM) != null

    override fun start() {
        val tagging = Intent(START_TAGGING).setPackage(SHAZAM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { context.startActivity(tagging) }.isSuccess
        if (!opened) context.packageManager.getLaunchIntentForPackage(SHAZAM)?.let { open ->
            runCatching { context.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}

@Composable
internal fun rememberRecognizer(): Recognizer {
    val context = LocalContext.current.applicationContext
    return remember(context) { ShazamRecognizer(context) }
}
