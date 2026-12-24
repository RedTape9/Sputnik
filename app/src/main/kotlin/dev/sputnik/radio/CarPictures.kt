package dev.sputnik.radio

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Pictures for the car display, which does not load them from the web itself. Only pictures that Sputnik put into one
 * of its lists are handed out: an address nobody asked for here cannot be fetched through this door.
 */
class CarPictures : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = uri.lastPathSegment.orEmpty()
        val address = offered[name] ?: throw FileNotFoundException("Unknown picture")
        val folder = File((context ?: throw FileNotFoundException("Not ready")).cacheDir, "car").apply { mkdirs() }
        val file = File(folder, name)
        if (!file.exists()) fetch(address, file)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun fetch(address: String, target: File) {
        val part = File.createTempFile("part", null, target.parentFile)
        try {
            val connection = URL(address).openConnection() as HttpURLConnection
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.inputStream.use { source ->
                part.outputStream().use { out ->
                    val piece = ByteArray(16 * 1024)
                    var sum = 0
                    while (true) {
                        val read = source.read(piece)
                        if (read < 0) break
                        sum += read
                        if (sum > LARGEST) throw FileNotFoundException("The picture is too large")
                        out.write(piece, 0, read)
                    }
                }
            }
            if (!part.renameTo(target)) throw FileNotFoundException("The picture could not be kept")
        } catch (e: Exception) {
            throw e as? FileNotFoundException ?: FileNotFoundException(e.message)
        } finally {
            part.delete()
        }
    }

    override fun getType(uri: Uri) = "image/*"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?) = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private const val LARGEST = 3 * 1024 * 1024
        private val offered = ConcurrentHashMap<String, String>()

        /** Null for stations without a picture or with one that only comes unencrypted. */
        fun of(context: Context, address: String): Uri? {
            if (!address.startsWith("https://", ignoreCase = true)) return null
            val name = MessageDigest.getInstance("SHA-256").digest(address.toByteArray()).take(16).joinToString("") { "%02x".format(it) }
            offered[name] = address
            return Uri.Builder().scheme("content").authority(context.packageName + ".pictures").appendPath(name).build()
        }
    }
}
