package dev.sputnik.radio

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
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
    override fun bytes() = 0L
}

/**
 * Episodes are fetched by Android's own download service into the app's private folder: it keeps going when
 * the app is closed, shows its progress in the notification shade, and needs no permission. Nothing else on the
 * phone can read the folder, and it is removed with the app.
 * [plain] says whether unencrypted addresses are allowed; [rules] carries the listener's Wi-Fi and roaming limits.
 */
class LocalEpisodeFiles(
    context: Context,
    private val plain: () -> Boolean = { false },
    private val rules: () -> Profiles = { Profiles() },
) : EpisodeFiles {
    private val app = context.applicationContext
    private val notes = app.getSharedPreferences("episode-files", Context.MODE_PRIVATE)
    private val service get() = app.getSystemService(DownloadManager::class.java)

    override fun state(podcast: Podcast, episode: Episode): Saved {
        val key = key(podcast, episode)
        if (notes.getBoolean("done:$key", false)) {
            if (file(key, episode)?.exists() == true) return Saved.YES
            forget(key)
            return Saved.NO
        }
        val id = notes.getLong("id:$key", -1)
        if (id < 0) return Saved.NO
        val status = service?.query(DownloadManager.Query().setFilterById(id))?.use { rows ->
            if (rows.moveToFirst()) rows.getInt(rows.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else null
        }
        return when (status) {
            DownloadManager.STATUS_SUCCESSFUL -> Saved.YES.also { notes.edit { putBoolean("done:$key", true) } }
            DownloadManager.STATUS_FAILED -> Saved.FAILED
            // Cancelled from the notification shade: the system no longer knows the download.
            null -> Saved.NO.also { forget(key) }
            else -> Saved.LOADING
        }
    }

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
        val list = listOf(Started(podcast, episode)) + kept().filterNot { key(it.podcast, it.episode) == key }
        notes.edit {
            putLong("id:$key", id)
            putString("list", PodcastStorage.encodeEpisodes(list))
        }
        return true
    }

    override fun remove(podcast: Podcast, episode: Episode) {
        val key = key(podcast, episode)
        notes.getLong("id:$key", -1).takeIf { it >= 0 }?.let { id -> runCatching { service?.remove(id) } }
        file(key, episode)?.delete()
        forget(key)
    }

    override fun local(podcast: Podcast, episode: Episode): String? =
        if (state(podcast, episode) == Saved.YES) file(key(podcast, episode), episode)?.let { Uri.fromFile(it).toString() } else null

    override fun kept(): List<Started> = PodcastStorage.decodeEpisodes(notes.getString("list", null) ?: "null")

    override fun bytes(): Long = kept().sumOf { entry ->
        if (state(entry.podcast, entry.episode) == Saved.YES) file(key(entry.podcast, entry.episode), entry.episode)?.length() ?: 0 else 0
    }

    private fun forget(key: String) {
        val list = kept().filterNot { key(it.podcast, it.episode) == key }
        notes.edit {
            remove("id:$key")
            remove("done:$key")
            putString("list", PodcastStorage.encodeEpisodes(list))
        }
    }

    private fun key(podcast: Podcast, episode: Episode) = "${podcast.id}|${episode.id}"

    /** Null when the phone offers no place for the app's files right now. */
    private fun file(key: String, episode: Episode): File? {
        val folder = app.getExternalFilesDir(FOLDER) ?: return null
        val name = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        val kind = episode.audio.substringBefore('?').substringAfterLast('.', "").lowercase().takeIf { it in setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac") } ?: "mp3"
        return File(folder, "$name.$kind")
    }
}
