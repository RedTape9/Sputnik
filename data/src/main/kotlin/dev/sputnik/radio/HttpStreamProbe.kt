package dev.sputnik.radio

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset

private val playlistPath = Regex(""".*\.(m3u8?|pls)""", RegexOption.IGNORE_CASE)

/** Describes a URL by its response headers; a body is read only for text and playlists, never for audio. */
class HttpStreamProbe(
    private val connectTimeout: Int = 4000,
    private val readTimeout: Int = 6000,
    private val maxBody: Int = 64 * 1024,
) : StreamProbe {
    override fun probe(url: String): Probe {
        val address = URL(url)
        val connection = address.openConnection() as? HttpURLConnection ?: throw IOException("Not an HTTP address")
        return try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = connectTimeout
            connection.readTimeout = readTimeout
            connection.setRequestProperty("User-Agent", "SputnikAndroid/0.1 (https://github.com/RedTape9/Sputnik)")
            connection.setRequestProperty("Icy-MetaData", "1")
            val status = connection.responseCode
            if (status < 100) throw IOException("Invalid HTTP response")
            val type = connection.contentType
            val icy = connection.headerFields.keys.any { it != null && it.startsWith("icy-", ignoreCase = true) }
            val textual = status in 200..299 && isTextual(type, icy, address.path.orEmpty())
            Probe(
                status = status,
                contentType = type,
                location = connection.getHeaderField("Location"),
                icy = icy,
                body = if (textual) connection.inputStream.use { it.head(maxBody) }.toString(charsetOf(type)) else null,
                kbps = connection.getHeaderField("icy-br")?.substringBefore(',')?.trim()?.toIntOrNull(),
                name = connection.getHeaderField("icy-name"),
            )
        } finally {
            connection.disconnect()
        }
    }
}

/** Servers often send playlists untyped, so then the path decides; ICY responses are always audio. */
private fun isTextual(contentType: String?, icy: Boolean, path: String): Boolean {
    val type = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    return when {
        type.startsWith("text/") || "mpegurl" in type || "scpls" in type || type == "application/pls+xml" -> true
        type.isEmpty() || type == "application/octet-stream" -> !icy && playlistPath.matches(path)
        else -> false
    }
}

private fun charsetOf(contentType: String?): Charset {
    val name = contentType?.substringAfter("charset=", "")?.substringBefore(';')?.trim()?.trim('"')
    return name?.takeIf { it.isNotEmpty() }?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
}

private fun InputStream.head(limit: Int): ByteArrayOutputStream {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (out.size() < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (count < 0) break
        out.write(buffer, 0, count)
    }
    return out
}
