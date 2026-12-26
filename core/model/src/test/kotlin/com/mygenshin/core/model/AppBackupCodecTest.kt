package com.mygenshin.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppBackupCodecTest {
    private val tool = PinnedGenUiTool(
        "pin", "计数器", "养成", "session", "message",
        GenUiSurfaceRecord(
            "surface", "message", "session", tier = GenUiTier.L2,
            components = listOf(GenUiComponentNode("root", "Text", buildJsonObject { put("text", "你好") })),
            initialDataModel = buildJsonObject { put("n", 1) },
            userDataModel = buildJsonObject { put("n", 7) },
            stateRevision = 3, computedRevision = 2,
            extensionMeta = GenUiExtensionMeta(GenUiTier.L2, GenUiReactiveLogic(script = "function compute(){return {}}")),
        ),
        123, 456,
    )
    private val full = AppBackupEnvelope(
        appVersion = "1.0", exportedAtMillis = 123456,
        gachaRecords = listOf(GachaRecord("1", "123", "301", "301", "42", "行秋", "角色", 4, "2026-01-01 10:00:00")),
        buildPlans = listOf(
            BuildPlan(
                42, BuildPlanTargetType.CHARACTER, "42", "行秋", "icon", Rarity.FOUR, ElementType.HYDRO,
                requirements = listOf(MaterialRequirement(10, "面具", "m", Rarity.TWO, 12)),
            ),
        ),
        savedTeams = listOf(SavedTeamPlan(12, "测试队", members = listOf(AiTeamMemberSuggestion("行秋")))),
        pinnedGenUiTools = listOf(tool.toBackup()),
        chatSessions = listOf(AiChatSession("session", "配队", "你好", 123)),
        chatMessages = listOf(
            AiChatMessage(
                "message", "session", AiMessageRole.ASSISTANT, "你好\n世界",
                blocks = listOf(AiContentBlock.Markdown("你好"), AiContentBlock.SurfaceRef("surface")),
                toolTraces = listOf(AiToolCallTrace("trace", "wiki.search", "查询图鉴")),
                contextLabels = listOf("图鉴"), promptTokens = 2, completionTokens = 3, totalTokens = 5,
                tokensPerSecond = 2.5f, createdAtMillis = 222,
            ),
        ),
        materialInventory = mapOf(10 to 123, 11 to 0),
    )

    @Test
    fun roundTripsAllModulesAndCountsMaterialKinds() {
        val text = AppBackupCodec.encode(full)
        val decoded = AppBackupCodec.decode(text).getOrThrow()
        assertEquals(full, decoded)
        assertEquals(tool, decoded.pinnedGenUiTools.single().toDomain())
        assertEquals(text, AppBackupCodec.encode(decoded))
        assertEquals(AppBackupSummary(1, 1, 1, 1, 1, 1, 2), AppBackupCodec.summarize(decoded))
        listOf("cookie", "stoken", "ltoken", "apiKey", "api_key", "deviceFP", "accountId").forEach {
            // Compare whole JSON keys. The usage metric "totalTokens" contains the letters "ltoken".
            assertFalse(text.contains("\"$it\":", ignoreCase = true))
        }
    }

    @Test
    fun minimalEnvelopeUsesEmptyModules() {
        val empty = AppBackupCodec.decode("""{"schemaVersion":1,"exportedAtMillis":0}""").getOrThrow()
        assertEquals(AppBackupEnvelope(exportedAtMillis = 0), empty)
        assertEquals(AppBackupSummary(0, 0, 0, 0, 0, 0, 0), AppBackupCodec.summarize(empty))
    }

    @Test
    fun rejectsCredentialKeysInNestedToolStateOnBothPaths() {
        for (key in listOf("cookie", "rawCookie", "SToken", "ltoken", "api_key", "apiKey", "device_fp", "accountId")) {
            val state = JsonObject(mapOf("nested" to JsonObject(mapOf(key to JsonPrimitive("secret")))))
            val unsafe = full.copy(pinnedGenUiTools = listOf(tool.copy(surface = tool.surface.copy(userDataModel = state)).toBackup()))
            assertThrows(IllegalArgumentException::class.java) { AppBackupCodec.encode(unsafe) }
            val error = failure(Json.encodeToString(unsafe))
            assertTrue(error.contains("敏感"))
            assertFalse(error.contains("secret"))
        }
        assertTrue(failure("""{"schemaVersion":1,"exportedAtMillis":0,"api\u004bey":"secret"}""").contains("敏感"))
    }

    @Test
    fun rejectsCredentialAssignmentsInChatWithoutEchoingText() {
        val unsafe = full.copy(chatMessages = listOf(full.chatMessages.single().copy(content = "这是stoken=secret")))
        assertThrows(IllegalArgumentException::class.java) { AppBackupCodec.encode(unsafe) }
        assertFalse(failure(Json.encodeToString(unsafe)).contains("secret"))
    }

    @Test
    fun rejectsUnsupportedVersionAndIncompleteOrCorruptRecords() {
        assertTrue(failure("""{"schemaVersion":2,"futureField":true}""").contains("版本"))
        listOf(
            "not JSON", "{", "[]", "null", "{}", """{"exportedAtMillis":1}""", """{"schemaVersion":1}""",
            """{"schemaVersion":1,"exportedAtMillis":1,"chatMessages":[{}]}""",
            """{"schemaVersion":1,"exportedAtMillis":1,"unknown":true}""",
            """{"schemaVersion":1,"exportedAtMillis":1,"materialInventory":{"1":-2}}""",
            "[".repeat(200) + "]".repeat(200),
        ).forEach { assertTrue(failure(it).isNotBlank()) }
    }

    @Test
    fun enforcesUtf8LimitBeforeParsing() {
        assertTrue(failure("x".repeat(16 * 1024 * 1024 + 1)).contains("16 MB"))
        assertTrue(failure("界".repeat(6 * 1024 * 1024)).contains("16 MB"))
    }

    private fun failure(text: String): String =
        requireNotNull(AppBackupCodec.decode(text).exceptionOrNull()).message.orEmpty()
}
