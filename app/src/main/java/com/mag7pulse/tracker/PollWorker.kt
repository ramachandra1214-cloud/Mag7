package com.mag7pulse.tracker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Background check (WorkManager minimum interval is 15 min — not 30 seconds). */
class PollWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        return try {
            SignalNotifier.check(applicationContext, Repository.fetchAll())
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
