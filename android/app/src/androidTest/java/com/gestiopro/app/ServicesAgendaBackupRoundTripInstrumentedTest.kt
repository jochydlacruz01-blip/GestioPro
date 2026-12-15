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
        DatabaseTransfer.export(context, encryptedBackup, "SrvAgenda29!".toCharArray())
        val backupBytes = encryptedBackup.toByteArray()
        assert(backupBytes.isNotEmpty())

        DatabaseTransfer.verifyBackup(
            context,
            ByteArrayInputStream(backupBytes),
            "SrvAgenda29!".toCharArray()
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
            "SrvAgenda29!".toCharArray()
        )

        val restoredDao = GestionProDatabase.getInstance(context).gestionProDao()
        val restoredServices = restoredDao.allServices()
        val restoredAppointments = restoredDao.allAppointments()
        val restoredNotes = restoredDao.allBusinessNotes()
        val restoredFlags = restoredDao.moduleFeatureSettings()

        assertEquals(listOf(serviceId), restoredServices.map { it.id })
        assertEquals(listOf(appointmentId), restoredAppointments.map { it.id })
        assertEquals(listOf(noteId), restoredNotes.map { it.id })
        assertNotNull(restoredFlags)
        assertEquals(true, restoredFlags!!.servicesEnabled)
        assertEquals(false, restoredFlags.agendaEnabled)
        assertEquals("Preferencia del cliente", restoredNotes.single().title)
        assertEquals(serviceId, restoredServices.single().id)
        assertEquals(appointmentId, restoredNotes.single().appointmentId)
    }
}
