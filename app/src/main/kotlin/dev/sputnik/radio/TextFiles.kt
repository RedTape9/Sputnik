package dev.sputnik.radio

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reading and writing text files that the listener picks. The app itself has no access to storage. */
interface FileAccess {
    fun open(onText: (String) -> Unit)
    fun save(name: String, text: String)
}

/** The app's one way to files. It belongs to the whole app, so an answer arrives whatever has been closed meanwhile. */
internal val LocalFiles = staticCompositionLocalOf<FileAccess?> { null }

internal class NewFile(val name: String, val type: String)

/** Android's own page for a new file. It creates the file, empty, before the app gets to write. */
internal class CreateFile : ActivityResultContract<NewFile, Uri?>() {
    override fun createIntent(context: Context, input: NewFile): Intent =
        ActivityResultContracts.CreateDocument(input.type).createIntent(context, input.name)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = ActivityResultContracts.CreateDocument("*/*").parseResult(resultCode, intent)
}

private const val LARGEST_FILE = 40 * 1024 * 1024

/** Reads at most [limit] bytes, so a huge or endless file cannot exhaust memory. */
private fun InputStream.readText(limit: Int): String {
    val buffer = ByteArray(limit)
    var filled = 0
    while (filled < limit) {
        val count = read(buffer, filled, limit - filled)
        if (count < 0) break
        filled += count
    }
    return String(buffer, 0, filled)
}

/**
 * The text on its way into a file. It waits in [file] too, because Android may end the app while its own page
 * asks for the place; the answer then reaches a new start of the app.
 */
internal class OutgoingText(private val file: File) {
    private var text: String? = null

    @Synchronized fun hold(text: String) { this.text = text }
    /** Only needed when the app is ended, so it may fail. */
    @Synchronized fun keep() { text?.let { runCatching { file.writeText(it) } } }
    @Synchronized fun take(): String? {
        val waiting = text ?: runCatching { file.readText() }.getOrNull()
        text = null
        file.delete()
        return waiting
    }
}

/** Not every storage app knows how to empty a file before writing ("wt"); a new file is empty anyway. */
internal fun writeText(text: String, open: (mode: String) -> OutputStream?) {
    var refusal: Exception? = null
    for (mode in listOf("wt", "w")) {
        try {
            val target = open(mode) ?: throw IOException("The file cannot be written")
            target.use { it.write(text.toByteArray()) }
            return
        } catch (e: Exception) {
            refusal = refusal ?: e
        }
    }
    throw IOException(refusal)
}

/** An empty file would look like a saved one. */
private fun ContentResolver.dropEmpty(place: Uri) {
    runCatching {
        val size = query(place, arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
        if (size == 0L) DocumentsContract.deleteDocument(this, place)
    }
}

/** Lives as long as the process: neither a closed page nor a turned phone may stop a file halfway. */
private val writing = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** Uses the system file pickers, so no storage permission is needed and only the chosen file is touched. */
@Composable
internal fun rememberFileAccess(told: Notices = LocalNotices.current): FileAccess {
    val context = LocalContext.current.applicationContext
    val outgoing = remember { OutgoingText(File(context.cacheDir, "outgoing.txt")) }
    val saved = stringResource(R.string.transcript_saved)
    val unsaved = stringResource(R.string.transcript_unsaved)
    var reader by remember { mutableStateOf<((String) -> Unit)?>(null) }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val text = uri?.let { runCatching { context.contentResolver.openInputStream(it)?.use { input -> input.readText(LARGEST_FILE) } }.getOrNull() }
        if (text != null) reader?.invoke(text)
        reader = null
    }
    val saver = rememberLauncherForActivityResult(CreateFile()) { place: Uri? ->
        writing.launch {
            val done = withContext(podcastLoading) {
                val text = outgoing.take()
                if (place == null) return@withContext null
                val files = context.contentResolver
                (text != null && runCatching { writeText(text) { mode -> files.openOutputStream(place, mode) } }.isSuccess).also { if (!it) files.dropEmpty(place) }
            }
            if (done != null) told.show(Notice(if (done) saved else unsaved))
        }
    }
    return remember(opener, saver) {
        object : FileAccess {
            override fun open(onText: (String) -> Unit) {
                reader = onText
                opener.launch(arrayOf("*/*"))
            }

            override fun save(name: String, text: String) {
                outgoing.hold(text)
                writing.launch { withContext(podcastLoading) { outgoing.keep() } }
                val type = if (name.endsWith(".txt")) "text/plain" else "*/*"
                // A phone without the system's page for files says so instead of closing the app.
                if (runCatching { saver.launch(NewFile(name, type)) }.isFailure) told.show(Notice(unsaved))
            }
        }
    }
}
