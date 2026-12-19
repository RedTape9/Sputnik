package dev.sputnik.radio

import android.app.ActivityOptions
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat

const val SHAZAM = "com.shazam.android"
private const val START_TAGGING = "com.shazam.android.intent.actions.START_TAGGING"
private const val EXPECT_MS = 3 * 60_000L

/** How a song gets recognized when the station does not name it. */
interface Recognizer {
    /** The recognition app is installed. */
    val available: Boolean

    /** The listener allowed this app to read the result, so the title arrives by itself. */
    val automatic: Boolean

    /** Starts recognizing. True when it runs in the background, false when the recognition app was opened. */
    fun start(): Boolean

    /** Opens the system page where the listener can allow reading the result. */
    fun allow()
}

class ShazamRecognizer(private val context: Context) : Recognizer {
    override val available: Boolean get() = context.packageManager.getLaunchIntentForPackage(SHAZAM) != null

    override val automatic: Boolean get() = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    override fun start(): Boolean {
        ShazamListener.expectUntil = SystemClock.elapsedRealtime() + EXPECT_MS
        if (ShazamListener.tapShazam()) return true
        val tagging = Intent(START_TAGGING).setPackage(SHAZAM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { context.startActivity(tagging) }.isSuccess
        if (!opened) context.packageManager.getLaunchIntentForPackage(SHAZAM)?.let { open ->
            runCatching { context.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        return false
    }

    override fun allow() {
        val settings = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(settings) }
    }
}

@Composable
internal fun rememberRecognizer(): Recognizer {
    val context = LocalContext.current.applicationContext
    return remember(context) { ShazamRecognizer(context) }
}

/**
 * Reads the result of the recognition app from its notification, and nothing else:
 * notifications of other apps are ignored, and its own only count shortly after the listener asked for a song.
 */
class ShazamListener : NotificationListenerService() {
    override fun onListenerConnected() {
        connected = this
    }

    override fun onListenerDisconnected() {
        if (connected === this) connected = null
    }

    override fun onNotificationPosted(posted: StatusBarNotification?) {
        val notification = posted?.takeIf { it.packageName == SHAZAM }?.notification ?: return
        if (SystemClock.elapsedRealtime() > expectUntil || notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        val track = recognizedTrack(
            notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        ) ?: return
        expectUntil = 0
        PlaybackLink.commands?.invoke(Command.Recognized(track))
    }

    companion object {
        @Volatile internal var expectUntil = 0L
        @Volatile private var connected: ShazamListener? = null

        /**
         * Presses the recognition app's own "tap to recognize" notification, so nothing has to be opened.
         * False when access is missing or that notification is switched off in the recognition app.
         */
        internal fun tapShazam(): Boolean {
            val listener = connected ?: return false
            val standing = runCatching { listener.activeNotifications }.getOrNull().orEmpty()
                .firstOrNull { it.packageName == SHAZAM && it.notification.flags and Notification.FLAG_ONGOING_EVENT != 0 }
                ?: return false
            val press = standing.notification.contentIntent ?: standing.notification.actions?.firstOrNull()?.actionIntent ?: return false
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val allowed = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    press.send(listener, 0, null, null, null, null, allowed.toBundle())
                } else {
                    press.send()
                }
            }.isSuccess
        }

        internal fun component(context: Context) = ComponentName(context, ShazamListener::class.java)
    }
}
