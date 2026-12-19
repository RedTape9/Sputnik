package dev.sputnik.radio

import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import java.io.IOException
import javax.net.ssl.SSLException

private fun Throwable.causes() = generateSequence(this) { it.cause }

/** Translates a Media3 error into the platform-neutral facts that the failure rules need. */
@androidx.annotation.OptIn(UnstableApi::class)
fun PlaybackException.toSignal(online: Boolean): Signal {
    val status = causes().filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
    val fault = when {
        causes().any { it is PlainStreamRefused || it.isRefusedRedirect() } -> Fault.PLAIN_REFUSED
        causes().any { it is SSLException } -> Fault.TLS
        status != null -> Fault.HTTP_STATUS
        errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> Fault.TIMEOUT
        errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> Fault.NETWORK
        errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE -> Fault.FORMAT
        errorCode in PARSING_ERRORS || errorCode in DECODING_ERRORS -> Fault.FORMAT
        else -> Fault.OTHER
    }
    return Signal(fault, status, online)
}

/** Raised before any byte travels when an http stream is asked for while the listener has plain streams switched off. */
class PlainStreamRefused : IOException("Unencrypted streams are switched off")

/** Media3 reports a refused https-to-http redirect only in words. */
private fun Throwable.isRefusedRedirect() =
    this is HttpDataSource.HttpDataSourceException && message.orEmpty().contains("cross-protocol", ignoreCase = true)

/**
 * The player's door to the web. [plain] is asked for every connection: while it says no, an http address is
 * refused and a secure address may not hand over to an unencrypted one.
 */
@androidx.annotation.OptIn(UnstableApi::class)
fun guardedHttp(listener: TransferListener, plain: () -> Boolean): DataSource.Factory = DataSource.Factory {
    val http = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(plain())
        .setTransferListener(listener)
        .createDataSource()
    ResolvingDataSource(http) { spec ->
        if (isPlainAddress(spec.uri.toString()) && !plain()) throw PlainStreamRefused()
        spec
    }
}

private val PARSING_ERRORS = 3000..3999
private val DECODING_ERRORS = 4000..4999

/** Title announced by the broadcaster: ICY for direct streams, ID3 text frames for HLS. */
@androidx.annotation.OptIn(UnstableApi::class)
fun Metadata.streamTitle(): String? {
    val entries = (0 until length()).map(::get)
    entries.filterIsInstance<IcyInfo>().firstOrNull()?.let { return it.title }
    val frames = entries.filterIsInstance<TextInformationFrame>().associate { it.id to it.values.firstOrNull() }
    val title = frames["TIT2"] ?: return null
    return listOfNotNull(frames["TPE1"], title).joinToString(" - ")
}
