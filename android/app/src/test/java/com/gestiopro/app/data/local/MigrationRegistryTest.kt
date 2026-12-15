package com.gestiopro.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class MigrationRegistryTest {
    @Test
    fun registersOneContiguousForwardMigrationForEveryVersionThroughCurrentSchema() {
        val migrations = GestionProDatabase.registeredMigrations()

        assertEquals(27, migrations.size)
        assertEquals(
            (1..27).map { version -> version to version + 1 },
            migrations.map { migration -> migration.startVersion to migration.endVersion }
        )
        assertEquals(28, migrations.maxOf { it.endVersion })
    }

    @Test
    fun doesNotRegisterDuplicateMigrationEdges() {
        val migrations = GestionProDatabase.registeredMigrations()
        val edges = migrations.map { it.startVersion to it.endVersion }

        assertEquals(edges.size, edges.toSet().size)
    }
}
