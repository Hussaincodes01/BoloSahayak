package com.bolosahayak.app.data.device

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/**
 * `set_reminder(at)` tool: inexact WorkManager reminder (no exact-alarm permission),
 * by default 24 h before a deadline such as the 72-hour crop-loss window.
 */
object Reminders {
    private const val KEY_TITLE = "title"
    private const val KEY_TEXT = "text"
    private const val KEY_CASE = "case"
    private const val KEY_CALL = "call"

    fun schedule(
        context: Context,
        caseId: String,
        title: String,
        text: String,
        deadlineAt: Long,
        leadMs: Long = TimeUnit.HOURS.toMillis(24),
        callNumber: String? = null,
    ) {
        val fireAt = deadlineAt - leadMs
        val delay = (fireAt - System.currentTimeMillis()).coerceAtLeast(TimeUnit.MINUTES.toMillis(1))
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(KEY_TITLE to title, KEY_TEXT to text, KEY_CASE to caseId, KEY_CALL to callNumber))
            .addTag("reminder")
            .build()
        runCatching { WorkManager.getInstance(context).enqueueUniqueWork("reminder_$caseId", ExistingWorkPolicy.REPLACE, request) }
    }

    fun cancelAll(context: Context) {
        runCatching { WorkManager.getInstance(context).cancelAllWorkByTag("reminder") }
    }

    class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            // The user can switch reminders off in Profile; respect it even for work queued earlier.
            if (!com.bolosahayak.app.data.local.SettingsStore(applicationContext).current().reminders) return Result.success()
            val caseId = inputData.getString(KEY_CASE)
            Notifications.remind(
                applicationContext,
                id = caseId?.hashCode() ?: 7,
                title = inputData.getString(KEY_TITLE) ?: "BoloSahayak reminder",
                text = inputData.getString(KEY_TEXT).orEmpty(),
                caseId = caseId,
                callNumber = inputData.getString(KEY_CALL),
            )
            return Result.success()
        }
    }
}
