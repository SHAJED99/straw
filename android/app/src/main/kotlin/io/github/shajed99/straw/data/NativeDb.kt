package io.github.shajed99.straw.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * The native queue database, file `straw_native.db` (SDD 7.3). Version 1; every schema
 * change adds a Migration and a test against the exported schema in app/schemas
 * (SRS-DATA-01). Excluded from backup (SRS-DATA-02).
 */
@Database(entities = [TaskEntity::class], version = 1, exportSchema = true)
abstract class NativeDb : RoomDatabase() {
    abstract fun tasks(): TaskDao

    companion object {
        const val FILE = "straw_native.db"

        fun open(context: Context): NativeDb =
            Room.databaseBuilder(context, NativeDb::class.java, FILE).build()
    }
}
