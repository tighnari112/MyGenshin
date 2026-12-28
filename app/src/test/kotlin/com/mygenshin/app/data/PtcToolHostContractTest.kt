package com.mygenshin.app.data

import com.mygenshin.core.database.dao.ArtifactSummaryRow
import com.mygenshin.core.database.dao.CachedIntDetail
import com.mygenshin.core.database.dao.CachedStringDetail
import com.mygenshin.core.database.dao.CharacterSummaryRow
import com.mygenshin.core.database.dao.WeaponSummaryRow
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.model.GenUiProvenanceSource
import com.mygenshin.core.ptc.GsPtcWritePolicy
import com.mygenshin.core.ptc.PtcToolBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue

class PtcToolHostContractTest {
    private suspend fun PtcToolBridge.call(
        name: String,
        args: String = "{}",
        error: Boolean = false,
        write: Boolean = false,
    ): JsonObject {
        val outcome = invoke(name, args)
        assertEquals("$name error", error, outcome.isError)
        assertEquals("$name write", write, outcome.isWrite)
        return Json.parseToJsonElement(outcome.jsonResult).jsonObject
    }

    private fun JsonObject.fields(vararg names: String) = assertEquals(names.toSet(), keys)

    @Test
    fun catalogAndInvalidPayloadReceipts() = runBlocking {
        val bridge = ToolFixture().bridge("")
        val list = bridge.call("ui.catalog.list")
        list.fields("catalogId", "a2uiVersion", "components", "allowedActions")
        assertEquals(JsonPrimitive("v0.9"), list["a2uiVersion"])
        list.getValue("components").jsonArray.first().jsonObject.fields("name", "tier", "category", "summary")
        val text = bridge.call("ui.catalog.describe", """{"component":"Text"}""")
        text.fields("found", "name", "tier", "category", "summary", "supportsChildren", "supportsTwoWayBinding", "props", "example")
        assertEquals(JsonPrimitive(true), text["found"])
        bridge.call("ui.catalog.describe").fields("found", "error")
        bridge.call("ui.emit", error = true).fields("ok", "errors")
    }

    @Test
    fun calculatorsAndWikiSearch() = runBlocking {
        val bridge = ToolFixture().bridge("")
        val crit = bridge.call("calc.artifactCritValue", """{"artifacts":[{"slot":"flower"}]}""")
        crit.fields("total_cv", "piece_count", "grade", "pieces")
        crit.getValue("pieces").jsonArray.single().jsonObject.fields("pos", "cv")
        val damage = bridge.call("calc.damageExpectation")
        damage.fields("expected", "crit", "non_crit", "reaction_kind", "reaction_name", "formula_summary", "multipliers")
        damage.getValue("multipliers").jsonObject.fields(
            "base",
            "dmg_bonus",
            "crit_expected",
            "crit_hit",
            "reaction",
            "em_bonus",
            "def",
            "res",
            "elevation",
            "level_multiplier",
        )
        val compare = bridge.call(
            "calc.compareBuilds",
            """{"baseline":{"base_stat":2000},"variants":[{"label":"v1","base_stat":2200}]}""",
        )
        compare.fields("baseline", "variants")
        val reactionTable = bridge.call("calc.reactionTable", """{"char_level":90}""")
        assertEquals(true, reactionTable.containsKey("level_multiplier"))
        assertEquals(true, reactionTable.containsKey("supported_reactions"))
        val wishPlan = bridge.call("calc.wishPlan", """{"budget_pulls":180,"target_char_copies":1}""")
        wishPlan.fields(
            "budget_pulls",
            "estimated_primogems",
            "estimated_fates",
            "success_probability",
            "success_pct",
            "expected_pulls",
            "p25_pulls",
            "p50_pulls",
            "p75_pulls",
            "p90_pulls",
            "worst_case_pulls",
            "curve_points",
        )
        val chars = bridge.call("wiki.search", """{"query":"神里","category":"character"}""")
        chars.fields("query", "count", "items")
        assertEquals(JsonPrimitive(2), chars["count"])
        chars.getValue("items").jsonArray.first().jsonObject.fields(
            "type", "id", "name", "rarity", "element", "weapon_type", "region", "ascension_stat",
        )
        val weapons = bridge.call("wiki.search", """{"query":"西风","category":"weapon"}""")
        weapons.getValue("items").jsonArray.first().jsonObject.fields("type", "id", "name", "rarity", "weapon_type", "sub_stat")
        assertEquals(
            Json.parseToJsonElement("""{"status":"not_found","query":"无"}"""),
            bridge.call("wiki.getCharacter", """{"id":"无"}"""),
        )
        assertEquals(
            JsonPrimitive("未找到武器: 无"),
            bridge.call("calc.weaponStats", """{"name":"无"}""", error = true)["__ptc_error"],
        )
        bridge.call("community.searchAll").fields("query", "count", "bwiki", "obc", "miyoushe_posts")
    }

    private fun emptyHost(wikiDao: WikiDao = stub()) = GenshinPtcToolHost(
        accountDao = stub { _, _ -> null },
        playerCacheDao = stub(),
        wikiDao = wikiDao,
        buildPlanDao = stub { _, _ -> flowOf(emptyList<Nothing>()) },
        gachaDao = stub { _, _ -> flowOf(emptyList<String>()) },
        enkaDao = stub { _, _ -> flowOf(emptyList<Nothing>()) },
        aiDao = stub { _, _ -> flowOf(emptyList<Nothing>()) },
        wikiRepository = stub(),
        buildPlanRepository = stub(),
        enkaRepository = stub(),
        playerDataRepository = stub(),
    )

    @Test
    fun signedOutAndEmptyLocalLists() = runBlocking {
        val bridge = emptyHost().createBridge(allowWrite = false)
        val responses = mapOf(
            "account.getActive" to """{"logged_in":false}""",
            "account.getDailyNote" to """{"status":"not_logged_in"}""",
            "account.getSignInStatus" to """{"status":"not_logged_in"}""",
            "box.list" to """{"status":"not_logged_in","characters":[]}""",
            "chronicle.getOverview" to """{"status":"not_logged_in"}""",
            "chronicle.getAbyss" to """{"status":"not_logged_in"}""",
            "gacha.getStats" to """{"status":"empty"}""",
            "plan.list" to """{"plans":[],"top_materials":[]}""",
            "team.listSaved" to """{"teams":[]}""",
        )
        for ((tool, expected) in responses) assertEquals(tool, Json.parseToJsonElement(expected), bridge.call(tool))
    }

    @Test
    fun unknownNamesAndUnauthorizedWrites() = runBlocking {
        val bridge = ToolFixture().host.createBridge(allowWrite = true)
        for (name in listOf("", "unknown", "ui.unknown")) {
            val kind = if (name.startsWith("ui.")) " UI " else "本地"
            val response = bridge.call(name, "invalid", error = true)
            response.fields("__ptc_error")
            assertEquals(JsonPrimitive("未知${kind}工具: $name"), response["__ptc_error"])
        }
        for (name in listOf("plan.addCharacterPlan", "plan.addWeaponPlan", "team.save")) {
            val response = bridge.call(name, error = true, write = true)
            response.fields("__ptc_error")
            assertEquals(
                JsonPrimitive("写入被拒绝：用户本次对话未明确要求写入本地数据。请保持只读，改用 gs.ui.emit() 输出交互卡片由用户手动确认写入。"),
                response["__ptc_error"],
            )
        }
    }

    @Test
    fun activeAccountAndTeamReceipts() = runBlocking {
        val fixture = ToolFixture().apply { uid = "100000001" }
        val bridge = fixture.bridge("帮我保存配队")
        bridge.call("account.getActive").fields("logged_in", "uid", "nickname", "server", "adventure_rank")
        val args = """{"members":["神里绫华"]}"""
        bridge.call("team.save", args, write = true).fields("written", "id", "title", "members")
        bridge.call("team.save", args, write = true).fields("written", "id", "title", "duplicate")
        bridge.call("team.listSaved").getValue("teams").jsonArray.single().jsonObject.fields("title", "subtitle", "members", "rotation")
    }

    @Test
    fun validUiUsesOnlyThisBridgesSuccessfulReads() = runBlocking {
        val sources = mutableListOf<Set<GenUiProvenanceSource>>()
        val host = ToolFixture().host
        suspend fun bridge() = host.createBridge(allowWrite = false) { _, record -> sources += record.sources }
        val payload = """{"payload":[
            {"version":"v0.9","createSurface":{"surfaceId":"test","catalogId":"mygenshin://catalog/v1"}},
            {"version":"v0.9","updateComponents":{"surfaceId":"test","components":[{"id":"root","component":"Text","text":"Test"}]}}
        ]}"""
        val first = bridge()
        first.call("account.getActive")
        first.call("calc.characterStats", error = true)
        first.call("ui.validate", payload).fields("valid", "envelope_count", "issues")
        first.call("ui.emit", payload).fields("ok", "emitted_surfaces", "provenance", "inline_embed_hint")
        assertEquals(List(2) { setOf(GenUiProvenanceSource.ACCOUNT_MEASURED) }, sources)
        sources.clear()
        bridge().call("ui.emit", payload)
        assertEquals(List(2) { setOf(GenUiProvenanceSource.MODEL_ASSUMED) }, sources)
    }

    @Test
    fun planCreationAndOverwriteReceipts() = runBlocking {
        val bridge = ToolFixture().bridge("请添加西风剑养成计划")
        val tool = "plan.addWeaponPlan"
        val args = """{"name":"西风剑"}"""
        bridge.call(tool, args, write = true).fields("written", "name", "level", "material_types")
        bridge.call(tool, args, write = true).fields("written", "requires_confirmation", "name", "id", "diff", "hint")
    }

    @Test
    fun concurrentToolsShareSummariesOnlyWithinOneBridge() = runBlocking {
        val calls = ConcurrentLinkedQueue<String>()
        var name = "神里绫华"
        val host = emptyHost(stub { method, _ ->
            calls.add(method)
            when (method) {
                "getCharacterSummaries" -> listOf(CharacterSummaryRow("1", name, null, "SWORD", 5, "", "", "", "", "", "", 0L, true))
                "getWeaponSummaries" -> listOf(WeaponSummaryRow(2, "西风剑", "SWORD", 4, "", "", "", "", true))
                "getArtifactSummaries" -> listOf(ArtifactSummaryRow(3, "冰风迷途的勇士", 5, "冰伤", "暴击", "", "", 0, true))
                else -> error(method)
            }
        })
        val bridge = host.createBridge(GsPtcWritePolicy.authorize("保存配队，并添加养成计划"))
        assertEquals(0, calls.size)
        val query = """{"query":"神里","category":"character"}"""
        List(12) { async(Dispatchers.Default) { bridge.call("wiki.search", query) } }.awaitAll()
        assertEquals(listOf("getCharacterSummaries"), calls.toList())
        name = "神里绫人"
        repeat(2) {
            val result = bridge.call("wiki.search", """{"query":"神里"}""")
            assertEquals(JsonPrimitive("神里绫华"), result.getValue("items").jsonArray.single().jsonObject["name"])
            bridge.call("wiki.search", """{"query":"西风剑"}""")
            val art = bridge.call("wiki.search", """{"query":"冰风","category":"artifact"}""")
            art.getValue("items").jsonArray.single().jsonObject.fields("type", "id", "name", "two_piece", "four_piece")
            bridge.call("wiki.getArtifact", """{"id":"9999"}""")
            bridge.call("calc.weaponStats", """{"name":"未知"}""", error = true)
            bridge.call("plan.addWeaponPlan", """{"name":"未知"}""", error = true, write = true)
            bridge.call("team.save", """{"members":["未知"]}""", error = true, write = true)
            bridge.call("ui.emit", error = true)
        }
        assertEquals(listOf("getCharacterSummaries", "getWeaponSummaries", "getArtifactSummaries"), calls.toList())
        val next = host.createBridge(allowWrite = false).call("wiki.search", query)
        assertEquals(JsonPrimitive("神里绫人"), next.getValue("items").jsonArray.single().jsonObject["name"])
        assertEquals(4, calls.size)
        calls.clear()
        host.loadWikiIndex()
        assertEquals(listOf("getCharacterSummaries", "getWeaponSummaries"), calls.toList())
    }

    @Test
    fun unmatchedNamesAreEscapedInStatusAndErrorResponses() = runBlocking {
        val bridge = ToolFixture().bridge("")
        val args = """{"name":"a\"b\nc"}"""
        val name = "a\"b\nc"
        assertEquals(JsonPrimitive(name), bridge.call("wiki.getCharacter", args)["query"])
        assertEquals(JsonPrimitive("未找到武器: $name"), bridge.call("calc.weaponStats", args, error = true)["__ptc_error"])
    }

    @Test
    fun effectTextStillResolvesOnSummaryMiss() = runBlocking {
        val bridge = emptyHost(stub { method, _ ->
            when (method) {
                "getCharacterSummaries" -> listOf(CharacterSummaryRow("1", "神里绫华", null, "SWORD", 5, "", "", "", "", "", "", 0L, true))
                "getWeaponSummaries" -> listOf(WeaponSummaryRow(2, "西风剑", "SWORD", 4, "", "", "", "", true))
                "getCachedCharacterDetails" -> listOf(CachedStringDetail("1", """{"talents":["效果词"]}"""))
                "getCachedWeaponDetails" -> listOf(CachedIntDetail(2, """{"refinements":["效果词"]}"""))
                else -> error(method)
            }
        }).createBridge(allowWrite = false)
        for ((category, match) in mapOf("character" to "talents_or_constellations", "weapon" to "passive_effect")) {
            val result = bridge.call("wiki.search", """{"query":"效果词","category":"$category"}""")
            assertEquals(JsonPrimitive(match), result.getValue("items").jsonArray.single().jsonObject["matched_in"])
        }
    }
}
