package com.yourtime.app.engine

import com.yourtime.app.data.Keyword

object KeywordMatcher {
    private val cache = HashMap<String, Regex>()

    /** Case-insensitive. "Anywhere" is a plain substring test, so GTA matches GTA6 and GTAVI. */
    fun match(text: String, keywords: List<Keyword>): Keyword? {
        if (text.isBlank()) return null
        for (k in keywords) {
            val t = k.text.trim()
            if (t.isEmpty()) continue
            if (k.wholeWord) {
                val re = cache.getOrPut(t.lowercase()) {
                    Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(t) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
                }
                if (re.containsMatchIn(text)) return k
            } else if (text.contains(t, ignoreCase = true)) {
                return k
            }
        }
        return null
    }

    /** Very short keywords match a lot of text by accident. */
    fun isRisky(text: String) = text.trim().length < 3
}
