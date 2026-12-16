package app.birchos.tv.data
import java.util.Locale
object AudioLanguages {
    private val aliases = mapOf("english" to "en", "eng" to "en", "hindi" to "hi", "hin" to "hi", "spanish" to "es", "spa" to "es", "esp" to "es", "japanese" to "ja", "jpn" to "ja", "jp" to "ja", "french" to "fr", "fra" to "fr", "fre" to "fr", "german" to "de", "deu" to "de", "ger" to "de", "italian" to "it", "ita" to "it", "portuguese" to "pt", "por" to "pt", "tamil" to "ta", "tam" to "ta", "telugu" to "te", "tel" to "te", "korean" to "ko", "kor" to "ko", "chinese" to "zh", "zho" to "zh", "chi" to "zh", "arabic" to "ar", "ara" to "ar", "russian" to "ru", "rus" to "ru")
    private val iso = Locale.getISOLanguages().toSet()
    private val iso3 = iso.mapNotNull { runCatching { Locale.forLanguageTag(it).isO3Language }.getOrNull() }.toSet()
    fun normalize(value: String): String {
        val v = value.trim().lowercase(Locale.US).replace('_', '-')
        if (v in setOf("", "und", "unknown", "multi", "multiple", "null")) return ""
        return aliases[v] ?: v.takeIf { Regex("[a-z]{2,3}(-[a-z0-9]{2,8})*").matches(it) && (it.substringBefore('-') in iso || it.substringBefore('-') in iso3) }.orEmpty()
    }
    fun advertised(vararg values: String): List<String> = values.flatMap { value ->
        val direct = normalize(value)
        if (direct.isNotBlank()) listOf(direct) else value.lowercase(Locale.US).split(Regex("[^a-z0-9-]+"))
            .mapNotNull { aliases[it] ?: if (value.trim().startsWith("[") || value.contains('+') || value.contains('/')) normalize(it).takeIf { tag -> tag.isNotBlank() } else null }
    }.distinct()
    fun preferredSource(indices: List<Int>, current: Int): Int? = indices.firstOrNull { it == current } ?: indices.firstOrNull()
    fun display(tag: String): String = Locale.forLanguageTag(tag).getDisplayName(Locale.ENGLISH).ifBlank { tag }
    fun playlistLanguages(text: String): List<String> = text.lineSequence()
        .filter { it.startsWith("#EXT-X-MEDIA:") && Regex("(?:[:,])TYPE=AUDIO(?:,|$)").containsMatchIn(it) }
        .flatMap { line ->
            val attrs = Regex("([A-Z-]+)=(\"[^\"]*\"|[^,]*)").findAll(line).associate { it.groupValues[1] to it.groupValues[2].trim('"') }
            advertised(attrs["LANGUAGE"].orEmpty(), attrs["NAME"].orEmpty()).asSequence()
        }.distinct().toList()
    fun choices(sources: List<List<String>>): Map<String, List<Int>> {
        val result = linkedMapOf<String, MutableList<Int>>()
        sources.forEachIndexed { index, langs -> langs.map(::normalize).filter { it.isNotBlank() }.distinct().forEach {
            result.getOrPut(it) { mutableListOf() }.add(index)
        } }
        return result
    }
}
