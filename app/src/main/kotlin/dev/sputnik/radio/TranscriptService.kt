package dev.sputnik.radio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.update

private const val CHANNEL = "transcripts"
private const val NOTIFICATION = 7501
private const val LONGEST_MS = 6 * 60 * 60_000L

/**
 * Writes episodes down one after the other while the listener does something else. Android shows a notification as
 * long as it works; its button stops the work, and what is written by then is kept.
 */
class TranscriptService : Service() {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var lock: PowerManager.WakeLock? = null
    private var open = 0
    @Volatile private var stopped = false
    private var shownAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The system expects the notification at once, even if there turns out to be nothing to do.
        ServiceCompat.startForeground(
            this, NOTIFICATION, notification(getString(R.string.own_transcript_waiting), null),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        val entry = intent?.getStringExtra(EPISODE)?.let(PodcastStorage::decodeEpisodes)?.firstOrNull()
        val spoken = Spoken.entries.firstOrNull { it.name == intent?.getStringExtra(SPOKEN) }
        if (intent?.action == STOP || entry == null || spoken == null) {
            if (intent?.action == STOP || open == 0) stopSelf()
            return START_NOT_STICKY
        }
        val key = transcriptKey(entry.podcast, entry.episode)
        if (TranscriptDesk.work.value.any { it.key == key && it.busy }) return START_NOT_STICKY
        say(TranscriptWork(key, TranscriptStep.WAITING))
        open++
        if (lock == null) lock = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Sputnik:transcript")?.apply { acquire(LONGEST_MS) }
        worker.execute { write(entry, spoken, key) }
        return START_NOT_STICKY
    }

    private fun write(entry: Started, spoken: Spoken, key: String) {
        // Asked for just now, so it goes before captions that may still be running.
        LocalLiveCaptions.of(this).stop()
        val problem = if (stopped) null else attempt(entry, spoken, key)
        TranscriptDesk.work.update { all ->
            all.filterNot { it.key == key && (!stopped || problem != null) } + listOfNotNull(problem?.let { TranscriptWork(key, TranscriptStep.FAILED, problem = it) })
        }
        val finished = problem == null && !stopped
        main.post {
            if (finished) tell(entry)
            if (--open == 0) stopSelf()
        }
    }

    private fun attempt(entry: Started, spoken: Spoken, key: String): TranscriptProblem? = writeTranscript(this, entry, spoken, { !stopped }) { step, share ->
        if (!stopped) {
            say(TranscriptWork(key, step, share))
            show(entry, step, share)
        }
    }

    private fun say(work: TranscriptWork) = TranscriptDesk.say(work)

    /** The notification follows about once a second; Android would drop more frequent changes anyway. */
    private fun show(entry: Started, step: TranscriptStep, share: Float?) {
        val now = SystemClock.elapsedRealtime()
        if (now - shownAt < 1_000 || stopped) return
        shownAt = now
        val text = getString(if (step == TranscriptStep.FETCHING) R.string.own_transcript_fetching else R.string.own_transcript_writing)
        runCatching { getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION, notification("$text: ${entry.episode.title}", share)) }
    }

    private fun tell(entry: Started) {
        val done = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.transcript)
            .setContentTitle(getString(R.string.own_transcript_done)).setContentText(entry.episode.title)
            .setAutoCancel(true).setContentIntent(app()).build()
        runCatching { getSystemService(NotificationManager::class.java)?.notify(transcriptKey(entry.podcast, entry.episode).hashCode(), done) }
    }

    private fun app() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notification(text: String, share: Float?): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager?.getNotificationChannel(CHANNEL) == null) {
            manager?.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.own_transcript_channel), NotificationManager.IMPORTANCE_LOW))
        }
        val stop = PendingIntent.getService(this, 1, Intent(this, TranscriptService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.transcript)
            .setContentTitle(getString(R.string.transcript)).setContentText(text)
            .setProgress(100, ((share ?: 0f) * 100).toInt(), share == null)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(app())
            .addAction(0, getString(R.string.own_transcript_stop), stop).build()
    }

    /** Android ends this kind of work after six hours a day. The next start goes on where this one ended. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        stopped = true
        worker.shutdown()
        lock?.takeIf { it.isHeld }?.release()
        TranscriptDesk.work.update { all -> all.filterNot { it.busy } }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val EPISODE = "episode"
        const val SPOKEN = "spoken"
        const val STOP = "dev.sputnik.radio.TRANSCRIPT_STOP"
    }
}

/** Writes one saved episode down with everything this phone has; used right away and in the night. One at a time: two models would need too much memory. */
internal fun writeTranscript(context: Context, entry: Started, spoken: Spoken, going: () -> Boolean, report: (TranscriptStep, Float?) -> Unit): TranscriptProblem? = SpeechTurn.withLock {
    if (!going()) return null
    runCatching {
        val rules = ListeningPreferences(context).profiles
        TranscriptJob(
            shelf = transcriptShelf(context), models = speechFolder(context), sound = DecodedSound(context),
            network = { fetchHindrance(context, rules) }, space = { context.noBackupFilesDir.usableSpace },
            load = { loadSpeech(it, speechFolder(context), speechThreads()) },
            report = report, going = going,
        ).run(entry.podcast, entry.episode, LocalEpisodeFiles(context).local(entry.podcast, entry.episode), spoken)
    }.getOrElse { TranscriptProblem.SOUND }
}

/** Decodes with the phone's own decoders, so every format the player can play from a file is understood. */
class DecodedSound(private val context: Context) : EpisodeSound {
    override fun read(address: String, fromMs: Long, going: () -> Boolean, length: (Long) -> Unit, hear: (FloatArray) -> Unit) {
        val source = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            val uri = Uri.parse(address)
            val path = uri.path
            if (uri.scheme == "file" && path != null) source.setDataSource(path) else source.setDataSource(context, uri, null)
            val track = (0 until source.trackCount).firstOrNull { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw IOException("The file holds no sound")
            source.selectTrack(track)
            val format = source.getTrackFormat(track)
            if (format.containsKey(MediaFormat.KEY_DURATION)) length(format.getLong(MediaFormat.KEY_DURATION) / 1000)
            if (fromMs > 0) source.seekTo(fromMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME).orEmpty()).apply { configure(format, null, null, 0); start() }
            decode(source, decoder, fromMs * 1000, going, hear)
        } finally {
            decoder?.let { runCatching { it.stop() }; it.release() }
            source.release()
        }
    }

    private fun decode(source: MediaExtractor, decoder: MediaCodec, fromUs: Long, going: () -> Boolean, hear: (FloatArray) -> Unit) {
        val info = MediaCodec.BufferInfo()
        var fed = false
        var shape = PcmShape.of(decoder.outputFormat)
        var resampler = Resampler(shape.rate)
        while (going()) {
            if (!fed) {
                val slot = decoder.dequeueInputBuffer(PATIENCE_US)
                if (slot >= 0) {
                    val size = decoder.getInputBuffer(slot)?.let { source.readSampleData(it, 0) } ?: -1
                    if (size < 0) {
                        decoder.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        fed = true
                    } else {
                        decoder.queueInputBuffer(slot, 0, size, source.sampleTime, 0)
                        source.advance()
                    }
                }
            }
            val ready = decoder.dequeueOutputBuffer(info, PATIENCE_US)
            if (ready == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val now = PcmShape.of(decoder.outputFormat)
                if (now.rate != shape.rate) resampler = Resampler(now.rate)
                shape = now
            } else if (ready >= 0) {
                val piece = decoder.getOutputBuffer(ready)?.takeIf { info.size > 0 }?.let { buffer ->
                    buffer.position(info.offset).limit(info.offset + info.size)
                    shape.mono(buffer, skipped((fromUs - info.presentationTimeUs), shape.rate))
                }
                decoder.releaseOutputBuffer(ready, false)
                if (piece != null && piece.isNotEmpty()) hear(resampler.feed(piece))
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }
    }

    private companion object {
        const val PATIENCE_US = 10_000L
        /** A jump lands a little before the wanted place; what was written down already is not heard twice. */
        fun skipped(tooEarlyUs: Long, rate: Int): Int = if (tooEarlyUs <= 0) 0 else (tooEarlyUs * rate / 1_000_000).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}

/** How decoded sound lies in memory. */
internal data class PcmShape(val rate: Int, val channels: Int, val float: Boolean) {
    /** The average of all channels, without the first [skip] moments. */
    fun mono(buffer: ByteBuffer, skip: Int = 0): FloatArray {
        val bytes = buffer.slice().order(ByteOrder.nativeOrder())
        val whole = bytes.remaining() / ((if (float) 4 else 2) * channels)
        val count = (whole - skip).coerceAtLeast(0)
        if (count == 0) return FloatArray(0)
        val first = skip * channels
        val floats = if (float) bytes.asFloatBuffer() else null
        val shorts = if (float) null else bytes.asShortBuffer()
        return FloatArray(count) { moment ->
            var sum = 0f
            for (channel in 0 until channels) {
                val at = first + moment * channels + channel
                sum += floats?.get(at) ?: ((shorts?.get(at) ?: 0) / 32768f)
            }
            sum / channels
        }
    }

    companion object {
        fun of(format: MediaFormat) = PcmShape(
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE), format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1),
            format.containsKey(MediaFormat.KEY_PCM_ENCODING) && format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT,
        )
    }
}
