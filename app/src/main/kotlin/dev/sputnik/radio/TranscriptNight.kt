package dev.sputnik.radio

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.core.content.edit
import kotlinx.coroutines.flow.update

/** Episodes the listener wants written down when the phone is charging. The list survives a restart. */
class TranscriptPlan(context: Context) {
    private val app = context.applicationContext
    private val notes = app.getSharedPreferences("transcript-plan", Context.MODE_PRIVATE)

    fun entries(): List<Pair<Started, Spoken>> = PodcastStorage.decodeEpisodes(notes.getString("list", null) ?: "null").map { entry ->
        entry to (Spoken.entries.firstOrNull { it.name == notes.getString("spoken:${entry.key}", null) } ?: guessSpoken(entry.podcast, entry.episode))
    }

    fun add(wanted: List<Pair<Started, Spoken>>) = synchronized(TranscriptPlan::class) {
        val fresh = wanted.map { it.first.key }.toSet()
        save(entries().filterNot { it.first.key in fresh } + wanted)
    }

    fun remove(key: String) = synchronized(TranscriptPlan::class) { save(entries().filterNot { it.first.key == key }) }

    private fun save(all: List<Pair<Started, Spoken>>) {
        notes.edit {
            clear()
            putString("list", PodcastStorage.encodeEpisodes(all.map { it.first }))
            all.forEach { (entry, spoken) -> putString("spoken:${entry.key}", spoken.name) }
        }
        show(all)
        schedule(all)
    }

    /** What waits is shown on the pages next to what is being written right now. */
    fun show(all: List<Pair<Started, Spoken>> = entries()) {
        val waiting = all.map { transcriptKey(it.first.podcast, it.first.episode) }
        TranscriptDesk.work.update { now ->
            val others = now.filterNot { it.step == TranscriptStep.PLANNED }
            others + waiting.filter { key -> others.none { it.key == key } }.map { TranscriptWork(it, TranscriptStep.PLANNED) }
        }
    }

    fun schedule(all: List<Pair<Started, Spoken>> = entries()) {
        val jobs = app.getSystemService(JobScheduler::class.java) ?: return
        if (all.isEmpty()) return jobs.cancel(JOB)
        val job = JobInfo.Builder(JOB, ComponentName(app, TranscriptNight::class.java)).setRequiresCharging(true).setPersisted(true)
            .setBackoffCriteria(JobInfo.DEFAULT_INITIAL_BACKOFF_MILLIS, JobInfo.BACKOFF_POLICY_LINEAR)
        val models = speechFolder(app)
        if (all.any { models.missing(modelFor(it.second)) > 0 }) {
            // Hundreds of megabytes in the night are fetched over an unmetered connection only.
            job.setRequiredNetwork(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED).build())
        }
        runCatching { jobs.schedule(job.build()) }
    }

    private companion object { const val JOB = 7502 }
}

/**
 * Works through the [TranscriptPlan] while the phone is charging. Android lets such work run for some minutes at a
 * time; as every text goes on where it stopped, it is simply finished in several goes.
 */
class TranscriptNight : JobService() {
    @Volatile private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        stopped = false
        Thread {
            val plan = TranscriptPlan(this)
            val tried = mutableSetOf<String>()
            while (!stopped) {
                val (entry, spoken) = plan.entries().firstOrNull { it.first.key !in tried } ?: break
                tried += entry.key
                val problem = writeTranscript(this, entry, spoken, { !stopped }) { step, share ->
                    if (!stopped) TranscriptDesk.say(TranscriptWork(transcriptKey(entry.podcast, entry.episode), step, share))
                }
                TranscriptDesk.clear(transcriptKey(entry.podcast, entry.episode))
                if (stopped) break
                // Without a connection or space it may work the next time; what cannot be read never will.
                if (problem == null || problem == TranscriptProblem.SOUND) plan.remove(entry.key)
                if (problem != null) TranscriptDesk.say(TranscriptWork(transcriptKey(entry.podcast, entry.episode), TranscriptStep.FAILED, problem = problem))
            }
            val left = plan.entries().isNotEmpty()
            plan.show()
            if (!stopped) jobFinished(params, left)
        }.start()
        return true
    }

    /** The charger was pulled or the time is up: true asks Android to go on later. */
    override fun onStopJob(params: JobParameters): Boolean {
        stopped = true
        return TranscriptPlan(this).entries().isNotEmpty()
    }
}
