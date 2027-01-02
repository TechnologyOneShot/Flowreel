package com.flowreel.core.network.open

internal object OpenQueries {
    /** Lucene's special characters would turn a user's words into a syntax error (or a different query); they are replaced by spaces. */
    fun clean(text: String?): String =
        (text ?: "").replace(Regex("[\\\\+\\-&|!(){}\\[\\]^\"~*?:/]"), " ").trim().replace(Regex("\\s+"), " ")
            .replace(Regex("\\b(AND|OR|NOT)\\b")) { it.value.lowercase() }   // only CAPITALS are operators; a film called "Night OR Day" is a title

    /**
     * What may be shown from the Internet Archive: videos, that are either under a Creative Commons licence or in one of the
     * public-domain collections, and that are not lending-library items (which cannot be streamed). Then the user's words and the category.
     */
    fun archive(text: String?, category: String?, creator: String? = null, languageClause: String? = null, popularOnly: Boolean = false): String {
        val parts = ArrayList<String>()
        parts += "mediatype:movies"
        parts += "(licenseurl:[* TO *] OR collection:(prelinger OR feature_films OR silent_films OR classic_tv OR classic_cartoons))"
        parts += "-access-restricted-item:true"
        val words = clean(text)
        if (words.isNotEmpty()) parts += "(title:($words) OR subject:($words) OR description:($words) OR creator:($words))"   // not the whole text: that finds noise
        val name = clean(creator)
        if (name.isNotEmpty()) parts += "creator:(\"$name\")"
        OpenCategories.archiveSubjects(category)?.let { parts += it }
        languageClause?.let { parts += it }
        if (popularOnly) parts += "downloads:[20 TO *]"   // a feed of items nobody has ever opened is mostly junk
        return parts.joinToString(" AND ")
    }

    /** A short query to find videos like this one: its first tag, else the first few meaningful words of its title. */
    fun related(tag: String?, title: String): String {
        val fromTag = clean(tag)
        if (fromTag.isNotEmpty()) return fromTag
        val stop = setOf("the", "a", "an", "of", "and", "in", "on", "to", "for", "with", "is", "at", "by")
        return clean(title).split(' ').filter { it.length > 2 && it.lowercase() !in stop }.take(3).joinToString(" ")
    }
}
