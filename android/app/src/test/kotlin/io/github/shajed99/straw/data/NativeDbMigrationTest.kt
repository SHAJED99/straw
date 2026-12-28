package io.github.shajed99.straw.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shape of the v1 → v2 migration (per-task name and folder). The on-device check is SRS-DATA-01. */
class NativeDbMigrationTest {
    @Test fun migratesFrom1To2() {
        assertEquals(1, NativeDb.MIGRATION_1_2.startVersion)
        assertEquals(2, NativeDb.MIGRATION_1_2.endVersion)
    }

    @Test fun addsBothNullableColumns() {
        val sql = NativeDb.MIGRATION_1_2_SQL
        assertEquals(2, sql.size)
        assertTrue(sql[0].contains("ADD COLUMN `customName` TEXT"))
        assertTrue(sql[1].contains("ADD COLUMN `customTreeUri` TEXT"))
        assertTrue(sql.none { it.contains("NOT NULL", ignoreCase = true) })
    }
}
