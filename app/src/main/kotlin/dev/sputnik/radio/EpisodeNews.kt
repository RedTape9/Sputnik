package dev.sputnik.radio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import java.io.IOException

const val OPEN_PODCAST = "dev.sputnik.radio.OPEN_PODCAST"
const val PODCAST_ID = "podcast"
private const val CHANNEL = "episodes"
private const val JOB = 7401
private const val EVERY_MS = 6 * 60 * 60_000L

/** Whether the listener wants to be told about new episodes of the shows they follow. */
interface NewsSwitch {
    var news: Boolean
}

/** A switch that stays where it is put, for previews and tests. */
class RememberedNews(override var news: Boolean = false) : NewsSwitch

/** What has been announced already, so that no episode is announced twice. */
interface NewsMarks {
    fun announcedAt(podcastId: String): Long
    fun announced(podcastId: String, at: Long)
}

/**
 * Looks at the feeds of the followed shows and announces what is new. A show that cannot be reached right now
 * is skipped and looked at again next time.
 */
class EpisodeNews(
    private val catalog: PodcastCatalog,
    private val library: () -> PodcastLibrary,
    private val marks: NewsMarks,
    private val announce: (Podcast, List<Episode>) -> Unit,
) {
    fun check() {
        val known = library()
        for (followed in known.subscriptions) {
            val episodes = try {
                catalog.episodes(followed.podcast)
            } catch (e: IOException) {
                continue
            }
            val fresh = known.unannounced(followed.podcast, episodes, marks.announcedAt(followed.podcast.id))
            if (fresh.isEmpty()) continue
            announce(followed.podcast, fresh)
            marks.announced(followed.podcast.id, fresh.maxOf { it.publishedAt ?: 0 })
        }
    }
}

/**
 * The switch and the marks on this device. Switching on asks Android to run the check about every six hours
 * while there is a connection; switching off cancels it, and then no feed is contacted in the background.
 */
class LocalEpisodeNews(context: Context, private val wifiOnly: () -> Boolean = { false }) : NewsSwitch, NewsMarks {
    private val app = context.applicationContext
    private val notes = app.getSharedPreferences("episode-news", Context.MODE_PRIVATE)

    override var news: Boolean
        get() = notes.getBoolean("on", false)
        set(value) {
            notes.edit { putBoolean("on", value) }
            schedule()
        }

    override fun announcedAt(podcastId: String): Long = notes.getLong("at:$podcastId", 0)

    override fun announced(podcastId: String, at: Long) = notes.edit { putLong("at:$podcastId", at) }

    /** Brings Android's schedule in line with the switch and with the listener's Wi-Fi rule. */
    fun schedule() {
        val jobs = app.getSystemService(JobScheduler::class.java) ?: return
        if (!news) return jobs.cancel(JOB)
        val network = if (wifiOnly()) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
        // Scheduling again would restart the wait, so an unchanged schedule is left alone.
        if (jobs.getPendingJob(JOB)?.networkType == network) return
        val job = JobInfo.Builder(JOB, ComponentName(app, EpisodeCheck::class.java))
            .setPeriodic(EVERY_MS)
            .setRequiredNetworkType(network)
            .setPersisted(true)
            .build()
        runCatching { jobs.schedule(job) }
    }
}

/** Where the background check reads feeds from. Tests replace it so that no test depends on the network. */
internal var newsSource: (Context) -> PodcastCatalog = { context ->
    val policy = ListeningPreferences(context.applicationContext)
    PodcastDirectory(plain = { policy.plain })
}

/** Android runs this in the background on the schedule set by [LocalEpisodeNews]. */
class EpisodeCheck : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            runCatching {
                val shelf = LocalPodcasts(app)
                EpisodeNews(newsSource(app), { shelf.library }, LocalEpisodeNews(app)) { podcast, episodes -> announceEpisodes(app, podcast, episodes) }.check()
            }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = false
}

/** One notification per show; a tap opens the show's page. Nothing appears when notifications are switched off for the app. */
internal fun announceEpisodes(context: Context, podcast: Podcast, episodes: List<Episode>) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(CHANNEL) == null) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.news_channel), NotificationManager.IMPORTANCE_DEFAULT))
    }
    val open = PendingIntent.getActivity(
        context, podcast.id.hashCode(),
        Intent(context, MainActivity::class.java).setAction(OPEN_PODCAST).putExtra(PODCAST_ID, podcast.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val text = episodes.singleOrNull()?.title ?: context.resources.getQuantityString(R.plurals.news_episodes, episodes.size, episodes.size)
    val notification = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.music_note)
        .setContentTitle(podcast.title)
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(episodes.take(5).joinToString("\n") { it.title }))
        .setAutoCancel(true)
        .setContentIntent(open)
        .build()
    runCatching { manager.notify(podcast.id.hashCode(), notification) }
}
