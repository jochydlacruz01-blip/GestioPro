package com.gestiopro.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CustomerEntity::class,
        ProductEntity::class,
        SaleEntity::class,
        SaleLineEntity::class,
        PaymentEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class GestionProDatabase : RoomDatabase() {
    abstract fun gestionProDao(): GestionProDao

    companion object {
        @Volatile private var INSTANCE: GestionProDatabase? = null

        fun getInstance(context: Context): GestionProDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GestionProDatabase::class.java,
                    "gestiopro-local.db"
                ).build().also { INSTANCE = it }
            }
    }
}
