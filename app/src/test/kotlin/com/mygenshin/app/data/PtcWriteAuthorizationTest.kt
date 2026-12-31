package com.mygenshin.app.data

import com.mygenshin.core.database.dao.CharacterSummaryRow
import com.mygenshin.core.database.dao.WeaponSummaryRow
import com.mygenshin.core.database.entity.MaterialEntity
import com.mygenshin.core.database.entity.MiyousheAccountEntity
import com.mygenshin.core.database.entity.SavedTeamPlanEntity
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.WikiWeaponDetail
import com.mygenshin.core.ptc.GsPtcWritePolicy
import com.mygenshin.core.ptc.PtcWriteScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** Fail on unexpected DAO calls, including any network-backed repository calls. */
internal inline fun <reified T> stub(
    crossinline answer: (String, Array<out Any?>) -> Any? = { name, _ -> error("Unexpected $name") },
): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
    answer(method.name.substringBefore('-'), args.orEmpty())
} as T

internal class ToolFixture {
    var uid: String? = null
    val teams = mutableListOf<SavedTeamPlanEntity>()
    var plan: BuildPlan? = null
    private val weapons = listOf("西风剑", "西风猎弓").mapIndexed { index, name ->
        WeaponSummaryRow(index + 1, name, "SWORD", 4, "", "", "", "", false)
    }
    private val characters = listOf("神里绫华", "神里绫人").mapIndexed { index, name ->
        CharacterSummaryRow(index.toString(), name, null, "SWORD", 5, "", "", "", "", "", "", 0L, false)
    }

    val host = GenshinPtcToolHost(
        accountDao = stub { name, _ ->
            check(name == "getActiveAccount")
            uid?.let { MiyousheAccountEntity("account", "", "", it, "", "", "", 1, "[]", true, 0) }
        },
        playerCacheDao = stub(),
        wikiDao = stub { name, _ ->
            when (name) {
                "getWeaponSummaries" -> weapons
                "getCharacterSummaries" -> characters
                "observeMaterials" -> flowOf(emptyList<MaterialEntity>())
                else -> error(name)
            }
        },
        buildPlanDao = stub { name, _ ->
            check(name == "findByTarget")
            plan?.toEntity()
        },
        gachaDao = stub(),
        enkaDao = stub(),
        aiDao = stub { name, args ->
            when (name) {
                "observeSavedTeams" -> flowOf(teams.toList())
                "insertSavedTeam" -> {
                    teams += (args[0] as SavedTeamPlanEntity).copy(id = 9)
                    9L
                }
                else -> error(name)
            }
        },
        wikiRepository = stub { name, _ ->
            check(name == "getWeaponDetail")
            WikiWeaponDetail(weapons.first().toDomain())
        },
        buildPlanRepository = stub { name, args ->
            check(name == "upsertPlan")
            plan = (args[0] as BuildPlan).copy(id = 7)
            7L
        },
        enkaRepository = stub(),
        playerDataRepository = stub(),
    )

    suspend fun bridge(text: String) = host.createBridge(GsPtcWritePolicy.authorize(text))
}

class PtcWriteAuthorizationTest {
    @Test
    fun scopesAndNegations() {
        assertEquals(PtcWriteScope.ALL, GsPtcWritePolicy.authorize("保存配队，并添加养成计划").scope)
        assertEquals(PtcWriteScope.BUILD_PLAN, GsPtcWritePolicy.authorize("修改养成计划，别保存队伍").scope)
        listOf(
            "保存一下", "不要收藏配队", "查看已保存的配队", "如何修改养成计划", "do not save my team",
            "我的配队收藏", "收藏配队有哪些", "保存配队，先别保存", "保存配队，别保存队伍",
            "保存配队行不行？", "把这个角色添加进队伍怎么样？", "修改养成计划好不好",
        ).forEach {
            assertFalse(it, GsPtcWritePolicy.hasExplicitWriteIntent(it))
        }
    }

    @Test
    fun scopeAndAmbiguityAreEnforcedBeforeDetailReads() = runBlocking {
        val fixture = ToolFixture()
        val bridge = fixture.bridge("加入养成计划")
        assertTrue(bridge.invoke("team.save", "{}").isError)
        assertTrue(fixture.bridge("保存配队").invoke("plan.addWeaponPlan", "{}").isError)
        assertTrue(fixture.host.createBridge(allowWrite = true).invoke("team.save", "{}").isError)
        for ((tool, query) in mapOf("plan.addWeaponPlan" to "西风", "plan.addCharacterPlan" to "神里")) {
            assertTrue(bridge.invoke(tool, """{"query":"  "}""").isError)
            val result = bridge.invoke(tool, """{"name":"$query"}""")
            assertTrue(result.isError)
            assertEquals(2, Json.parseToJsonElement(result.jsonResult).jsonObject.getValue("candidates").jsonArray.size)
        }
    }

    @Test
    fun overwriteNeedsBothUserIntentAndBooleanConfirmation() = runBlocking {
        val fixture = ToolFixture()
        val tool = "plan.addWeaponPlan"
        val add = fixture.bridge("请添加西风剑养成计划")
        val edit = fixture.bridge("请修改西风剑养成计划")
        val confirmed = """{"name":"西风剑","to_level":90,"confirm_overwrite":true}"""
        assertFalse(add.invoke(tool, """{"name":"西风剑","to_level":70}""").isError)
        val blocked = Json.parseToJsonElement(add.invoke(tool, confirmed).jsonResult).jsonObject
        assertEquals(JsonPrimitive(true), blocked["requires_confirmation"])
        val diff = blocked.getValue("diff").jsonObject.getValue("to_level").jsonObject
        assertEquals(JsonPrimitive(70), diff["before"])
        assertEquals(JsonPrimitive(90), diff["after"])
        edit.invoke(tool, confirmed.replace("true", "\"true\""))
        edit.invoke(tool, """{"name":"西风剑"}""")
        assertEquals(70, fixture.plan?.targetLevel)
        edit.invoke(tool, confirmed)
        assertEquals(90, fixture.plan?.targetLevel)
    }

    @Test
    fun retryWithReorderedIdsAndNormalizedTitleReusesSavedTeam() = runBlocking {
        val fixture = ToolFixture()
        val bridge = fixture.bridge("帮我保存配队")
        assertTrue(bridge.invoke("team.save", """{"members":["神里"]}""").isError)
        bridge.invoke("team.save", """{"title":"  Team  A ","members":["神里绫华","神里绫人"]}""")
        val retry = fixture.bridge("收藏配队").invoke("team.save", """{"title":"team a","members":[1,0]}""")
        assertEquals(JsonPrimitive(true), Json.parseToJsonElement(retry.jsonResult).jsonObject["duplicate"])
        assertEquals(1, fixture.teams.size)
    }
}
