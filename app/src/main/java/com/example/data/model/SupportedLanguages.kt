package com.example.data.model

data class LanguageOption(
    val code: String,
    val displayNameJa: String,
    val nativeName: String
)

object SupportedLanguages {
    const val AUTO_CODE = "auto"

    val sourceLanguages: List<LanguageOption> = listOf(
        LanguageOption(AUTO_CODE, "自動検出", "Auto"),
        LanguageOption("ja", "日本語", "日本語"),
        LanguageOption("en", "英語", "English"),
        LanguageOption("zh", "中国語", "中文"),
        LanguageOption("ko", "韓国語", "한국어"),
        LanguageOption("es", "スペイン語", "Español"),
        LanguageOption("fr", "フランス語", "Français"),
        LanguageOption("de", "ドイツ語", "Deutsch"),
        LanguageOption("it", "イタリア語", "Italiano"),
        LanguageOption("pt", "ポルトガル語", "Português"),
        LanguageOption("vi", "ベトナム語", "Tiếng Việt"),
        LanguageOption("th", "タイ語", "ไทย"),
        LanguageOption("id", "インドネシア語", "Bahasa Indonesia"),
        LanguageOption("ru", "ロシア語", "Русский")
    )

    val targetLanguages: List<LanguageOption> = listOf(
        LanguageOption("ja", "日本語", "日本語"),
        LanguageOption("en", "英語", "English"),
        LanguageOption("zh-Hans", "中国語（簡体字）", "简体中文"),
        LanguageOption("zh-Hant", "中国語（繁体字）", "繁體中文"),
        LanguageOption("ko", "韓国語", "한국어"),
        LanguageOption("es", "スペイン語", "Español"),
        LanguageOption("fr", "フランス語", "Français"),
        LanguageOption("de", "ドイツ語", "Deutsch"),
        LanguageOption("it", "イタリア語", "Italiano"),
        LanguageOption("pt", "ポルトガル語", "Português"),
        LanguageOption("vi", "ベトナム語", "Tiếng Việt"),
        LanguageOption("th", "タイ語", "ไทย"),
        LanguageOption("id", "インドネシア語", "Bahasa Indonesia"),
        LanguageOption("ru", "ロシア語", "Русский")
    )

    fun sourceLabel(code: String): String =
        sourceLanguages.firstOrNull { it.code == code }?.displayNameJa ?: code

    fun targetLabel(code: String): String =
        targetLanguages.firstOrNull { it.code == code }?.displayNameJa ?: code

    fun targetEnglishPromptName(code: String): String = when (code) {
        "ja" -> "Japanese"
        "en" -> "English"
        "zh-Hans" -> "Simplified Chinese"
        "zh-Hant" -> "Traditional Chinese"
        "ko" -> "Korean"
        "es" -> "Spanish"
        "fr" -> "French"
        "de" -> "German"
        "it" -> "Italian"
        "pt" -> "Portuguese"
        "vi" -> "Vietnamese"
        "th" -> "Thai"
        "id" -> "Indonesian"
        "ru" -> "Russian"
        else -> code
    }
}
