package app.nocturne

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Looks for new messages and friend requests while the app is closed. 15 minutes is the system's minimum. */
class SocialJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (AppForeground.visible.value) return false
        val graph = AppGraph.instance
        work = graph.scope.launch {
            withTimeoutOrNull(45_000) { runCatching { graph.social.checkNews() } }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }

    companion object {
        private const val ID = 4401

        fun follow(ctx: Context) {
            val graph = AppGraph.instance
            graph.scope.launch {
                combine(graph.cloud.state, graph.settings.state) { c, s -> c.session != null && s.socialAlerts }
                    .distinctUntilChanged().collect { on -> runCatching { set(ctx, on) } }
            }
        }

        private fun set(ctx: Context, on: Boolean) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (!on) return js.cancel(ID)
            // scheduling again would restart the 15 minutes
            if (js.allPendingJobs.any { it.id == ID }) return
            js.schedule(
                JobInfo.Builder(ID, ComponentName(ctx, SocialJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(15 * 60_000L)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}
