package com.mygenshin.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.PinnedGenUiTool
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseMigrationsTest {

    @Test
    fun `ALL_MIGRATIONS forms a contiguous chain from version 1 to 9`() {
        val migrations = MyGenshinDatabase.ALL_MIGRATIONS
        assertEquals(8, migrations.size)
        for (i in migrations.indices) {
            assertEquals(i + 1, migrations[i].startVersion)
            assertEquals(i + 2, migrations[i].endVersion)
        }
    }

    @Test
    fun `8 to 9 adds only the pinned tools table and its timestamp index as exported by Room`() {
        val sql = mutableListOf<String>()
        val type = SupportSQLiteDatabase::class.java
        val db = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            check(method.name == "execSQL")
            sql += args.single() as String
            null
        } as SupportSQLiteDatabase
        MyGenshinDatabase.MIGRATION_8_9.migrate(db)

        fun entities(version: Int) = Json.parseToJsonElement(
            File("schemas/${MyGenshinDatabase::class.java.name}/$version.json").readText(),
        ).jsonObject.getValue("database").jsonObject.getValue("entities").jsonArray
            .associateBy { it.jsonObject.getValue("tableName").jsonPrimitive.content }

        val table = "pinned_genui_tools"
        val schema = entities(9)
        assertEquals(entities(8), schema - table)
        val tool = schema.getValue(table).jsonObject
        val index = tool.getValue("indices").jsonArray.single().jsonObject
        assertEquals("index_pinned_genui_tools_updatedAtMillis", index.getValue("name").jsonPrimitive.content)
        val expected = listOf(tool, index).map {
            it.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)
        }
        fun normalize(statement: String) = statement.replace("`", "").replace(Regex("\\s+"), "")
        assertEquals(expected.map(::normalize), sql.map(::normalize))
    }

    @Test
    fun `pinned snapshot round trips and reads the latest state independently`() {
        val surface = GenUiSurfaceRecord(
            surfaceId = "surface", messageId = "message", sessionId = "session",
            userDataModel = buildJsonObject { put("count", 1) }, stateRevision = 2, computedRevision = 1,
        )
        val tool = PinnedGenUiTool("id", "工具", surface = surface, pinnedAtMillis = 10, updatedAtMillis = 11)
        val row = tool.toEntity()
        assertEquals(tool, row.toDomain())
        val edited = row.copy(userDataModelJson = "{}", stateRevision = 4, computedRevision = 3).toDomain()
        assertTrue(edited.surface.userDataModel.isEmpty())
        assertEquals(4L, edited.surface.stateRevision)
        assertEquals(3L, edited.surface.computedRevision)
    }
}
