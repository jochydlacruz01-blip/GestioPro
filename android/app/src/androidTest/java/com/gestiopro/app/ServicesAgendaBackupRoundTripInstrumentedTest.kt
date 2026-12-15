package com.gestiopro.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gestiopro.app.data.local.AppointmentEntity
import com.gestiopro.app.data.local.BusinessNoteEntity
import com.gestiopro.app.data.local.CustomerEntity
import com.gestiopro.app.data.local.DatabaseTransfer
import com.gestiopro.app.data.local.GestionProDatabase
import com.gestiopro.app.data.local.ModuleFeatureSettingsEntity
import com.gestiopro.app.data.local.ServiceEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class ServicesAgendaBackupRoundTripInstrumentedTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun closeDatabase() {
        GestionProDatabase.closeInstance()
    }

    @Test
    fun backupAndRestorePreserveServiceAppointmentNotesAndIndependentFeatureFlags() = runBlocking {
        val timestamp = LocalDateTime.now().toString()
        val dao = GestionProDatabase.getInstance(context).gestionProDao()
        val customerId = "backup-service-customer"
        val serviceId = "backup-service-makeup"
        val appointmentId = "backup-service-appointment"
        val noteId = "backup-service-note"

        dao.insertCustomer(
            CustomerEntity(
                id = customerId,
                name = "Cliente de prueba de respaldo",
                createdAt = timestamp
            )
        )
        dao.insertService(
            ServiceEntity(
                id = serviceId,
                name = "Maquillaje social",
                category = "Belleza",
                description = "Servicio de prueba para validar respaldo",
                priceCents = 250000,
                estimatedCostCents = 50000,
                durationMinutes = 60,
                active = true,
                createdAt = timestamp,
                updatedAt = timestamp
            )
        )
        dao.insertAppointment(
            AppointmentEntity(
                id = appointmentId,
                customerId = customerId,
                serviceId = serviceId,
                title = "Maquillaje para evento",
                scheduledAt = timestamp,
                durationMinutes = 75,
                agreedPriceCents = 275000,
                status = "confirmed",
                notes = "Traer referencia de estilo",
                createdAt = timestamp,
                updatedAt = timestamp
            )
        )
        dao.insertBusinessNote(
            BusinessNoteEntity(
                id = noteId,
                customerId = customerId,
                appointmentId = appointmentId,
                title = "Preferencia del cliente",
                content = "Prefiere tonos naturales",
                reminderAt = timestamp,
                createdAt = timestamp,
                updatedAt = timestamp
            )
        )
        dao.saveModuleFeatureSettings(
            ModuleFeatureSettingsEntity(
                servicesEnabled = true,
                agendaEnabled = false,
                updatedAt = timestamp
            )
        )

        val encryptedBackup = ByteArrayOutputStream()
        DatabaseTransfer.export(context, encryptedBackup, "SAG029".toCharArray())
        val backupBytes = encryptedBackup.toByteArray()
        assert(backupBytes.isNotEmpty())

        DatabaseTransfer.verifyBackup(
            context,
            ByteArrayInputStream(backupBytes),
            "SAG029".toCharArray()
        )

        // Mutate the live database after the snapshot. Restore must return the exact saved state.
        val changedDao = GestionProDatabase.getInstance(context).gestionProDao()
        changedDao.saveModuleFeatureSettings(
            ModuleFeatureSettingsEntity(
                servicesEnabled = false,
                agendaEnabled = true,
                updatedAt = timestamp
            )
        )
        changedDao.insertService(
            ServiceEntity(
                id = "backup-service-after-snapshot",
                name = "Registro posterior",
                category = "Prueba",
                description = "",
                priceCents = 10000,
                estimatedCostCents = null,
                durationMinutes = 15,
                active = true,
                createdAt = timestamp,
                updatedAt = timestamp
            )
        )

        DatabaseTransfer.restore(
            context,
            ByteArrayInputStream(backupBytes),
            "SAG029".toCharArray()
        )

        val restoredDao = GestionProDatabase.getInstance(context).gestionProDao()
        val restoredServices = restoredDao.allServices()
        val restoredAppointments = restoredDao.allAppointments()
        val restoredNotes = restoredDao.allBusinessNotes()
        val restoredFlags = restoredDao.moduleFeatureSettings()

        // DatabaseTransfer.restore closes the previous Room instance. Accessing the DAO
        // here opens the restored database again, so these assertions also cover reopen.
        assertEquals(listOf(serviceId), restoredServices.map { it.id })
        assertEquals(listOf(appointmentId), restoredAppointments.map { it.id })
        assertEquals(listOf(noteId), restoredNotes.map { it.id })
        assertFalse(restoredServices.any { it.id == "backup-service-after-snapshot" })

        val restoredService = restoredServices.single()
        assertEquals("Maquillaje social", restoredService.name)
        assertEquals("Belleza", restoredService.category)
        assertEquals("Servicio de prueba para validar respaldo", restoredService.description)
        assertEquals(250000L, restoredService.priceCents)
        assertEquals(50000L, restoredService.estimatedCostCents)
        assertEquals(60, restoredService.durationMinutes)
        assertEquals(true, restoredService.active)
        assertEquals(timestamp, restoredService.createdAt)
        assertEquals(timestamp, restoredService.updatedAt)

        val restoredAppointment = restoredAppointments.single()
        assertEquals(customerId, restoredAppointment.customerId)
        assertEquals(serviceId, restoredAppointment.serviceId)
        assertEquals("Maquillaje para evento", restoredAppointment.title)
        assertEquals(timestamp, restoredAppointment.scheduledAt)
        assertEquals(75, restoredAppointment.durationMinutes)
        assertEquals(275000L, restoredAppointment.agreedPriceCents)
        assertEquals("confirmed", restoredAppointment.status)
        assertEquals("Traer referencia de estilo", restoredAppointment.notes)
        assertEquals(timestamp, restoredAppointment.createdAt)
        assertEquals(timestamp, restoredAppointment.updatedAt)

        val restoredNote = restoredNotes.single()
        assertEquals(customerId, restoredNote.customerId)
        assertEquals(appointmentId, restoredNote.appointmentId)
        assertEquals("Preferencia del cliente", restoredNote.title)
        assertEquals("Prefiere tonos naturales", restoredNote.content)
        assertEquals(timestamp, restoredNote.reminderAt)
        assertEquals(timestamp, restoredNote.createdAt)
        assertEquals(timestamp, restoredNote.updatedAt)

        assertNotNull(restoredFlags)
        assertEquals("default", restoredFlags!!.id)
        assertEquals(true, restoredFlags.servicesEnabled)
        assertEquals(false, restoredFlags.agendaEnabled)
        assertEquals(timestamp, restoredFlags.updatedAt)
    }
}
