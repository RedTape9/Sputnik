package dev.sputnik.radio

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import java.io.File
import java.security.MessageDigest

private const val FOLDER = "podcasts"

/** An [EpisodeFiles] that keeps nothing, for previews and for tests that are not about saved episodes. */
object NoEpisodeFiles : EpisodeFiles {
    override fun state(podcast: Podcast, episode: Episode) = Saved.NO
    override fun save(podcast: Podcast, episode: Episode) = false
    override fun remove(podcast: Podcast, episode: Episode) = Unit
    override fun local(podcast: Podcast, episode: Episode): String? = null
    override fun kept() = emptyList<Started>()
    override fun bytes(podcast: Podcast, episode: Episode) = 0L
}

/** Where saved episodes go: the app's own folder, or one the listener picked with Android's folder chooser. */
interface DownloadPlace {
    /** The picked folder's address, or null for the app's own folder. */
    var folder: String?

    /** The picked folder's name as a file manager shows it; null for the app's own folder. */
    val folderName: String?
}

/** A place that keeps downloads in the app's own folder, for previews and tests. */
class AppFolderOnly : DownloadPlace {
    override var folder: String? = null
    override val folderName: String? get() = folder
}

/** Folders the listener granted through Android's folder chooser. Every call may fail quietly: the grant can be gone. */
interface SharedFolders {
    /** Copies [file] into [folder] under [name]; the copy's address, or null when the folder cannot be written. */
    fun put(folder: String, file: File, name: String, type: String): String?

    /** The size of a file put there earlier; null once it is gone. */
    fun size(address: String): Long?
    fun delete(address: String)
    fun name(folder: String): String?
}

/** [SharedFolders] over Android's document providers: only the granted folder is touched, and no storage permission is used. */
class DocumentFolders(context: Context) : SharedFolders {
    private val resolver = context.applicationContext.contentResolver

    override fun put(folder: String, file: File, name: String, type: String): String? = runCatching {
        val tree = Uri.parse(folder)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val created = DocumentsContract.createDocument(resolver, parent, type, name) ?: return null
        try {
            val out = resolver.openOutputStream(created) ?: error("The folder gave no place to write to")
            out.use { target -> file.inputStream().use { it.copyTo(target) } }
        } catch (e: Exception) {
            // Half a file would look like a saved episode in the listener's folder.
            runCatching { DocumentsContract.deleteDocument(resolver, created) }
            throw e
        }
        created.toString()
    }.getOrNull()

    override fun size(address: String): Long? = runCatching {
        resolver.query(Uri.parse(address), arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use { rows ->
            if (rows.moveToFirst()) rows.getLong(0) else null
        }
    }.getOrNull()

    override fun delete(address: String) {
        runCatching { DocumentsContract.deleteDocument(resolver, Uri.parse(address)) }
    }

    override fun name(folder: String): String? = runCatching {
        val tree = Uri.parse(folder)
        val self = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        resolver.query(self, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { rows ->
            if (rows.moveToFirst()) rows.getString(0) else null
        }
    }.getOrNull()
}

/** Episodes being carried into the listener's folder right now, across every instance in this process. Also guards the list of saved episodes. */
private val carrying = mutableSetOf<String>()

/**
 * Episodes are fetched by Android's own download service into the app's private folder: it keeps going when
 * the app is closed, shows its progress in the notification shade, and needs no permission. When the listener
 * picked a folder of their own, a finished episode is carried there; if that fails it stays in the app's folder
 * and still plays. [plain] says whether unencrypted addresses are allowed; [rules] carries the listener's Wi-Fi
 * and roaming limits. [aside] runs the carrying off the main thread.
 */
class LocalEpisodeFiles(
    context: Context,
    private val plain: () -> Boolean = { false },
    private val rules: () -> Profiles = { Profiles() },
    private val folders: SharedFolders = DocumentFolders(context),
    private val aside: (() -> Unit) -> Unit = { work -> Thread(work).start() },
) : EpisodeFiles, DownloadPlace {
    private val app = context.applicationContext
    private val notes = app.getSharedPreferences("episode-files", Context.MODE_PRIVATE)
    private val service get() = app.getSystemService(DownloadManager::class.java)

    // Kept with the downloads themselves, so the screen, the player and the background all agree on it.
    override var folder: String?
        get() = notes.getString("folder", null)
        set(value) = notes.edit { if (value == null) remove("folder") else putString("folder", value) }

    override val folderName: String? get() = folder?.let { folders.name(it) ?: Uri.parse(it).lastPathSegment?.substringAfterLast(':') ?: it }

    override fun state(podcast: Podcast, episode: Episode): Saved = state(podcast, episode, wait = false)

    private fun state(podcast: Podcast, episode: Episode, wait: Boolean): Saved {
        val key = key(podcast, episode)
        if (notes.getBoolean("done:$key", false)) {
            val moved = notes.getString("doc:$key", null)
            if (if (moved != null) folders.size(moved) != null else file(key, episode)?.exists() == true) return Saved.YES
            forget(key)
            return Saved.NO
        }
        val id = notes.getLong("id:$key", -1)
        if (id < 0) return Saved.NO
        val status = service?.query(DownloadManager.Query().setFilterById(id))?.use { rows ->
            if (rows.moveToFirst()) rows.getInt(rows.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else null
        }
        return when (status) {
            DownloadManager.STATUS_SUCCESSFUL -> {
                val target = folder
                if (target == null) {
                    notes.edit { putBoolean("done:$key", true) }
                    Saved.YES
                } else {
                    val busy = synchronized(carrying) { !carrying.add(key) }
                    if (!busy) {
                        if (wait) carry(podcast, episode, key, target) else aside { carry(podcast, episode, key, target) }
                    }
                    if (notes.getBoolean("done:$key", false)) Saved.YES else Saved.LOADING
                }
            }
            DownloadManager.STATUS_FAILED -> Saved.FAILED
            // Cancelled from the notification shade: the system no longer knows the download.
            null -> Saved.NO.also { forget(key) }
            else -> Saved.LOADING
        }
    }

    /** Moves a finished download into the listener's folder under a readable name. */
    private fun carry(podcast: Podcast, episode: Episode, key: String, target: String) {
        try {
            val fetched = file(key, episode)?.takeIf(File::exists)
            val moved = fetched?.let { folders.put(target, it, episodeFileName(podcast, episode, it.extension), kind(episode, it.extension)) }
            if (moved != null) fetched.delete()
            notes.edit {
                if (moved != null) putString("doc:$key", moved)
                putBoolean("done:$key", true)
            }
        } finally {
            synchronized(carrying) { carrying.remove(key) }
        }
    }

    private fun kind(episode: Episode, ending: String): String =
        episode.type.takeIf { it.startsWith("audio/") } ?: mapOf("m4a" to "audio/mp4", "aac" to "audio/aac", "ogg" to "audio/ogg", "opus" to "audio/ogg", "wav" to "audio/wav", "flac" to "audio/flac")[ending] ?: "audio/mpeg"

    /** Looks at every download and finishes what is finished, on the calling thread; for when the app is not on screen. */
    fun settle() = kept().forEach { state(it.podcast, it.episode, wait = true) }

    override fun save(podcast: Podcast, episode: Episode): Boolean {
        val current = state(podcast, episode)
        if (current == Saved.YES || current == Saved.LOADING) return true
        if (isPlainAddress(episode.audio) && !plain()) return false
        val key = key(podcast, episode)
        val target = file(key, episode) ?: return false
        val downloads = service ?: return false
        if (current == Saved.FAILED) remove(podcast, episode)
        val limits = rules()
        val request = DownloadManager.Request(Uri.parse(episode.audio))
            .setTitle(episode.title)
            .setDescription(podcast.title)
            .setDestinationInExternalFilesDir(app, FOLDER, target.name)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setAllowedOverMetered(!limits.wifiOnly)
            .setAllowedOverRoaming(!limits.blockRoaming)
        val id = runCatching { downloads.enqueue(request) }.getOrNull() ?: return false
        // Many episodes at once are saved off the main thread, while a tap or a finished download may change the list too.
        synchronized(carrying) {
            val list = listOf(Started(podcast, episode)) + kept().filterNot { key(it.podcast, it.episode) == key }
            notes.edit {
                putLong("id:$key", id)
                putString("list", PodcastStorage.encodeEpisodes(list))
            }
        }
        return true
    }

    override fun remove(podcast: Podcast, episode: Episode) {
        val key = key(podcast, episode)
        notes.getLong("id:$key", -1).takeIf { it >= 0 }?.let { id -> runCatching { service?.remove(id) } }
        file(key, episode)?.delete()
        notes.getString("doc:$key", null)?.let(folders::delete)
        forget(key)
    }

    override fun local(podcast: Podcast, episode: Episode): String? {
        if (state(podcast, episode) != Saved.YES) return null
        val key = key(podcast, episode)
        return notes.getString("doc:$key", null) ?: file(key, episode)?.let { Uri.fromFile(it).toString() }
    }

    override fun kept(): List<Started> = PodcastStorage.decodeEpisodes(notes.getString("list", null) ?: "null")

    override fun bytes(podcast: Podcast, episode: Episode): Long {
        if (state(podcast, episode) != Saved.YES) return 0
        val key = key(podcast, episode)
        return notes.getString("doc:$key", null)?.let { folders.size(it) ?: 0 } ?: file(key, episode)?.length() ?: 0
    }

    private fun forget(key: String) = synchronized(carrying) {
        val list = kept().filterNot { key(it.podcast, it.episode) == key }
        notes.edit {
            remove("id:$key")
            remove("done:$key")
            remove("doc:$key")
            putString("list", PodcastStorage.encodeEpisodes(list))
        }
    }

    private fun key(podcast: Podcast, episode: Episode) = "${podcast.id}|${episode.id}"

    /** Null when the phone offers no place for the app's files right now. */
    private fun file(key: String, episode: Episode): File? {
        val own = app.getExternalFilesDir(FOLDER) ?: return null
        val name = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        val kind = episode.audio.substringBefore('?').substringAfterLast('.', "").lowercase().takeIf { it in setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac") } ?: "mp3"
        return File(own, "$name.$kind")
    }
}

/** Android says a download finished: an episode bound for the listener's own folder is carried there even while the app is closed. */
class DownloadsFinished : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val files = LocalEpisodeFiles(context)
        if (files.folder == null) return
        val pending = goAsync()
        Thread {
            try {
                files.settle()
            } finally {
                pending.finish()
            }
        }.start()
    }
}
