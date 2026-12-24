package com.mygenshin.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ElementType(val displayName: String) {
    PYRO("火"),
    HYDRO("水"),
    ANEMO("风"),
    ELECTRO("雷"),
    DENDRO("草"),
    CRYO("冰"),
    GEO("岩"),
}

@Serializable
enum class WeaponType(val displayName: String) {
    SWORD("单手剑"),
    CLAYMORE("双手剑"),
    POLEARM("长柄武器"),
    BOW("弓"),
    CATALYST("法器"),
}

@Serializable
enum class Rarity(val stars: Int) {
    ONE(1),
    TWO(2),
    THREE(3),
    FOUR(4),
    FIVE(5),
}
