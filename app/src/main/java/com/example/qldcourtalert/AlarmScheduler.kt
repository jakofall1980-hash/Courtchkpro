package com.example.qldcourtalert

import android.content.Context
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import java.util.Calendar
import java.util.concurrent.TimeUnit

object AlarmScheduler {

    private const val UNIQUE_DAILY_WORK_NAME = "qld_daily_6am_court_search"
    private const val UNIQUE_IMMEDIATE_WORK_NAME = "qld_immediate_court_search"

    private fun getWorkManager(context: Context): WorkManager {
        val appContext = context.applicationContext
        if (!WorkManager.isInitialized()) {
            runCatching {
                WorkManager.initialize(appContext, Configuration.Builder().build())
            }
        }
        return WorkManager.getInstance(appContext)
    }

    fun scheduleDaily6AM(context: Context) {
        val initialDelayMs = computeDelayUntilNext6AMMillis()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val dailyWork = PeriodicWorkRequestBuilder<DailySearchWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .build()

        getWorkManager(context).enqueueUniquePeriodicWork(
            UNIQUE_DAILY_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            dailyWork
        )
    }

    fun cancelDaily6AM(context: Context) {
        getWorkManager(context).cancelUniqueWork(UNIQUE_DAILY_WORK_NAME)
    }

    fun enqueueImmediateSearch(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val immediateWork = OneTimeWorkRequestBuilder<DailySearchWorker>()
            .setConstraints(constraints)
            .build()

        getWorkManager(context).enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            immediateWork
        )
    }

    fun observeImmediateSearch(context: Context): Flow<List<WorkInfo>> {
        return getWorkManager(context)
            .getWorkInfosForUniqueWorkFlow(UNIQUE_IMMEDIATE_WORK_NAME)
    }

    internal fun computeDelayUntilNext6AMMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val nextRun = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 6)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return (nextRun.timeInMillis - nowMillis).coerceAtLeast(0L)
    }
}
