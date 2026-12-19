package dev.sputnik.radio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.time.Instant

private const val CHANNEL = "alarm"
private const val NOTIFICATION = 7301
private const val LONGEST_RING_MS = 60 * 60_000L

/**
 * Rings one alarm: starts the station, lets the local signal take over when the radio stays silent,
 * and ends when the listener stops, snoozes or simply keeps listening.
 */
class AlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var radio: RadioPlayer? = null
    private var bound = false
    private var alarm: Alarm? = null
    private var startedAt = 0L
    private var lastHeard: Long? = null
    private var hasStation = true
    private var signal: Ringtone? = null
    internal var sound = RingSound.Silent
        private set

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            radio = (binder as? PlaybackBinder)?.radio ?: return
            startRadio()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            radio = null
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            update()
            if (alarm != null) handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val wanted = LocalAlarms(this).alarms[intent?.getIntExtra(ALARM_ID, 0) ?: 0]
        // The system expects the notification at once, even if there turns out to be nothing to ring.
        ServiceCompat.startForeground(
            this, NOTIFICATION, notification(wanted),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
        if (wanted == null || alarm != null) {
            if (alarm == null) finish(stopRadio = false)
            return START_NOT_STICKY
        }
        val book = LocalAlarms(this)
        book.alarms = book.alarms.rang(wanted.id)
        AlarmScheduler(this).schedule()
        alarm = wanted
        startedAt = SystemClock.elapsedRealtime()
        AlarmLink.ringing.value = wanted.id
        AlarmLink.control = ::control
        bound = bindService(Intent(this, PlaybackService::class.java).setAction(LOCAL_PLAYBACK), connection, BIND_AUTO_CREATE)
        handler.post(ticker)
        return START_NOT_STICKY
    }

    private fun startRadio() {
        val wanted = alarm ?: return
        val player = radio ?: return
        val favorites = LocalFavorites(this).load()
        val target = wanted.station?.let { Resume(it, favorites.takeIf { list -> it in list } ?: listOf(it)) }
            ?: resume(null, favorites, player.state.value.listened)
        hasStation = target != null
        if (target != null) player.wake(target.queue, target.station, wanted.rampSeconds, wanted.stopAfterMinutes)
    }

    private fun online(): Boolean {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        return connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private fun update() {
        val wanted = alarm ?: return
        val now = SystemClock.elapsedRealtime()
        val playback = radio?.state?.value
        val waiting = playback?.failure != null || playback?.error == true || playback?.blocked != null
        val playing = playback != null && playback.station != null && playback.stream != null &&
            playback.active && !playback.buffering && !waiting
        if (playing) lastHeard = now
        // The radio was on and the listener, the sleep timer or the end of the schedule switched it off: that is not a failure.
        val switchedOff = lastHeard != null && playback != null && !waiting && (playback.station == null || !playback.active)
        if (switchedOff || now - startedAt >= LONGEST_RING_MS) return finish(stopRadio = false)
        sound = ringSound(now - (lastHeard ?: startedAt), playing, online(), hasStation)
        when (sound) {
            RingSound.Signal -> startSignal(now - startedAt, wanted.rampSeconds)
            RingSound.Radio -> stopSignal()
            RingSound.Silent -> Unit
        }
    }

    private fun startSignal(elapsedMs: Long, rampSeconds: Int) {
        val tone = signal ?: runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(this, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
            }
        }.getOrNull().also { signal = it } ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) tone.volume = rampVolume(elapsedMs, rampSeconds)
        if (!tone.isPlaying) tone.play()
    }

    private fun stopSignal() {
        signal?.takeIf { it.isPlaying }?.stop()
    }

    private fun control(action: String) {
        when (action) {
            ALARM_STOP -> finish(stopRadio = true)
            ALARM_SNOOZE -> finish(stopRadio = true, snooze = true)
            ALARM_KEEP -> finish(stopRadio = false)
        }
    }

    private fun finish(stopRadio: Boolean, snooze: Boolean = false) {
        val wanted = alarm
        alarm = null
        sound = RingSound.Silent
        handler.removeCallbacks(ticker)
        stopSignal()
        signal = null
        // Stopping also withdraws the wish to play, so a network that returns later cannot bring the radio back.
        if (stopRadio) radio?.command(Command.Stop)
        if (snooze && wanted != null) {
            val book = LocalAlarms(this)
            book.alarms = book.alarms.snooze(wanted.id, Instant.now())
            AlarmScheduler(this).schedule()
        }
        if (wanted != null) {
            AlarmLink.ringing.value = null
            AlarmLink.control = null
        }
        if (bound) unbindService(connection)
        bound = false
        radio = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (alarm != null) finish(stopRadio = false)
        super.onDestroy()
    }

    private fun button(action: String, code: Int) = PendingIntent.getBroadcast(
        this, code, Intent(this, AlarmReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notification(wanted: Alarm?): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            // The channel itself is silent: the radio or the signal is the sound of the alarm.
            val channel = NotificationChannel(CHANNEL, getString(R.string.alarm), NotificationManager.IMPORTANCE_HIGH)
            channel.setSound(null, null)
            manager.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java).setAction(SHOW_ALARM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.alarm)
            .setContentTitle(getString(R.string.alarm))
            .setContentText(wanted?.let { alarmTime(it.hour, it.minute) })
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(0, getString(R.string.stop), button(ALARM_STOP, 3))
            .addAction(0, getString(R.string.snooze), button(ALARM_SNOOZE, 4))
            .addAction(0, getString(R.string.keep_listening), button(ALARM_KEEP, 5))
            .build()
    }

    companion object {
        /** If the system refuses to start a service right now, the alarm is lost; the next one is still set. */
        fun ring(context: Context, id: Int) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, AlarmService::class.java).putExtra(ALARM_ID, id))
            }.onFailure { AlarmScheduler(context.applicationContext).schedule() }
        }
    }
}

internal fun alarmTime(hour: Int, minute: Int): String = "%02d:%02d".format(hour, minute)
