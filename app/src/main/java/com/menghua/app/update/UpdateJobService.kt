package com.menghua.app.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

object UpdateJobScheduler {

    private const val JOB_ID = 1006
    private const val PERIOD_MS = 24 * 60 * 60 * 1000L

    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(JOB_ID) != null) return

        val job = JobInfo.Builder(
            JOB_ID,
            ComponentName(context, UpdateJobService::class.java)
        )
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setPeriodic(PERIOD_MS)
            .build()

        runCatching { scheduler.schedule(job) }
    }
}

/**
 * 系统托管的每日更新检查：设备联网后执行，重启后依然有效。
 * 全程在后台完成下载，不打断正在进行的监测。
 */
class UpdateJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = applicationContext
        Thread({
            try {
                UpdateManager.autoCheckBlocking(app)
            } catch (_: Throwable) {
            } finally {
                jobFinished(params, false)
            }
        }, "menghua-update-job").start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}
