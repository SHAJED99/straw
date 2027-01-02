package io.github.shajed99.straw.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The native queue database, file `straw_native.db` (SDD 7.3). Every schema change adds a
 * Migration and a test against the exported schema in app/schemas (SRS-DATA-01). Excluded
 * from backup (SRS-DATA-02).
 *
 * v2: tasks.customName and tasks.customTreeUri (per-task file name and folder).
 * v3: tasks.fileRequest (files that are no video).
 * v4: tasks.secret (chosen in a private tab).
 */
@Database(entities = [TaskEntity::class], version = 4, exportSchema = true)
abstract class NativeDb : RoomDatabase() {
    abstract fun tasks(): TaskDao

    companion object {
        const val FILE = "straw_native.db"

        /** SQL run by [MIGRATION_1_2], in order. */
        val MIGRATION_1_2_SQL = listOf(
            "ALTER TABLE `tasks` ADD COLUMN `customName` TEXT",
            "ALTER TABLE `tasks` ADD COLUMN `customTreeUri` TEXT",
        )

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_1_2_SQL.forEach(db::execSQL)
            }
        }

        const val MIGRATION_2_3_SQL = "ALTER TABLE `tasks` ADD COLUMN `fileRequest` TEXT"

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(MIGRATION_2_3_SQL)
        }

        /** Files already knew it: FileTask.secret. Videos did not. */
        val MIGRATION_3_4_SQL = listOf(
            "ALTER TABLE `tasks` ADD COLUMN `secret` INTEGER NOT NULL DEFAULT 0",
            "UPDATE `tasks` SET `secret` = 1 WHERE `fileRequest` LIKE '%\"secret\":true%'",
        )

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) = MIGRATION_3_4_SQL.forEach(db::execSQL)
        }

        fun open(context: Context): NativeDb =
            Room.databaseBuilder(context, NativeDb::class.java, FILE)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}
