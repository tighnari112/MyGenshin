package com.mygenshin.core.genui

import com.mygenshin.core.genui.showcase.GenUiShowcasePresets
import com.mygenshin.core.model.GenUiProvenanceRecord
import com.mygenshin.core.model.GenUiProvenanceSource
import com.mygenshin.core.model.GenUiProvenanceSource.ACCOUNT_MEASURED
import com.mygenshin.core.model.GenUiProvenanceSource.COMMUNITY_REFERENCE
import com.mygenshin.core.model.GenUiProvenanceSource.DETERMINISTIC_COMPUTED
import com.mygenshin.core.model.GenUiProvenanceSource.MODEL_ASSUMED
import com.mygenshin.core.model.GenUiProvenanceSource.PUBLIC_WIKI
import com.mygenshin.core.model.GenUiProvenanceSource.REAL_DB_DATA
import com.mygenshin.core.model.classifyToolProvenance
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenUiProvenanceTest {
    private fun record(vararg sources: GenUiProvenanceSource) = GenUiProvenanceRecord(sources.toSet())

    @Test
    fun accountLabelsPrioritizeAssumptionsAndRequireHostEvidence() {
        val account = record(ACCOUNT_MEASURED)
        assertTrue(account.hasVerifiedAccountData)
        assertFalse(account.hasPublicReference)
        assertEquals("账号实测数据", account.displayLabel)
        val computed = account.mergeWith(record(DETERMINISTIC_COMPUTED))
        assertEquals("账号实测 · 沙盒试算", computed.displayLabel)
        assertEquals("账号实测（含假设参数）", computed.mergeWith(record(MODEL_ASSUMED)).displayLabel)
        val untrusted = account.copy(recordedByHost = false)
        assertFalse(untrusted.hasVerifiedAccountData)
        assertEquals("模型估算", untrusted.displayLabel)
    }

    @Test
    fun publicSourcesNeverImplyAccountMeasurements() {
        assertEquals("公开图鉴资料", record(PUBLIC_WIKI).displayLabel)
        assertEquals("社区参考（待核验）", record(COMMUNITY_REFERENCE).displayLabel)
        for (source in listOf(PUBLIC_WIKI, COMMUNITY_REFERENCE)) {
            val result = record(source, DETERMINISTIC_COMPUTED)
            assertFalse(result.hasVerifiedAccountData)
            assertTrue(result.hasPublicReference)
            assertEquals("图鉴资料 · 沙盒试算", result.displayLabel)
            assertEquals(result, Json.decodeFromString<GenUiProvenanceRecord>(Json.encodeToString(result)))
        }
    }

    @Test
    fun persistedLegacyRecordsKeepTheirLabelsWithoutInferringAccountData() {
        val local = Json.decodeFromString<GenUiProvenanceRecord>("""{"sources":["REAL_DB_DATA"]}""")
        assertFalse(local.hasVerifiedAccountData)
        assertEquals("本地真实数据", local.displayLabel)
        val computed = Json.decodeFromString<GenUiProvenanceRecord>(
            """{"sources":["REAL_DB_DATA","DETERMINISTIC_COMPUTED"],"verifiedEntities":["香菱"]}""",
        )
        assertEquals("真实数据 · 沙盒试算", computed.displayLabel)
        assertEquals(listOf("香菱"), computed.verifiedEntities)
        val assumed = Json.decodeFromString<GenUiProvenanceRecord>("""{"sources":["MODEL_ASSUMED"]}""")
        assertEquals("模型估算", assumed.displayLabel)
    }

    @Test
    fun successfulReadsMapBySource() {
        for (tool in listOf("account.getActive", "box.getEnkaCharacter", "chronicle.getAbyss", "gacha.getStats")) {
            assertEquals(ACCOUNT_MEASURED, classifyToolProvenance(tool))
        }
        assertEquals(PUBLIC_WIKI, classifyToolProvenance("wiki.getObcEntry"))
        assertEquals(COMMUNITY_REFERENCE, classifyToolProvenance("community.getPost"))
        assertEquals(DETERMINISTIC_COMPUTED, classifyToolProvenance("calc.damageExpectation"))
        assertEquals(REAL_DB_DATA, classifyToolProvenance("plan.list"))
        assertEquals(REAL_DB_DATA, classifyToolProvenance("team.listSaved"))
        for (tool in listOf("ui.emit", "team.save", "plan.addCharacterPlan", "unknown")) {
            assertNull(classifyToolProvenance(tool))
        }
    }

    @Test
    fun showcaseBuildsAreIllustrative() {
        GenUiShowcasePresets.all().forEach {
            assertTrue(MODEL_ASSUMED in it.surface.provenance.sources)
            assertFalse(it.surface.provenance.hasVerifiedAccountData)
        }
    }
}
