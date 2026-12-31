package com.example.data

import java.util.Locale

data class Surah(
    val number: Int,
    val name: String
) {
    val fileName: String
        get() = String.format(Locale.US, "%03d.opus", number)

    val remoteUrl: String
        get() = "${SurahCatalog.BASE_URL}/$fileName"

    fun remoteUrl(reciter: Reciter): String = "${reciter.baseUrl}/$fileName"

    val assetPath: String
        get() = "audio/$fileName"
}

object SurahCatalog {
    const val BASE_URL = "https://pub-9a06ee8370eb429fb7977daa0c1815d4.r2.dev"

    // Exact 114 surah names in order (1 to 114)
    private val SURAH_NAMES = listOf(
        "الفاتحة",
        "البقرة",
        "آل عمران",
        "النساء",
        "المائدة",
        "الأنعام",
        "الأعراف",
        "الأنفال",
        "التوبة",
        "يونس",
        "هود",
        "يوسف",
        "الرعد",
        "إبراهيم",
        "الحجر",
        "النحل",
        "الإسراء",
        "الكهف",
        "مريم",
        "طه",
        "الأنبياء",
        "الحج",
        "المؤمنون",
        "النور",
        "الفرقان",
        "الشعراء",
        "النمل",
        "القصص",
        "العنكبوت",
        "الروم",
        "لقمان",
        "السجدة",
        "الأحزاب",
        "سبأ",
        "فاطر",
        "يس",
        "الصافات",
        "ص",
        "الزمر",
        "غافر",
        "فصلت",
        "الشورى",
        "الزخرف",
        "الدخان",
        "الجاثية",
        "الأحقاف",
        "محمد",
        "الفتح",
        "الحجرات",
        "ق",
        "الذاريات",
        "الطور",
        "النجم",
        "القمر",
        "الرحمن",
        "الواقعة",
        "الحديد",
        "المجادلة",
        "الحشر",
        "الممتحنة",
        "الصف",
        "الجمعة",
        "المنافقون",
        "التغابن",
        "الطلاق",
        "التحريم",
        "الملك",
        "القلم",
        "الحاقة",
        "المعارج",
        "نوح",
        "الجن",
        "المزمل",
        "المدثر",
        "القيامة",
        "الإنسان",
        "المرسلات",
        "النبأ",
        "النازعات",
        "عبس",
        "التكوير",
        "الانفطار",
        "المطففين",
        "الانشقاق",
        "البروج",
        "الطارق",
        "الأعلى",
        "الغاشية",
        "الفجر",
        "البلد",
        "الشمس",
        "الليل",
        "الضحى",
        "الشرح",
        "التين",
        "العلق",
        "القدر",
        "البينة",
        "الزلزلة",
        "العاديات",
        "القارعة",
        "التكاثر",
        "العصر",
        "الهمزة",
        "الفيل",
        "قريش",
        "الماعون",
        "الكوثر",
        "الكافرون",
        "النصر",
        "المسد",
        "الإخلاص",
        "الفلق",
        "الناس"
    )

    val surahs: List<Surah> = SURAH_NAMES.mapIndexed { index, name ->
        Surah(number = index + 1, name = name)
    }

    fun getSurah(number: Int): Surah =
        surahs.getOrElse(number - 1) { surahs.first() }

    fun matchesQuery(surah: Surah, rawQuery: String): Boolean {
        val query = rawQuery.trim()
        if (query.isEmpty()) return true

        val normalizedQueryDigits = normalizeDigits(query)
        val numberStr = surah.number.toString()
        val paddedNumberStr = String.format(Locale.US, "%03d", surah.number)
        if (numberStr.contains(normalizedQueryDigits) || paddedNumberStr.contains(normalizedQueryDigits)) {
            return true
        }

        val normalizedSurahName = normalizeArabicForSearch(surah.name)
        val normalizedQuery = normalizeArabicForSearch(query)
        return normalizedSurahName.contains(normalizedQuery)
    }

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun toArabicDigits(number: Int): String {
        val raw = number.toString()
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            sb.append(('٠'.code + (ch.code - '0'.code)).toChar())
        }
        return sb.toString()
    }

    fun normalizeArabicForSearch(input: String): String {
        return input
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .replace(" ", "")
    }
}
