package dev.sputnik.radio

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the phone is doing for a transcript right now, or why it had to give up. */
data class TranscriptWork(val key: String, val step: TranscriptStep, val share: Float? = null, val problem: TranscriptProblem? = null)

/** [PLANNED] waits for the charger, [EPISODE] for the episode to arrive on the phone; everything else is under way or over. */
enum class TranscriptStep { PLANNED, EPISODE, WAITING, FETCHING, WRITING, FAILED }

val TranscriptWork.busy: Boolean get() = step != TranscriptStep.FAILED && step != TranscriptStep.PLANNED

enum class TranscriptProblem { EPISODE, NETWORK, WIFI_ONLY, SPACE, SOUND, MEMORY, BUSY }

/** Transcripts the phone writes itself, for saved episodes whose show publishes none. */
interface OwnTranscripts {
    val work: StateFlow<List<TranscriptWork>>

    /** Whether the episode has such a text or could get one here. */
    fun offered(podcast: Podcast, episode: Episode): Boolean
    fun read(podcast: Podcast, episode: Episode): OwnTranscript?

    /** Whether there is a text already, finished or not. */
    fun has(podcast: Podcast, episode: Episode): Boolean = read(podcast, episode) != null

    /** Whether the episode is on the phone, so that the writing can begin at once. */
    fun ready(podcast: Podcast, episode: Episode): Boolean = true

    /** Saves the episode first and writes it down as soon as it is here. */
    fun fetchAndStart(podcast: Podcast, episode: Episode, spoken: Spoken) = Unit

    /** Throws the written text away; the episode itself stays. */
    fun remove(podcast: Podcast, episode: Episode)

    /** Languages this phone has enough memory for. */
    val languages: Set<Spoken>

    /** How much has to be fetched before [spoken] can be written down; 0 when everything is here. */
    fun missing(spoken: Spoken): Long
    fun start(podcast: Podcast, episode: Episode, spoken: Spoken)
    fun stop()

    /** Has them written down as soon as the phone is charging. */
    fun startLater(wanted: List<Pair<Started, Spoken>>) = Unit
    fun cancelLater(podcast: Podcast, episode: Episode) = Unit

    /** Every text on the phone. */
    fun all(): List<WrittenText> = emptyList()

    /** Adds texts from a backup. */
    fun put(texts: List<WrittenText>) = Unit

    /** The show's own text. Once [load]ed it stays on the phone, so it can be searched and read without a connection. */
    @Throws(IOException::class)
    fun published(podcast: Podcast, episode: Episode, load: () -> Transcript): Transcript = load()

    /** What the fetched models take up. */
    fun modelBytes(): Long
    fun forgetModels()
}

/** Offers nothing, for previews and for tests that are not about transcripts. */
object NoOwnTranscripts : OwnTranscripts {
    override val work = MutableStateFlow(emptyList<TranscriptWork>())
    override val languages = emptySet<Spoken>()
    override fun offered(podcast: Podcast, episode: Episode) = false
    override fun read(podcast: Podcast, episode: Episode): OwnTranscript? = null
    override fun remove(podcast: Podcast, episode: Episode) = Unit
    override fun missing(spoken: Spoken) = 0L
    override fun start(podcast: Podcast, episode: Episode, spoken: Spoken) = Unit
    override fun stop() = Unit
    override fun modelBytes() = 0L
    override fun forgetModels() = Unit
}

fun transcriptKey(podcast: Podcast, episode: Episode) = "${podcast.id}|${episode.id}"

/** The written texts, one small file per episode. They stay when the episode itself is taken off the phone. */
class TranscriptShelf(private val folder: File) {
    fun read(podcast: Podcast, episode: Episode): OwnTranscript? =
        file(podcast, episode).takeIf(File::exists)?.let { runCatching { it.readText() }.getOrNull() }?.let(TranscriptStorage::decode)

    fun has(podcast: Podcast, episode: Episode): Boolean = file(podcast, episode).exists()

    fun remove(podcast: Podcast, episode: Episode) { file(podcast, episode).delete() }

    fun write(podcast: Podcast, episode: Episode, made: OwnTranscript) {
        folder.mkdirs()
        val target = file(podcast, episode)
        // Written beside and then swapped in, so that a sudden end never leaves half a file.
        val fresh = File(folder, target.name + ".new")
        fresh.writeText(TranscriptStorage.encode(WrittenText(Started(podcast, episode), made)))
        if (!fresh.renameTo(target)) throw IOException("The text could not be saved")
    }

    /** Texts written by earlier versions do not name their episode; [known] episodes are tried for those. */
    fun all(known: List<Started>): List<WrittenText> {
        val names by lazy { known.associateBy { file(it.podcast, it.episode).name } }
        return folder.listFiles { file -> file.name.endsWith(".json") }.orEmpty().sortedByDescending { it.lastModified() }.mapNotNull { file ->
            val text = runCatching { file.readText() }.getOrNull() ?: return@mapNotNull null
            TranscriptStorage.decodeWritten(text) ?: names[file.name]?.let { entry -> TranscriptStorage.decode(text)?.let { WrittenText(entry, it) } }
        }.filter { it.made.text.lines.isNotEmpty() }
    }

    private fun file(podcast: Podcast, episode: Episode): File {
        val name = MessageDigest.getInstance("SHA-256").digest(transcriptKey(podcast, episode).toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        return File(folder, "$name.json")
    }
}

/** An episode's sound, decoded piece by piece. */
interface EpisodeSound {
    /**
     * Hands over the sound at [SPEECH_RATE] from [fromMs] on until it ends or [going] says to stop.
     * [length] hears how long the episode is, when the file tells.
     */
    @Throws(IOException::class)
    fun read(address: String, fromMs: Long, going: () -> Boolean, length: (Long) -> Unit, hear: (FloatArray) -> Unit)
}

/** Everything one transcript needs, from fetching the model to the finished text. Knows nothing of Android, so it can be tested. */
class TranscriptJob(
    private val shelf: TranscriptShelf,
    private val models: ModelStore,
    private val sound: EpisodeSound,
    private val network: () -> TranscriptProblem?,
    private val space: () -> Long,
    private val load: (Spoken) -> LoadedSpeech,
    private val report: (TranscriptStep, Float?) -> Unit,
    private val going: () -> Boolean,
) {
    /** What went wrong, or null when the text is complete or the listener stopped it. What was written so far is kept either way. */
    fun run(podcast: Podcast, episode: Episode, address: String?, spoken: Spoken): TranscriptProblem? {
        if (address == null) return TranscriptProblem.SOUND
        val earlier = shelf.read(podcast, episode)?.takeIf { it.spoken == spoken } ?: OwnTranscript(spoken = spoken)
        if (earlier.complete) return null
        val model = modelFor(spoken)
        val missing = models.missing(model)
        if (missing > 0) {
            network()?.let { return it }
            if (space() < missing + SPARE) return TranscriptProblem.SPACE
            report(TranscriptStep.FETCHING, share(model.bytes - missing, model.bytes))
            try {
                if (!models.fetch(model, going) { report(TranscriptStep.FETCHING, share(it, model.bytes)) }) return null
            } catch (_: IOException) {
                return TranscriptProblem.NETWORK
            }
        }
        var length = episode.durationMs
        report(TranscriptStep.WRITING, share(earlier.doneMs, length))
        try {
            load(spoken).use { speech ->
                val writer = TranscriptWriter(speech, earlier) { made ->
                    shelf.write(podcast, episode, made)
                    report(TranscriptStep.WRITING, if (made.complete) 1f else share(made.doneMs, length))
                }
                sound.read(address, earlier.doneMs, going, { length = it }) { writer.feed(it) }
                if (going()) writer.finish()
            }
        } catch (_: IOException) {
            return TranscriptProblem.SOUND
        } catch (_: OutOfMemoryError) {
            return TranscriptProblem.MEMORY
        } catch (_: RuntimeException) {
            return TranscriptProblem.SOUND
        } catch (_: ai.onnxruntime.OrtException) {
            return TranscriptProblem.MEMORY
        }
        return null
    }

    private fun share(done: Long, whole: Long?): Float? = whole?.takeIf { it > 0 }?.let { (done.toFloat() / it).coerceIn(0f, 1f) }

    private companion object {
        const val SPARE = 200_000_000L
    }
}

/** What the background service is doing, for the screen. */
internal object TranscriptDesk {
    val work = MutableStateFlow(emptyList<TranscriptWork>())

    fun say(now: TranscriptWork) = work.update { all -> all.filterNot { it.key == now.key } + now }
    fun clear(key: String) = work.update { all -> all.filterNot { it.key == key } }
}

internal fun speechFolder(context: Context) = ModelStore(File(context.noBackupFilesDir, "speech"))
internal fun transcriptShelf(context: Context) = TranscriptShelf(File(context.noBackupFilesDir, "transcripts"))

/** Why nothing may be fetched right now; null when it may. */
internal fun fetchHindrance(context: Context, rules: Profiles): TranscriptProblem? {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    return when {
        connectivity?.activeNetwork == null -> TranscriptProblem.NETWORK
        rules.wifiOnly && connectivity.isActiveNetworkMetered -> TranscriptProblem.WIFI_ONLY
        else -> null
    }
}

/** Episodes on their way to the phone whose text is wanted as soon as they are here. Lives as long as the app does, not as long as a page. */
internal object EpisodeThenText {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val waiting = mutableMapOf<String, Job>()

    /** [begin] says whether the writing could start; if not, because the app is out of sight, it is tried again. */
    fun wait(entry: Started, files: EpisodeFiles, begin: () -> Boolean) {
        val key = transcriptKey(entry.podcast, entry.episode)
        if (waiting[key]?.isActive == true) return
        TranscriptDesk.say(TranscriptWork(key, TranscriptStep.EPISODE))
        waiting[key] = scope.launch {
            val accepted = withContext(podcastLoading) { files.save(entry.podcast, entry.episode) }
            while (accepted) {
                val state = withContext(podcastLoading) { files.state(entry.podcast, entry.episode) }
                if (state == Saved.YES) {
                    // The service takes an episode that is already being worked on for done.
                    TranscriptDesk.clear(key)
                    if (begin()) return@launch
                } else if (state != Saved.LOADING) break
                TranscriptDesk.say(TranscriptWork(key, TranscriptStep.EPISODE))
                delay(LOOK_MS)
            }
            TranscriptDesk.say(TranscriptWork(key, TranscriptStep.FAILED, problem = TranscriptProblem.EPISODE))
        }
    }

    fun forget(key: String) {
        val job = waiting.remove(key)?.takeIf { it.isActive } ?: return
        job.cancel()
        TranscriptDesk.clear(key)
    }

    private const val LOOK_MS = 2_000L
}

class LocalOwnTranscripts(context: Context, private val files: EpisodeFiles) : OwnTranscripts {
    private val app = context.applicationContext
    private val shelf = transcriptShelf(app)
    private val models = speechFolder(app)

    override val work: StateFlow<List<TranscriptWork>> = TranscriptDesk.work

    override val languages: Set<Spoken> by lazy { phoneLanguages(app) }

    override fun offered(podcast: Podcast, episode: Episode): Boolean =
        shelf.has(podcast, episode) || languages.isNotEmpty()

    override fun has(podcast: Podcast, episode: Episode) = shelf.has(podcast, episode)

    override fun ready(podcast: Podcast, episode: Episode) = files.state(podcast, episode) == Saved.YES

    override fun read(podcast: Podcast, episode: Episode) = shelf.read(podcast, episode)

    override fun remove(podcast: Podcast, episode: Episode) = shelf.remove(podcast, episode)

    override fun missing(spoken: Spoken) = models.missing(modelFor(spoken))

    override fun start(podcast: Podcast, episode: Episode, spoken: Spoken) { begin(podcast, episode, spoken) }

    /** Android refuses while the app is out of sight; then this is false. */
    private fun begin(podcast: Podcast, episode: Episode, spoken: Spoken): Boolean {
        val ask = Intent(app, TranscriptService::class.java).putExtra(TranscriptService.EPISODE, PodcastStorage.encodeEpisodes(listOf(Started(podcast, episode))))
            .putExtra(TranscriptService.SPOKEN, spoken.name)
        return runCatching { ContextCompat.startForegroundService(app, ask) }.isSuccess
    }

    override fun fetchAndStart(podcast: Podcast, episode: Episode, spoken: Spoken) =
        EpisodeThenText.wait(Started(podcast, episode), files) { begin(podcast, episode, spoken) }

    private val plan = TranscriptPlan(app).also { it.show() }

    override fun startLater(wanted: List<Pair<Started, Spoken>>) { plan.add(wanted) }

    override fun cancelLater(podcast: Podcast, episode: Episode) {
        EpisodeThenText.forget(transcriptKey(podcast, episode))
        plan.remove(Started(podcast, episode).key)
    }

    override fun all() = shelf.all(files.kept() + LocalPodcasts(app).library.started)

    override fun put(texts: List<WrittenText>) = texts.forEach { runCatching { shelf.write(it.entry.podcast, it.entry.episode, it.made) } }

    override fun published(podcast: Podcast, episode: Episode, load: () -> Transcript): Transcript {
        shelf.read(podcast, episode)?.takeIf { it.published && it.text.lines.isNotEmpty() }?.let { return it.text }
        val text = load()
        // Reading matters more than keeping: a full phone must not hide the text.
        if (text.lines.isNotEmpty()) runCatching { shelf.write(podcast, episode, OwnTranscript(text, episode.durationMs ?: 0, true, guessSpoken(podcast, episode), published = true)) }
        return text
    }

    override fun stop() { app.stopService(Intent(app, TranscriptService::class.java)) }

    override fun modelBytes() = models.bytes()

    override fun forgetModels() {
        stop()
        models.clear()
    }
}

/** The German model needs about one gigabyte while it works, the other one little more than half of that. */
internal fun spokenFor(able: Boolean, memoryBytes: Long): Set<Spoken> = when {
    !able || memoryBytes < 2_600_000_000 -> emptySet()
    memoryBytes < 5_000_000_000 -> GIGA_MODEL.languages
    else -> Spoken.entries.toSet()
}
