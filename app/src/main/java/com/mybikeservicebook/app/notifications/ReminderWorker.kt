package com.mybikeservicebook.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mybikeservicebook.app.MainActivity
import com.mybikeservicebook.app.R
import com.mybikeservicebook.app.data.local.SessionManager
import com.mybikeservicebook.app.data.model.ReminderDueStatus
import com.mybikeservicebook.app.data.repository.BikeRepository
import com.mybikeservicebook.app.data.repository.ReminderRepository
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.domain.ReminderEvaluator
import java.util.concurrent.TimeUnit

object ReminderNotificationHelper {
    const val CHANNEL_ID = "maintenance_reminders_channel"
    private const val CHANNEL_NAME = "Bike Maintenance Reminders"
    private const val PERIODIC_WORK_NAME = "bike_service_reminder_periodic_check"
    private const val IMMEDIATE_WORK_NAME = "bike_service_reminder_immediate_check"

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts for upcoming and overdue motorcycle service reminders"
        }
        manager.createNotificationChannel(channel)
    }

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun triggerImmediateCheck(context: Context) {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun showNotification(context: Context, notificationId: Int, title: String, message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        createChannel(context)
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        context.getSystemService(NotificationManager::class.java)
            ?.notify(notificationId, notification)
    }
}

class ReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            SessionManager.init(applicationContext)
            val user = SessionManager.currentUser.value ?: return Result.success()

            val bikes = BikeRepository().getBikes(user.uid).getOrElse { return Result.retry() }
            val bikeMap = bikes.associateBy { it.id }
            val reminders = ReminderRepository().getAllForUser(user.uid).getOrElse { return Result.retry() }

            val now = System.currentTimeMillis()
            val prefs = applicationContext.getSharedPreferences("reminder_notif_log", Context.MODE_PRIVATE)
            val cooldownMillis = TimeUnit.HOURS.toMillis(12)

            reminders.forEach { reminder ->
                if (!reminder.notificationsEnabled || reminder.isCompleted) return@forEach
                val bike = bikeMap[reminder.bikeId] ?: return@forEach
                val status = ReminderEvaluator.evaluateStatus(reminder, bike.currentKilometer, now)
                if (status != ReminderDueStatus.OVERDUE && status != ReminderDueStatus.DUE_SOON) return@forEach

                val lastShown = prefs.getLong(reminder.id, 0L)
                if (now - lastShown < cooldownMillis) return@forEach

                val statusText = ReminderEvaluator.formatStatusText(reminder, bike.currentKilometer, now)
                ReminderNotificationHelper.showNotification(
                    context = applicationContext,
                    notificationId = reminder.id.hashCode(),
                    title = "${bike.shortName}: ${reminder.title}",
                    message = "$statusText · Current odometer ${Formatters.km(bike.currentKilometer)}"
                )
                prefs.edit().putLong(reminder.id, now).apply()
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
