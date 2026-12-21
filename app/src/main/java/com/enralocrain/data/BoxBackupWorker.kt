package com.enralocrain.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

class BoxBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        if (!isAutoEnabled(context) || !BoxAuth.isConnected(context)) return@withContext Result.success()
        runCatching { backupNow(context) }.fold(
            { Result.success() },
            {
                setStatus(context, "Automatic backup failed: ${it.localizedMessage ?: "unknown error"}")
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            }
        )
    }

    companion object {
        private const val PREFS = "enral_box"
        private const val PERIODIC = "box-daily"
        private const val ONCE = "box-after-change"

        private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun isAutoEnabled(context: Context) = prefs(context).getBoolean("auto", false)
        fun status(context: Context) = prefs(context).getString("status", "No Box backup yet.").orEmpty()
        private fun setStatus(context: Context, text: String) = prefs(context).edit().putString("status", text).apply()

        /** Empty lists are skipped so a fresh install cannot wipe a good cloud copy. */
        suspend fun backupNow(context: Context): String {
            val alarms = AlarmDatabase.getInstance(context).alarmDao().getAll()
            val docs = DocStore.all(context)
            if (alarms.isEmpty() && docs.isEmpty()) return "Nothing to back up yet."
            val token = BoxAuth.accessToken(context)
            if (alarms.isNotEmpty()) BoxCloudBackup.upload(token, AlarmBackup.toJson(alarms))
            if (docs.isNotEmpty()) BoxCloudBackup.upload(token, DocStore.toJson(docs), BoxCloudBackup.DOCS_FILE)
            val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date())
            val text = "Last backup $time: ${alarms.size} alarm(s), ${docs.size} doc(s)."
            setStatus(context, text)
            return text
        }

        private fun network() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun setAuto(context: Context, enabled: Boolean) {
            prefs(context).edit().putBoolean("auto", enabled).apply()
            val manager = WorkManager.getInstance(context)
            if (!enabled) {
                manager.cancelUniqueWork(PERIODIC)
                manager.cancelUniqueWork(ONCE)
                return
            }
            val daily = PeriodicWorkRequestBuilder<BoxBackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(network())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            manager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, daily)
            backupSoon(context)
        }

        fun cancelPending(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(ONCE)
        }

        /** Called when a screen is left, to pick up recent changes. */
        fun backupSoon(context: Context) {
            if (!isAutoEnabled(context)) return
            val request = OneTimeWorkRequestBuilder<BoxBackupWorker>()
                .setConstraints(network())
                .setInitialDelay(10, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
