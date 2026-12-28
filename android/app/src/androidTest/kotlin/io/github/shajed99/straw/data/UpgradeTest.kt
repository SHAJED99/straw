package io.github.shajed99.straw.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpgradeTest {
    @get:Rule val migration = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), NativeDb::class.java)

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
