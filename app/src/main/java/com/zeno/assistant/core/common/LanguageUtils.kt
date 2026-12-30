package com.zeno.assistant.core.common

object LanguageUtils {
    private val malayalamUnicodeRegex = Regex("[\\u0D00-\\u0D7F]")

    private val manglishKeywords = setOf(
        "thurakku", "aakku", "vekku", "kootu", "kurakku", "nirthu",
        "vilikku", "ayachu", "ayakkuka", "cheyyu", "cheyyan", "entha",
        "evide", "eppo", "eppol", "ormikku", "ormippikku", "parayu",
        "ningal", "ente", "amma", "acha", "appa", "cheta", "chechi",
        "samayam", "chuttum", "vazhi", "vilicholu", "offakku", "onakku"
    )

    fun hasMalayalamScript(text: String): Boolean = malayalamUnicodeRegex.containsMatchIn(text)

    fun detectLanguageTag(text: String, preferred: LanguageMode): String {
        if (preferred == LanguageMode.ML_IN) return "ml-IN"
        if (preferred == LanguageMode.EN_IN) return "en-IN"
        return if (hasMalayalamScript(text)) "ml-IN" else "en-IN"
    }

    fun isLikelyManglish(text: String): Boolean {
        val tokens = text.lowercase().split(Regex("[^a-z]+"))
        return tokens.any { it in manglishKeywords }
    }
}
