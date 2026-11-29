package ws.pomelo.flash

import java.text.Normalizer

/**
 * Filter matching and choosing which config wins.
 *
 * - Case- and accent-insensitive: "mama" matches "Mamá".
 * - A filter can hold several words separated by commas: "hhh, urgente" matches either.
 * - Empty filter means "any message".
 * - When several configs match, the most specific one wins: the longest matching word;
 *   a config with an empty filter is only the fallback. Ties are broken by filter text,
 *   so the choice is always the same.
 */
object FilterMatcher {

    private val diacritics = "\\p{Mn}+".toRegex()

    fun normalize(s: String): String =
        diacritics.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()

    fun keywords(filter: String): List<String> =
        filter.split(",").map { normalize(it.trim()) }.filter { it.isNotEmpty() }

    /**
     * @param normalizedContent content already passed through [normalize]
     * @return length of the longest matching keyword, 0 for an empty filter (matches anything),
     *         or null if the filter doesn't match
     */
    fun matchScore(filter: String, normalizedContent: String): Int? {
        val words = keywords(filter)
        if (words.isEmpty()) return 0
        return words.filter { normalizedContent.contains(it) }.maxOfOrNull { it.length }
    }

    /** Picks the best-matching item, or null if none match. */
    fun <T> best(items: List<T>, content: String, filterOf: (T) -> String): T? {
        val normalized = normalize(content)
        return items
            .mapNotNull { item -> matchScore(filterOf(item), normalized)?.let { item to it } }
            .sortedWith(compareByDescending<Pair<T, Int>> { it.second }.thenBy { normalize(filterOf(it.first)) })
            .firstOrNull()?.first
    }
}
