package dev.sputnik.radio

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Two models at once would need too much memory, so whoever uses one holds this. */
internal val SpeechTurn = ReentrantLock()

enum class LiveStep { OFF, FETCHING, STARTING, LISTENING, FAILED }

/** [slow]: the phone does not keep up and parts are missing. */
data class LiveText(
    val step: LiveStep = LiveStep.OFF, val spoken: Spoken? = null, val lines: List<TranscriptLine> = emptyList(),
    val share: Float? = null, val slow: Boolean = false, val problem: TranscriptProblem? = null,
) {
    val on: Boolean get() = step != LiveStep.OFF
}

/** Text for what is playing right now, written by the phone itself. */
interface LiveCaptions {
    val state: StateFlow<LiveText>
    val languages: Set<Spoken>
    fun missing(spoken: Spoken): Long
    fun start(spoken: Spoken)
    fun stop()

    /** Nothing is written down while nobody looks: it would only cost battery. */
    fun watched(looking: Boolean)
}

object NoLiveCaptions : LiveCaptions {
    override val state = MutableStateFlow(LiveText())
    override val languages = emptySet<Spoken>()
    override fun missing(spoken: Spoken) = 0L
    override fun start(spoken: Spoken) = Unit
    override fun stop() = Unit
    override fun watched(looking: Boolean) = Unit
}

/** The work behind the captions, without anything of Android, so that it can be tested. */
class LiveJob(
    private val models: ModelStore,
    private val network: () -> TranscriptProblem?,
    private val space: () -> Long,
    private val load: (Spoken) -> LoadedSpeech,
    /** The next piece of sound, or null when none came for a while. */
    private val next: () -> HeardSound?,
    private val going: () -> Boolean,
    private val say: ((LiveText) -> LiveText) -> Unit,
) {
    fun run(spoken: Spoken) {
        val problem = try {
            fetch(spoken) ?: if (going()) listen(spoken) else null
        } catch (_: OutOfMemoryError) {
            TranscriptProblem.MEMORY
        } catch (_: RuntimeException) {
            TranscriptProblem.SOUND
        } catch (_: ai.onnxruntime.OrtException) {
            TranscriptProblem.MEMORY
        }
        if (problem != null && going()) say { LiveText(LiveStep.FAILED, spoken, problem = problem) }
    }

    private fun fetch(spoken: Spoken): TranscriptProblem? {
        val model = modelFor(spoken)
        val missing = models.missing(model)
        if (missing == 0L) return null
        network()?.let { return it }
        if (space() < missing + SPARE) return TranscriptProblem.SPACE
        fun share(done: Long) = say { it.copy(step = LiveStep.FETCHING, share = (done.toFloat() / model.bytes).coerceIn(0f, 1f)) }
        share(model.bytes - missing)
        return try {
            models.fetch(model, going, ::share)
            null
        } catch (_: IOException) {
            TranscriptProblem.NETWORK
        }
    }

    private fun listen(spoken: Spoken): TranscriptProblem? {
        say { it.copy(step = LiveStep.STARTING, share = null) }
        load(spoken).use { speech ->
            say { it.copy(step = LiveStep.LISTENING) }
            val ear = LiveEar()
            while (going()) {
                val piece = next() ?: continue
                val before = ear.leftOut
                ear.hear(piece)
                if (ear.leftOut > before) say { it.copy(slow = true) }
                val stretch = ear.next() ?: continue
                val words = speech.words(stretch)
                if (going()) say { it.copy(lines = it.lines.heard(words)) }
            }
        }
        return null
    }

    private companion object {
        const val SPARE = 200_000_000L
    }
}

class LocalLiveCaptions internal constructor(private val app: Context) : LiveCaptions {
    private val models = speechFolder(app)
    override val state = MutableStateFlow(LiveText())
    override val languages: Set<Spoken> by lazy { phoneLanguages(app) }
    override fun missing(spoken: Spoken) = models.missing(modelFor(spoken))

    private val pieces = LinkedBlockingQueue<HeardSound>(QUEUE)
    @Volatile private var looking = false
    @Volatile private var leftAt = 0L
    @Volatile private var run = 0

    /** Where the player delivers its sound; null while nobody reads along. */
    val ear: ((HeardSound) -> Unit)? get() = if (looking && state.value.step == LiveStep.LISTENING) ::hear else null

    // Called from the player's own thread, which must never wait: a full queue loses its oldest piece.
    private fun hear(piece: HeardSound) { while (!pieces.offer(piece)) pieces.poll() }

    @Synchronized override fun start(spoken: Spoken) {
        val mine = ++run
        pieces.clear()
        state.value = LiveText(LiveStep.STARTING, spoken)
        thread(name = "captions", priority = Thread.NORM_PRIORITY - 1) {
            // A transcript that is being written goes first.
            if (!SpeechTurn.tryLock(TURN_S, TimeUnit.SECONDS)) {
                say(mine) { LiveText(LiveStep.FAILED, spoken, problem = TranscriptProblem.BUSY) }
                return@thread
            }
            try {
                val rules = ListeningPreferences(app).profiles
                LiveJob(
                    models, { fetchHindrance(app, rules) }, { app.noBackupFilesDir.usableSpace },
                    { loadSpeech(it, models, speechThreads()) }, {
                        // Nobody has looked for a while: the memory is given back.
                        if (!looking && SystemClock.elapsedRealtime() - leftAt > AWAY_MS) stop()
                        pieces.poll(1, TimeUnit.SECONDS)
                    }, { run == mine }, { say(mine, it) },
                ).run(spoken)
            } finally {
                SpeechTurn.unlock()
            }
        }
    }

    private fun say(mine: Int, change: (LiveText) -> LiveText) = synchronized(this) { if (run == mine) state.update(change) }

    @Synchronized override fun stop() {
        run++
        pieces.clear()
        state.value = LiveText()
    }

    /** Another station or episode: what was said before belongs to the one before. */
    @Synchronized fun afresh() {
        pieces.clear()
        hear(HeardSound(FloatArray(0), 0))
        state.update { it.copy(lines = emptyList(), slow = false) }
    }

    override fun watched(looking: Boolean) {
        if (looking && !this.looking) hear(HeardSound(FloatArray(0), 0))
        if (!looking) leftAt = SystemClock.elapsedRealtime()
        this.looking = looking
    }

    companion object {
        /** Pieces are a few hundredths of a second long; this is well over the time the ear keeps. */
        private const val QUEUE = 2_000
        private const val TURN_S = 3L
        private const val AWAY_MS = 120_000L
        @Volatile private var shared: LocalLiveCaptions? = null

        /** One for the app: the player feeds it, the screen reads it. */
        @Synchronized fun of(context: Context): LocalLiveCaptions = shared ?: LocalLiveCaptions(context.applicationContext).also { shared = it }
    }
}

internal fun speechThreads(): Int = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)

/** Languages this phone has the processor and enough memory for. */
internal fun phoneLanguages(context: Context): Set<Spoken> {
    val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(it) }.totalMem
    return spokenFor("arm64-v8a" in Build.SUPPORTED_ABIS, memory)
}
