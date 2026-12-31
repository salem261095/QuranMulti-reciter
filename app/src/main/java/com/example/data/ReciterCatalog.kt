package com.example.data

data class Reciter(
    val id: String,
    val name: String,
    val baseUrl: String,
    val hasBundledAudio: Boolean
) {
    val isComingSoon: Boolean
        get() = baseUrl == ReciterCatalog.NUFAIS_PLACEHOLDER_URL
}

object ReciterCatalog {
    const val AMER_BASE_URL = SurahCatalog.BASE_URL
    const val NUFAIS_BASE_URL = "https://pub-ad015657eefa4810bde5550bd226b7eb.r2.dev"
    const val NUFAIS_PLACEHOLDER_URL = "NUFAIS_URL"

    val AMER = Reciter(
        id = "amer",
        name = "محمد عامر",
        baseUrl = AMER_BASE_URL,
        hasBundledAudio = true
    )

    val NUFAIS = Reciter(
        id = "nufais",
        name = "أحمد النفيس",
        baseUrl = NUFAIS_BASE_URL,
        hasBundledAudio = false
    )

    val reciters: List<Reciter> = listOf(AMER, NUFAIS)
    val DEFAULT: Reciter = AMER

    fun getReciter(id: String?): Reciter =
        reciters.find { it.id == id } ?: DEFAULT
}
