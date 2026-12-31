package com.mygenshin.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Supports importing both UIGF v4.x (`hk4e` array) and legacy UIGF v2.x/v3.0 (`info.uid` + `list`),
 * exporting canonical UIGF v4.0 JSON, and calculating accurate per-banner pity & 50/50 analytics.
 */
object UigfGachaParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    private val STANDARD_FIVE_STAR_NAMES = setOf(
        "迪卢克", "Diluc",
        "琴", "Jean",
        "莫娜", "Mona",
        "七七", "Qiqi",
        "刻晴", "Keqing",
        "提纳里", "Tighnari",
        "迪希雅", "Dehya",
        "梦见月瑞希", "Yumemizuki Mizuki",
    )

    fun parseImport(rawJson: String): List<UigfImportBatch> {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val hk4eArr = root["hk4e"] as? JsonArray
        if (hk4eArr != null) {
            val groupedByUid = LinkedHashMap<String, MutableList<JsonObject>>()
            for (el in hk4eArr) {
                val block = el as? JsonObject ?: continue
                val uid = block.str("uid")
                val list = block["list"] as? JsonArray ?: continue
                if (uid.isBlank()) continue
                val bucket = groupedByUid.getOrPut(uid) { mutableListOf() }
                for (item in list) {
                    val obj = item as? JsonObject ?: continue
                    bucket += obj
                }
            }
            return groupedByUid.mapNotNull { (uid, items) ->
                val records = parseRecordObjects(uid, items)
                if (records.isEmpty()) null else UigfImportBatch(uid = uid, records = records)
            }
        }

        // Fallback: legacy UIGF v2.x / v3.0
        val info = root["info"] as? JsonObject
        val uid = info?.str("uid").orEmpty().ifBlank { root.str("uid") }
        val list = root["list"] as? JsonArray ?: return emptyList()
        val resolvedUid = uid.ifBlank {
            list.firstOrNull()?.let { (it as? JsonObject)?.str("uid") }.orEmpty()
        }
        if (resolvedUid.isBlank()) return emptyList()
        val records = parseRecordArray(resolvedUid, list)
        return if (records.isEmpty()) emptyList() else listOf(UigfImportBatch(resolvedUid, records))
    }

    fun exportUigfV4(
        uid: String,
        records: List<GachaRecord>,
        appVersion: String = "1.0.0",
        timestampSeconds: Long = System.currentTimeMillis() / 1000L,
    ): String {
        val sorted = records.sortedWith(
            compareBy<GachaRecord> { it.time }
                .thenBy { it.id.toLongOrNull() ?: 0L }
                .thenBy { it.id },
        )
        val root = buildJsonObject {
            put(
                "info",
                buildJsonObject {
                    put("export_timestamp", timestampSeconds)
                    put("export_app", "MyGenshin")
                    put("export_app_version", appVersion)
                    put("version", "v4.0")
                },
            )
            put(
                "hk4e",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("uid", uid)
                            put("timezone", 8)
                            put("lang", "zh-cn")
                            put(
                                "list",
                                buildJsonArray {
                                    for (r in sorted) {
                                        add(
                                            buildJsonObject {
                                                put("id", r.id)
                                                put("gacha_type", r.gachaType)
                                                put("uigf_gacha_type", r.uigfGachaType)
                                                put("item_id", r.itemId)
                                                put("count", "1")
                                                put("time", r.time)
                                                put("name", r.name)
                                                put("item_type", r.itemType)
                                                put("rank_type", r.rankType.toString())
                                            },
                                        )
                                    }
                                },
                            )
                        },
                    )
                },
            )
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    fun analyze(uid: String, records: List<GachaRecord>): GachaAccountSummary {
        val byPool = records.groupBy { GachaPoolType.fromUigfCode(it.uigfGachaType) }
        val poolOrder = listOf(
            GachaPoolType.CHARACTER_EVENT,
            GachaPoolType.WEAPON_EVENT,
            GachaPoolType.PERMANENT,
            GachaPoolType.CHRONICLED,
            GachaPoolType.NOVICE,
        )
        val poolStats = poolOrder.mapNotNull { pool ->
            val list = byPool[pool].orEmpty()
            if (list.isEmpty() && pool != GachaPoolType.CHARACTER_EVENT && pool != GachaPoolType.WEAPON_EVENT && pool != GachaPoolType.PERMANENT) {
                return@mapNotNull null
            }
            analyzePool(pool, list)
        }
        return GachaAccountSummary(
            uid = uid,
            totalPulls = records.size,
            totalFiveStars = records.count { it.rankType == 5 },
            pools = poolStats,
        )
    }

    private fun analyzePool(pool: GachaPoolType, records: List<GachaRecord>): GachaPoolStats {
        // Chronological order (oldest -> newest) for accurate pity counting
        val chronological = records.sortedWith(
            compareBy<GachaRecord> { it.time }
                .thenBy { it.id.toLongOrNull() ?: 0L }
                .thenBy { it.id },
        )

        var pity5 = 0
        var pity4 = 0
        var fourStars = 0
        var isGuaranteedNext = false
        var fiftyFiftyAttempts = 0
        var fiftyFiftyWins = 0
        val fiveStarList = mutableListOf<FiveStarPullSummary>()

        for (r in chronological) {
            pity5++
            pity4++
            when (r.rankType) {
                5 -> {
                    val isStandard = pool == GachaPoolType.CHARACTER_EVENT && r.name in STANDARD_FIVE_STAR_NAMES
                    var markedLoss = false
                    if (pool == GachaPoolType.CHARACTER_EVENT) {
                        if (!isGuaranteedNext) {
                            fiftyFiftyAttempts++
                            if (isStandard) {
                                markedLoss = true
                                isGuaranteedNext = true
                            } else {
                                fiftyFiftyWins++
                            }
                        } else {
                            isGuaranteedNext = false
                        }
                    }
                    fiveStarList += FiveStarPullSummary(
                        record = r,
                        pityUsed = pity5,
                        isStandardLoss = markedLoss,
                    )
                    pity5 = 0
                    pity4 = 0
                }
                4 -> {
                    fourStars++
                    pity4 = 0
                }
            }
        }

        val avgPity = if (fiveStarList.isEmpty()) {
            0.0
        } else {
            fiveStarList.sumOf { it.pityUsed }.toDouble() / fiveStarList.size.toDouble()
        }
        val winRate = if (pool == GachaPoolType.CHARACTER_EVENT && fiftyFiftyAttempts > 0) {
            fiftyFiftyWins.toDouble() / fiftyFiftyAttempts.toDouble()
        } else {
            null
        }

        return GachaPoolStats(
            pool = pool,
            totalPulls = chronological.size,
            currentFiveStarPity = pity5,
            currentFourStarPity = pity4,
            fiveStarCount = fiveStarList.size,
            fourStarCount = fourStars,
            averageFiveStarPity = avgPity,
            fiftyFiftyWinRate = winRate,
            fiveStarHistory = fiveStarList.reversed(),
        )
    }

    private fun parseRecordArray(uid: String, arr: JsonArray): List<GachaRecord> =
        parseRecordObjects(uid, arr.mapNotNull { it as? JsonObject })

    private fun parseRecordObjects(uid: String, objects: List<JsonObject>): List<GachaRecord> {
        val fallbackSignatureCounts = HashMap<String, Int>()
        return objects.mapNotNull { obj ->
            val rawUigfType = obj.str("uigf_gacha_type")
            val gachaType = obj.str("gacha_type").ifBlank { rawUigfType.ifBlank { "301" } }
            val uigfType = rawUigfType.ifBlank {
                if (gachaType == "400") "301" else gachaType
            }
            val time = obj.str("time")
            val name = obj.str("name")
            if (name.isBlank()) return@mapNotNull null
            val itemId = obj.str("item_id")
            val rank = (
                obj.str("rank_type").toIntOrNull()
                    ?: (obj["rank_type"] as? JsonPrimitive)?.intOrNull
                    ?: 3
                ).coerceIn(3, 5)
            val id = obj.str("id").ifBlank {
                // Deterministic content-based fallback ID immune to list reordering across re-imports
                val baseSig = "$uid|$uigfType|$time|$itemId|$name|$rank"
                val seq = fallbackSignatureCounts.getOrDefault(baseSig, 0) + 1
                fallbackSignatureCounts[baseSig] = seq
                val hash = baseSig.hashCode().toUInt().toString(16)
                "uigf_${uid}_${hash}_$seq"
            }
            GachaRecord(
                id = id,
                uid = uid,
                gachaType = gachaType,
                uigfGachaType = uigfType,
                itemId = itemId,
                name = name,
                itemType = obj.str("item_type").ifBlank { "角色" },
                rankType = rank,
                time = time,
            )
        }
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content?.trim().orEmpty()
}
