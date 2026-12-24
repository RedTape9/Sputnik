package dev.sputnik.radio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val OPEN_WARNINGS = "dev.sputnik.radio.OPEN_WARNINGS"
private const val CHANNEL = "warnings"
private const val EVERY_MS = 5 * 60_000L
private const val RETRY_MS = 60_000L

/** What is known about the chosen district. No district means that the listener has not asked for warnings. */
data class WarningState(
    val district: District? = null,
    val warnings: List<OfficialWarning> = emptyList(),
    /** When the authorities last answered; null before the first answer. */
    val checkedAt: Long? = null,
    /** The last attempt failed, so [warnings] may be out of date. */
    val failed: Boolean = false,
)

/** The chosen district and which warnings have been announced, kept on the device. */
interface WarningNotes {
    var district: District?
    var announced: Set<String>
}

class RememberedWarnings(override var district: District? = null, override var announced: Set<String> = emptySet()) : WarningNotes

class LocalWarnings(context: Context) : WarningNotes {
    private val notes = context.applicationContext.getSharedPreferences("warnings", Context.MODE_PRIVATE)
    override var district: District?
        get() = notes.getString("district", null)?.let(::parseDistricts)?.firstOrNull()
        set(value) = notes.edit { if (value == null) remove("district") else putString("district", "${value.key};${value.name}") }
    override var announced: Set<String>
        get() = notes.getStringSet("announced", emptySet()).orEmpty().toSet()
        set(value) = notes.edit { putStringSet("announced", value) }
}

/**
 * Asks the authorities about the chosen district: every five minutes while Sputnik plays or is on screen, and never
 * otherwise. Each pressing warning is announced once.
 */
class WarningWatch(
    private val source: WarningSource,
    private val notes: WarningNotes,
    private val announce: (OfficialWarning) -> Unit,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val current = MutableStateFlow(WarningState(notes.district))
    val state: StateFlow<WarningState> = current.asStateFlow()
    private var next = 0L

    /** Called again and again by whoever is active; asks only when it is time. */
    @Synchronized fun due() {
        val district = current.value.district ?: return
        val now = clock()
        // A clock set back must not silence the warnings until it has caught up.
        if (now < next && next - now <= EVERY_MS) return
        next = now + EVERY_MS
        scope.launch { ask(district) }
    }

    /** Null switches the warnings off: nothing is asked any more and what was known is forgotten. */
    @Synchronized fun choose(district: District?) {
        notes.district = district
        notes.announced = emptySet()
        current.value = WarningState(district)
        next = 0
        due()
    }

    fun text(id: String, language: String): WarningText = source.text(id, language)

    private fun ask(district: District) {
        val answer = try {
            source.current(district)
        } catch (_: IOException) {
            synchronized(this) {
                if (current.value.district == district) { current.update { it.copy(failed = true) }; next = clock() + RETRY_MS }
            }
            return
        }
        val fresh = synchronized(this) {
            // An answer for a district that has been changed meanwhile is of no use.
            if (current.value.district != district) return
            val inForce = answer.inForce(clock())
            current.value = WarningState(district, inForce, clock())
            val known = notes.announced
            notes.announced = inForce.filter { it.pressing }.mapTo(mutableSetOf()) { it.id }
            inForce.filter { it.pressing && it.id !in known }
        }
        fresh.forEach(announce)
    }

    companion object {
        private var shared: WarningWatch? = null

        /** Player and screen share one, so nothing is asked or announced twice. */
        @Synchronized fun of(context: Context): WarningWatch = shared ?: context.applicationContext.let { app ->
            WarningWatch(warningSource(), LocalWarnings(app), { announceWarning(app, it) }).also { shared = it }
        }

        internal fun forget() { shared = null }
    }
}

/** Where warnings come from. Tests replace it so that no test depends on the network. */
internal var warningSource: () -> WarningSource = { FederalWarnings() }

internal fun announceWarning(context: Context, warning: OfficialWarning) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(CHANNEL) == null) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.warnings), NotificationManager.IMPORTANCE_HIGH))
    }
    val open = PendingIntent.getActivity(
        context, warning.id.hashCode(), Intent(context, MainActivity::class.java).setAction(OPEN_WARNINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val headline = warning.headline(Locale.getDefault().language)
    val notification = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.warning)
        .setContentTitle(context.getString(R.string.warning_official))
        .setContentText(headline)
        .setStyle(NotificationCompat.BigTextStyle().bigText(headline))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .setContentIntent(open)
        .build()
    runCatching { manager.notify(warning.id.hashCode(), notification) }
}
