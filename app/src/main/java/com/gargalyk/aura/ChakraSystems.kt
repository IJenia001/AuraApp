package com.gargalyk.aura

/**
 * Domain model for the symbolic chakra systems used by AuraApp.
 *
 * Important: these are spiritual / philosophical models selected by the user.
 * They are not medical measurements and are not inferred by the camera.
 */
enum class ChakraScheme {
    CLASSIC_7,
    GARGALYK_0_21
}

enum class ChakraGroup {
    BODY_AND_PERSONAL_EXPERIENCE,
    RELATIONSHIPS_AND_LINEAGE,
    SUBTLE_BEINGS_AND_CIVILIZATIONS,
    UNIVERSAL_AND_COSMIC,
    KARMA
}

data class ChakraCenter(
    val id: Int,
    val name: String,
    val theme: String,
    val group: ChakraGroup,
    /** Optional position in the existing seven-point body overlay. */
    val bodyAnchor: Anchor? = null
)

object ChakraSystems {
    val classic7: List<ChakraCenter> = listOf(
        ChakraCenter(1, "Корневая", "Опора, безопасность, связь с телом",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE, Anchor.ROOT),
        ChakraCenter(2, "Сакральная", "Чувственность и сексуальность",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE, Anchor.SACRAL),
        ChakraCenter(3, "Солнечное сплетение", "Воля и личная сила",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE, Anchor.SOLAR),
        ChakraCenter(4, "Сердечная", "Любовь и отношения",
            ChakraGroup.RELATIONSHIPS_AND_LINEAGE, Anchor.HEART),
        ChakraCenter(5, "Горловая", "Общение и выражение",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE, Anchor.THROAT),
        ChakraCenter(6, "Аджна", "Интуиция и восприятие",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE, Anchor.AJNA),
        ChakraCenter(7, "Коронная", "Духовность и целостность",
            ChakraGroup.UNIVERSAL_AND_COSMIC, Anchor.CROWN)
    )

    /**
     * User-defined system numbered 0 through 21 (22 numbered levels).
     * The descriptions preserve the meanings previously supplied by the author.
     * No physical body coordinates are assigned until the author defines them.
     */
    val gargalyk0to21: List<ChakraCenter> = listOf(
        ChakraCenter(0, "Накопление", "Жадность и накопительство",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE),
        ChakraCenter(1, "Страхи", "Страхи",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE),
        ChakraCenter(2, "Сексуальность", "Сексуальность",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE),
        ChakraCenter(3, "Неудовлетворённость", "Неудовлетворённость",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE),
        ChakraCenter(4, "Любовь", "Любовь",
            ChakraGroup.RELATIONSHIPS_AND_LINEAGE),
        ChakraCenter(5, "Общение", "Коммуникация",
            ChakraGroup.RELATIONSHIPS_AND_LINEAGE),
        ChakraCenter(6, "Интуиция", "Интуиция",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE),
        ChakraCenter(7, "Самость", "Самость и осознание себя",
            ChakraGroup.BODY_AND_PERSONAL_EXPERIENCE),
        ChakraCenter(8, "Животные", "Взаимодействие с животными",
            ChakraGroup.RELATIONSHIPS_AND_LINEAGE),
        ChakraCenter(9, "Общество", "Социализация и общество",
            ChakraGroup.RELATIONSHIPS_AND_LINEAGE),
        ChakraCenter(10, "Род", "Предки, родители и родовая линия",
            ChakraGroup.RELATIONSHIPS_AND_LINEAGE),
        ChakraCenter(11, "Духи", "Духи",
            ChakraGroup.SUBTLE_BEINGS_AND_CIVILIZATIONS),
        ChakraCenter(12, "Ангелы", "Ангелы и архангелы",
            ChakraGroup.SUBTLE_BEINGS_AND_CIVILIZATIONS),
        ChakraCenter(13, "Планетарные боги", "Планетарные боги",
            ChakraGroup.SUBTLE_BEINGS_AND_CIVILIZATIONS),
        ChakraCenter(14, "Внеземные цивилизации", "Внеземные существа",
            ChakraGroup.SUBTLE_BEINGS_AND_CIVILIZATIONS),
        ChakraCenter(15, "Связи цивилизаций", "Отношения между цивилизациями",
            ChakraGroup.SUBTLE_BEINGS_AND_CIVILIZATIONS),
        ChakraCenter(16, "Брахман", "Брахман",
            ChakraGroup.UNIVERSAL_AND_COSMIC),
        ChakraCenter(17, "Вселенские цели", "Вселенские цели",
            ChakraGroup.UNIVERSAL_AND_COSMIC),
        ChakraCenter(18, "Мультивселенная", "Мультивселенная",
            ChakraGroup.UNIVERSAL_AND_COSMIC),
        ChakraCenter(19, "Причина творения", "Причина творения",
            ChakraGroup.UNIVERSAL_AND_COSMIC),
        ChakraCenter(20, "Галактики", "Галактики",
            ChakraGroup.UNIVERSAL_AND_COSMIC),
        ChakraCenter(21, "Карма", "Карма и кармический совет",
            ChakraGroup.KARMA)
    )

    fun get(scheme: ChakraScheme): List<ChakraCenter> = when (scheme) {
        ChakraScheme.CLASSIC_7 -> classic7
        ChakraScheme.GARGALYK_0_21 -> gargalyk0to21
    }

    fun find(scheme: ChakraScheme, id: Int): ChakraCenter? =
        get(scheme).firstOrNull { it.id == id }
}
