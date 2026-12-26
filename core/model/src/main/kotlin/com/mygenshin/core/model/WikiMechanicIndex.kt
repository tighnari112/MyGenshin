package com.mygenshin.core.model

data class WikiMechanicMatch(
    val entityType: String,
    val id: String,
    val name: String,
    val matchedTags: List<String>,
    val snippet: String,
    val score: Int,
)

/** Only index gameplay text. Lore, actor names and generic glossary entries aren't kit evidence. */
object WikiMechanicIndex {
    private const val CLAUSE = "[^，。；！？\\n]"
    private const val DEBUFF_TARGET = "(?:(?!提高|提升|增加|增强|并|但)$CLAUSE)"
    private const val ALLY = "(?:队伍中|全队|队友|队员|附近的角色|场上角色|当前场上|其他角色|所有角色)"
    private const val UP = "(?:提高|提升|增加|加成|增强|额外获得)"

    private class Rule(val tag: String, evidence: String = tag, aliases: String = tag) {
        val pattern = Regex(evidence)
        val query = Regex(listOf(tag, aliases, evidence).distinct().joinToString("|"))
    }

    private fun buff(tag: String, stat: String, aliases: String) = Rule(
        tag,
        "$tag|$ALLY$CLAUSE{0,24}$stat$CLAUSE{0,6}$UP|$UP$CLAUSE{0,12}$ALLY$CLAUSE{0,16}$stat|" +
            "$ALLY$CLAUSE{0,16}获得$CLAUSE{0,10}$stat",
        aliases,
    )

    private fun offField(element: Char): Rule {
        val tag = "后台挂$element"
        val hit = "(?:${element}元素(?:范围)?伤害(?!加成|提高|提升)|${element}元素附着|施加${element}元素|挂$element)"
        val trigger = "(?:后台|离场后|不在场上|协同攻击|脱手|剑雨|每隔[0-9.]+秒|持续施加)"
        return Rule(
            tag,
            "$tag|持续施加${element}元素|$trigger[^。；]{0,40}$hit|$hit[^。；]{0,24}(?:协同攻击|离场后仍|后台生效)",
            "挂$element|持续${element}附着|后台${element}元素",
        )
    }

    private val rules = listOf(
        Rule("减抗", "减抗|降抗|(?<!打断)抗性(?:将|会|进一步)?(?:降低|下降|减少)|" +
            "(?:降低|削减|减少)$DEBUFF_TARGET{0,18}(?<!打断)抗性", "抗性削减"),
        Rule("减防", "减防|降防|防御力?(?:降低|下降|减少)|(?:降低|削减|减少)$DEBUFF_TARGET{0,16}防御力?"),
        Rule("抗打断", "抗打断(?!能力降低)|霸体|不易被打断|免疫打断|抵抗打断|打断抗性"),
        Rule("护盾", "护盾|生成盾牌|提供盾牌", "盾辅|套盾|盾量"),
        Rule("治疗", "治疗|回血|回复生命|恢复生命|(?:回复|恢复)$CLAUSE{1,15}生命值(?!上限)|生命值回复", "奶妈|奶量|加血|回血"),
        Rule("聚怪", "聚怪|(?:牵引|吸引|吸附|拉拢)$CLAUSE{0,12}(?:敌人|敌方|目标|怪物)|" +
            "(?:敌人|怪物)$CLAUSE{0,8}(?:牵引|吸附|聚集)", "吸怪|牵引|聚拢"),
        *"水火冰雷草".map(::offField).toTypedArray(),
        Rule("增伤", "增伤|伤害加成|(?<!受到的)伤害(?:提高|提升|增加)|(?:提高|提升|增加)$CLAUSE{0,16}造成的伤害", "伤害增幅"),
        Rule("充能", "(?:恢复|回复|获得)$CLAUSE{0,12}元素能量|回能|充能效率", "充电宝|能量回复"),
        Rule("攻速", "攻速|攻击速度"),
        buff("精通拐", "元素精通", "精通辅助|加精通|精通加成"),
        buff("暴击拐", "暴击(?:率|伤害)", "双暴拐|暴伤拐|加暴击|暴击率加成"),
        buff("攻击拐", "攻击力", "加攻(?!速)|攻击力拐|攻击力加成"),
        buff("生命拐", "生命值上限", "加生命上限|生命值拐|生命上限加成"),
        Rule("下落攻击", aliases = "下落伤害|下落重击"),
        Rule("重击", "(?<!下落)重击", "蓄力攻击"),
        Rule("星扩散"), Rule("星超导"), Rule("月感电"),
        Rule("绽放", "绽放|草原核"), Rule("激化"),
        Rule("蒸发"), Rule("融化"), Rule("冻结", "冻结|冰冻"),
    )
    val suggestedMechanicTags: List<String> = rules.map { it.tag }

    fun isMechanicQuery(query: String): Boolean = rules.any { it.query.containsMatchIn(query) }

    fun extractCharacterTags(detail: WikiCharacterDetail): List<String> = tags(characterText(detail))
    fun extractWeaponTags(detail: WikiWeaponDetail): List<String> = tags(weaponText(detail))
    fun extractArtifactTags(artifact: WikiArtifact): List<String> = tags(artifactText(artifact))

    private fun characterText(detail: WikiCharacterDetail) = buildList {
        detail.talents.forEach { add(it.description) }
        detail.constellations.forEach { add(it.description) }
    }

    private fun weaponText(detail: WikiWeaponDetail) = detail.refinements.map { it.description }
    private fun artifactText(artifact: WikiArtifact) = listOf(artifact.twoPieceBonus, artifact.fourPieceBonus)

    private fun clean(lines: List<String>) =
        lines.distinct().map(GenshinTextFormatter::cleanDescription).filter(String::isNotBlank)

    private fun tags(lines: List<String>): List<String> {
        val text = clean(lines)
        return rules.filter { text.any(it.pattern::containsMatchIn) }.map { it.tag }
    }

    private data class Entity(val type: String, val id: String, val name: String)
    private data class Evidence(val snippet: String, val literal: Boolean)

    fun searchMechanics(
        query: String,
        characterDetails: List<WikiCharacterDetail>,
        weaponDetails: List<WikiWeaponDetail>,
        artifacts: List<WikiArtifact>,
        limit: Int = 15,
    ): List<WikiMechanicMatch> {
        if (limit <= 0 || query.isBlank()) return emptyList()
        val requested = rules.filter { it.query.containsMatchIn(query) }
        if (requested.isEmpty()) return emptyList()

        // Build only the requested posting lists. Repeated refinements never inflate a score.
        val postings = requested.associateWith { linkedMapOf<Entity, Evidence>() }
        fun index(entity: Entity, lines: List<String>) {
            val text = clean(lines)
            for ((rule, hits) in postings) {
                for (line in text) {
                    val match = rule.pattern.find(line) ?: continue
                    val start = (match.range.first - 24).coerceAtLeast(0)
                    val snippet = line.substring(start, minOf(line.length, start + 112))
                    hits[entity] = Evidence(snippet, match.value == rule.tag)
                    break
                }
            }
        }
        characterDetails.forEach { index(Entity("character", it.summary.id, it.summary.name), characterText(it)) }
        weaponDetails.forEach { index(Entity("weapon", it.summary.id.toString(), it.summary.name), weaponText(it)) }
        artifacts.forEach { index(Entity("artifact", it.id.toString(), it.name), artifactText(it)) }

        val grouped = linkedMapOf<Entity, MutableMap<String, Evidence>>()
        for ((rule, hits) in postings) {
            for ((entity, hit) in hits) grouped.getOrPut(entity) { linkedMapOf() }[rule.tag] = hit
        }
        return grouped.map { (entity, hits) ->
            val best = hits.values.firstOrNull { it.literal } ?: hits.values.first()
            WikiMechanicMatch(
                entity.type, entity.id, entity.name, hits.keys.toList(), best.snippet,
                score = hits.size * 100 + hits.values.count { it.literal },
            )
        }.sortedWith(compareByDescending<WikiMechanicMatch> { it.score }.thenBy { it.entityType }.thenBy { it.id })
            .take(limit)
    }
}
