package com.gestiopro.app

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
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.gestiopro.app.data.local.BusinessNoteEntity
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

private const val AGENDA_REMINDER_CHANNEL = "primordiasyn_agenda_reminders"

internal fun scheduleAgendaReminder(context: Context, note: BusinessNoteEntity) {
    val workName = "agenda-note-${note.id}"
    val reminderText = note.reminderAt
    if (reminderText == null) {
        WorkManager.getInstance(context).cancelUniqueWork(workName)
        return
    }
    val reminderAt = runCatching { LocalDateTime.parse(reminderText) }.getOrNull() ?: run {
        WorkManager.getInstance(context).cancelUniqueWork(workName)
        return
    }
    if (!reminderAt.isAfter(LocalDateTime.now())) {
        WorkManager.getInstance(context).cancelUniqueWork(workName)
        return
    }
    val delay = Duration.between(LocalDateTime.now(), reminderAt).toMillis().coerceAtLeast(0L)
    val request = OneTimeWorkRequestBuilder<AgendaReminderWorker>()
        .setInitialDelay(delay, TimeUnit.MILLISECONDS)
        .setInputData(
            Data.Builder()
                .putString("noteId", note.id)
                .putString("title", note.title)
                .putString("content", note.content)
                .build()
        )
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(workName, ExistingWorkPolicy.REPLACE, request)
}

internal fun scheduleAgendaReminders(context: Context, notes: List<BusinessNoteEntity>) {
    notes.forEach { note -> scheduleAgendaReminder(context, note) }
}

class AgendaReminderWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {
    override fun doWork(): Result {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    AGENDA_REMINDER_CHANNEL,
                    "Recordatorios de Agenda",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Avisos de compromisos y recordatorios del negocio." }
            )
        }
        val title = inputData.getString("title")?.takeIf { it.isNotBlank() } ?: "Recordatorio de Agenda"
        val content = inputData.getString("content")?.takeIf { it.isNotBlank() } ?: "Tienes un compromiso pendiente."
        val openApp = PendingIntent.getActivity(
            applicationContext,
            inputData.getString("noteId")?.hashCode() ?: id.hashCode(),
            Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, AGENDA_REMINDER_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        manager.notify(inputData.getString("noteId")?.hashCode() ?: id.hashCode(), notification)
        return Result.success()
    }
}
