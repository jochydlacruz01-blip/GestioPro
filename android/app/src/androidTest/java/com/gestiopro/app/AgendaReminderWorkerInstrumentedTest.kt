package com.gestiopro.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.gestiopro.app.data.local.BusinessNoteEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AgendaReminderWorkerInstrumentedTest {
    private var initialized = false

    private fun workManager(): WorkManager {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directExecutor = Executor { command -> command.run() }
        val configuration = Configuration.Builder()
            .setExecutor(directExecutor)
            .setTaskExecutor(directExecutor)
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration)
        initialized = true
        return WorkManager.getInstance(context)
    }

    @After
    fun tearDown() {
        if (initialized) {
            WorkManagerTestInitHelper.closeWorkDatabase()
            initialized = false
        }
    }

    @Test
    fun editingReminderReplacesOldWorkAndClearingDateCancelsAllPendingWork() {
        val manager = workManager()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val noteId = "agenda-reminder-reschedule-test"
        val uniqueName = "agenda-note-$noteId"
        val firstReminder = LocalDateTime.now().plusDays(1).withSecond(0).withNano(0).toString()
        val secondReminder = LocalDateTime.now().plusDays(2).withSecond(0).withNano(0).toString()
        val original = BusinessNoteEntity(
            id = noteId,
            customerId = null,
            appointmentId = null,
            title = "Recordatorio inicial",
            content = "Detalle inicial",
            reminderAt = firstReminder,
            createdAt = LocalDateTime.now().toString(),
            updatedAt = LocalDateTime.now().toString()
        )

        scheduleAgendaReminder(context, original)
        val firstWork = manager.getWorkInfosForUniqueWork(uniqueName).get(5, TimeUnit.SECONDS)
            .single { it.state == WorkInfo.State.ENQUEUED }
        assertEquals("Recordatorio inicial", firstWork.outputData.getString("title").orEmpty().ifBlank {
            firstWork.tags.firstOrNull { it.startsWith("agenda-note-") }.orEmpty()
        }.let { firstWork.inputData.getString("title") })
        assertEquals("Detalle inicial", firstWork.inputData.getString("content"))

        val edited = original.copy(
            title = "Recordatorio reprogramado",
            content = "Detalle actualizado",
            reminderAt = secondReminder,
            updatedAt = LocalDateTime.now().toString()
        )
        scheduleAgendaReminder(context, edited)

        val afterEdit = manager.getWorkInfosForUniqueWork(uniqueName).get(5, TimeUnit.SECONDS)
        val activeAfterEdit = afterEdit.filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
        assertEquals("Debe existir un único trabajo activo tras reprogramar.", 1, activeAfterEdit.size)
        assertNotEquals("REPLACE debe sustituir el UUID del trabajo anterior.", firstWork.id, activeAfterEdit.single().id)
        assertTrue(
            "El trabajo anterior debe quedar cancelado.",
            afterEdit.any { it.id == firstWork.id && it.state == WorkInfo.State.CANCELLED }
        )
        assertEquals("Recordatorio reprogramado", activeAfterEdit.single().inputData.getString("title"))
        assertEquals("Detalle actualizado", activeAfterEdit.single().inputData.getString("content"))

        scheduleAgendaReminder(context, edited.copy(reminderAt = null))
        val afterClear = manager.getWorkInfosForUniqueWork(uniqueName).get(5, TimeUnit.SECONDS)
        assertFalse(
            "Quitar la fecha debe cancelar todos los trabajos pendientes del compromiso.",
            afterClear.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
        )
        assertTrue(afterClear.isNotEmpty() && afterClear.all { it.state == WorkInfo.State.CANCELLED })
    }
}
