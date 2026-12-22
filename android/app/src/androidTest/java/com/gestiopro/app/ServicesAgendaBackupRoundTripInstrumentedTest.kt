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
import com.gestiopro.app.data.local.ServiceCategoryEntity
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
    private val context = IsolatedInstrumentedContext(ApplicationProvider.getApplicationContext<Context>())

    @After
    fun closeDatabase() {
        GestionProDatabase.closeInstance()
        context.cleanup()
    }

    @Test
    fun backupAndRestorePreserveServiceAppointmentNotesAndIndependentFeatureFlags() = runBlocking {
        val timestamp = LocalDateTime.now().toString()
        val dao = GestionProDatabase.getInstance(context).gestionProDao()
        val customerId = "backup-service-customer"
        val serviceId = "backup-service-makeup"
        val categoryId = "backup-service-category"
        val appointmentId = "backup-service-appointment"
        val noteId = "backup-service-note"

        val financialDb = GestionProDatabase.getInstance(context).openHelper.writableDatabase
        dao.insertCustomer(
            CustomerEntity(
                id = customerId,
                name = "Cliente de prueba de respaldo",
                createdAt = timestamp
            )
        )
        dao.insertServiceCategory(
            ServiceCategoryEntity(
                id = categoryId,
                name = "Belleza",
                description = "Servicios estéticos y cuidado personal",
                active = true,
                createdAt = timestamp,
                updatedAt = timestamp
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
                updatedAt = timestamp,
                categoryId = categoryId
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
        // Exercise both legacy service history and unified invoice service lines through backup.
        financialDb.execSQL(
            """INSERT INTO service_charges(
                id, appointmentId, serviceId, customerId, description, performedAt,
                amountCents, costCents, status, createdAt, updatedAt
            ) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            arrayOf<Any?>("backup-service-charge", appointmentId, serviceId, customerId,
                "Maquillaje social realizado", timestamp, 275000L, 50000L, "open", timestamp, timestamp)
        )
        financialDb.execSQL(
            """INSERT INTO service_payments(
                id, chargeId, amountCents, paymentMethod, paidAt, note,
                externalReference, reversedAt, reversalReason
            ) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            arrayOf<Any?>("backup-service-payment", "backup-service-charge", 100000L,
                "efectivo", timestamp, "Abono de prueba", null, null, null)
        )

        financialDb.execSQL(
            """INSERT INTO sales(
                id, customerId, subtotalCents, discountCents, totalCents, paidCents,
                balanceCents, status, createdAt, dueAt, deliveryCents
            ) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            arrayOf<Any?>("backup-unified-sale", customerId, 275000L, 0L, 275000L, 0L,
                275000L, "open", timestamp, null, 0L)
        )
        financialDb.execSQL(
            """INSERT INTO sale_service_lines(
                id, saleId, serviceId, description, quantityMilliUnits,
                unitPriceCents, lineTotalCents, unitCostCents, legacyChargeId
            ) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            arrayOf<Any?>("backup-unified-service-line", "backup-unified-sale", serviceId,
                "Maquillaje social", 1000L, 275000L, 275000L, null, null)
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
                agendaMode = "GENERAL",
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
        val restoredCategories = restoredDao.allServiceCategories()
        val restoredAppointments = restoredDao.allAppointments()
        val restoredNotes = restoredDao.allBusinessNotes()
        val restoredFlags = restoredDao.moduleFeatureSettings()

        // DatabaseTransfer.restore closes the previous Room instance. Accessing the DAO
        // here opens the restored database again, so these assertions also cover reopen.
        assertEquals(listOf(serviceId), restoredServices.map { it.id })
        assertEquals(listOf(categoryId), restoredCategories.map { it.id })
        assertEquals(listOf(appointmentId), restoredAppointments.map { it.id })
        assertEquals(listOf(noteId), restoredNotes.map { it.id })
        assertFalse(restoredServices.any { it.id == "backup-service-after-snapshot" })
        val restoredDb = GestionProDatabase.getInstance(context).openHelper.readableDatabase
        restoredDb.query("SELECT amountCents, costCents, status FROM service_charges WHERE id = 'backup-service-charge'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(275000L, cursor.getLong(0))
            assertEquals(50000L, cursor.getLong(1))
            assertEquals("open", cursor.getString(2))
        }
        restoredDb.query("SELECT amountCents, paymentMethod, note FROM service_payments WHERE id = 'backup-service-payment'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(100000L, cursor.getLong(0))
            assertEquals("efectivo", cursor.getString(1))
            assertEquals("Abono de prueba", cursor.getString(2))
        }
        restoredDb.query(
            "SELECT saleId, serviceId, description, lineTotalCents, unitCostCents FROM sale_service_lines WHERE id = 'backup-unified-service-line'"
        ).use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("backup-unified-sale", cursor.getString(0))
            assertEquals(serviceId, cursor.getString(1))
            assertEquals("Maquillaje social", cursor.getString(2))
            assertEquals(275000L, cursor.getLong(3))
            assertEquals(true, cursor.isNull(4))
        }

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
        assertEquals(categoryId, restoredService.categoryId)

        val restoredCategory = restoredCategories.single()
        assertEquals("Belleza", restoredCategory.name)
        assertEquals("Servicios estéticos y cuidado personal", restoredCategory.description)
        assertEquals(true, restoredCategory.active)

        // Catalog maintenance is editable and archival preserves existing records.
        assertEquals(1, restoredDao.updateService(
            serviceId, "Maquillaje profesional", "Belleza", categoryId,
            "Servicio actualizado", 300000L, 60000L, 90, timestamp
        ))
        assertEquals(1, restoredDao.updateServiceCategory(
            categoryId, "Estética", "Belleza y cuidado personal", timestamp
        ))
        assertEquals("Maquillaje profesional", restoredDao.serviceById(serviceId)!!.name)
        assertEquals("Estética", restoredDao.serviceCategoryById(categoryId)!!.name)
        assertEquals(1, restoredDao.setServiceActive(serviceId, false, timestamp))
        assertEquals(1, restoredDao.setServiceCategoryActive(categoryId, false, timestamp))
        assertFalse(restoredDao.activeServices().any { it.id == serviceId })
        assertFalse(restoredDao.activeServiceCategories().any { it.id == categoryId })
        assertEquals(serviceId, restoredDao.allServices().single().id)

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
        assertEquals("GENERAL", restoredFlags.agendaMode)
        assertEquals(timestamp, restoredFlags.updatedAt)
    }

    @Test
    fun modulePreferencesPersistAfterRoomDatabaseIsClosedAndReopened() = runBlocking {
        val timestamp = LocalDateTime.now().toString()
        val firstDao = GestionProDatabase.getInstance(context).gestionProDao()
        firstDao.saveModuleFeatureSettings(
            ModuleFeatureSettingsEntity(
                servicesEnabled = true,
                agendaEnabled = true,
                agendaMode = "SERVICES",
                updatedAt = timestamp
            )
        )

        GestionProDatabase.closeInstance()

        val reopenedDao = GestionProDatabase.getInstance(context).gestionProDao()
        val persisted = reopenedDao.moduleFeatureSettings()

        assertNotNull(persisted)
        assertEquals("default", persisted!!.id)
        assertEquals(true, persisted.servicesEnabled)
        assertEquals(true, persisted.agendaEnabled)
        assertEquals("SERVICES", persisted.agendaMode)
        assertEquals(timestamp, persisted.updatedAt)
    }

    @Test
    fun everySupportedAgendaModePersistsWithCompatibleModuleFlags() = runBlocking {
        val configurations = listOf(
            Triple(true, true, "GENERAL"),
            Triple(true, true, "SERVICES"),
            Triple(true, true, "BOTH"),
            Triple(false, true, "GENERAL"),
            Triple(true, false, "GENERAL"),
            Triple(false, false, "GENERAL")
        )

        configurations.forEachIndexed { index, (servicesEnabled, agendaEnabled, agendaMode) ->
            val timestamp = "agenda-mode-$index"
            GestionProDatabase.getInstance(context).gestionProDao().saveModuleFeatureSettings(
                ModuleFeatureSettingsEntity(
                    servicesEnabled = servicesEnabled,
                    agendaEnabled = agendaEnabled,
                    agendaMode = agendaMode,
                    updatedAt = timestamp
                )
            )

            GestionProDatabase.closeInstance()

            val persisted = GestionProDatabase.getInstance(context).gestionProDao().moduleFeatureSettings()
            assertNotNull(persisted)
            assertEquals(servicesEnabled, persisted!!.servicesEnabled)
            assertEquals(agendaEnabled, persisted.agendaEnabled)
            assertEquals(agendaMode, persisted.agendaMode)
            assertEquals(timestamp, persisted.updatedAt)
        }
    }

}
