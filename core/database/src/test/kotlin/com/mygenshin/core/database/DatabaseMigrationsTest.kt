package com.mygenshin.core.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseMigrationsTest {

    @Test
    fun `ALL_MIGRATIONS forms a contiguous chain from version 1 to 8`() {
        val migrations = MyGenshinDatabase.ALL_MIGRATIONS
        assertEquals(7, migrations.size)
        for (i in migrations.indices) {
            val expectedStart = i + 1
            val expectedEnd = i + 2
            assertEquals(expectedStart, migrations[i].startVersion)
            assertEquals(expectedEnd, migrations[i].endVersion)
        }
        assertTrue(migrations.first().startVersion == 1)
        assertTrue(migrations.last().endVersion == 8)
    }
}
