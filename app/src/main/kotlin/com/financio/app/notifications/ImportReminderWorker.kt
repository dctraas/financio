package com.financio.app.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.financio.app.data.local.AppPreferences
import com.financio.core.repository.TransactionRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * "Nog niet geimporteerd sinds X dagen": checks once a day whether the newest transaction is older
 * than the days chosen in Instellingen, and if so posts a notification that opens the import screen.
 * Reminds at most every 3 days. Same constructor-only style as [WeeklyDigestWorker], and scheduled
 * unconditionally - a disabled reminder (0 days) makes a run a no-op.
 */
class ImportReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Entry {
        fun transactionRepository(): TransactionRepository
        fun appPreferences(): AppPreferences
    }

    override suspend fun doWork(): Result {
        val entry = EntryPointAccessors.fromApplication(applicationContext, Entry::class.java)
        val preferences = entry.appPreferences()
        val thresholdDays = preferences.importReminderDays.value
        if (thresholdDays <= 0) return Result.success()

        val today = LocalDate.now()
        val newest = entry.transactionRepository().observeAllTransactions().first().maxOfOrNull { it.date } ?: return Result.success()
        val daysSince = ChronoUnit.DAYS.between(newest, today).toInt()
        if (daysSince < thresholdDays) return Result.success()

        val lastReminder = preferences.lastImportReminderDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (lastReminder != null && ChronoUnit.DAYS.between(lastReminder, today) < MIN_DAYS_BETWEEN_REMINDERS) return Result.success()

        NotificationHelper.notifyImportReminder(applicationContext, daysSince)
        preferences.lastImportReminderDate = today.toString()
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "import_reminder"
        private const val MIN_DAYS_BETWEEN_REMINDERS = 3L

        /** Idempotent - safe on every app start. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ImportReminderWorker>(1, TimeUnit.DAYS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
