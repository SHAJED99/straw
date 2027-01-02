package io.github.shajed99.straw.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.shajed99.straw.pipeline.FileTask
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpgradeTest {
    @get:Rule val migration = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), NativeDb::class.java)

    @Test fun aQueueWithoutFilesKeepsItsTasks() {
        val name = "straw-migration-test-3"
        migration.createDatabase(name, 2).apply {
            execSQL("INSERT INTO tasks (sourceUrl,normalisedUrl,kind,subtitleLangs,status,customName,createdAtMs,updatedAtMs) " +
                "VALUES ('https://example.org/a','a','AUDIO','','PAUSED','Mine',1,2)")
            close()
        }
        migration.runMigrationsAndValidate(name, 3, true, NativeDb.MIGRATION_2_3).use { migrated ->
            migrated.query("SELECT status,customName,fileRequest FROM tasks").use { rows ->
                assertTrue(rows.moveToFirst())
                assertEquals("PAUSED", rows.getString(0))
                assertEquals("Mine", rows.getString(1))
                assertTrue(rows.isNull(2))
            }
        }
    }

    @Test fun anOldQueueHasNoPrivateTasks() {
        val name = "straw-migration-test-4"
        migration.createDatabase(name, 3).apply {
            execSQL("INSERT INTO tasks (sourceUrl,normalisedUrl,kind,subtitleLangs,status,title,createdAtMs,updatedAtMs) " +
                "VALUES ('https://example.org/a','a','VIDEO','','FAILED','Mine',1,2)")
            // Exactly as v0.4.0 wrote them.
            for (secret in listOf(true, false)) execSQL("INSERT INTO tasks (sourceUrl,normalisedUrl,kind,subtitleLangs,status,fileRequest,createdAtMs,updatedAtMs) " +
                "VALUES ('https://example.org/f','f','FILE','','PAUSED',?,1,2)",
                arrayOf(FileTask("a \"secret\":true.pdf", secret = secret).toJson()))
            close()
        }
        migration.runMigrationsAndValidate(name, 4, true, NativeDb.MIGRATION_3_4).use { migrated ->
            migrated.query("SELECT status,title,secret FROM tasks").use { rows ->
                assertTrue(rows.moveToFirst())
                assertEquals("FAILED", rows.getString(0))
                assertEquals("Mine", rows.getString(1))
                assertEquals(0, rows.getInt(2))
                assertTrue(rows.moveToNext())
                assertEquals("a file from a private tab", 1, rows.getInt(2))
                assertTrue(rows.moveToNext())
                assertEquals("a name that only looks like it", 0, rows.getInt(2))
            }
        }
    }

    @Test fun preservesOldQueue() {
        val name = "straw-migration-test"
        migration.createDatabase(name, 1).apply {
            execSQL("INSERT INTO tasks (sourceUrl,normalisedUrl,kind,subtitleLangs,status,createdAtMs,updatedAtMs) " +
                "VALUES ('https://example.org/a','a','VIDEO','','QUEUED',1,2)")
            close()
        }
        migration.runMigrationsAndValidate(name, 2, true, NativeDb.MIGRATION_1_2).use { migrated ->
            migrated.query("SELECT status,customName,customTreeUri FROM tasks").use { rows ->
                assertTrue(rows.moveToFirst())
                assertEquals("QUEUED", rows.getString(0))
                assertTrue(rows.isNull(1))
                assertTrue(rows.isNull(2))
            }
        }
    }
}
