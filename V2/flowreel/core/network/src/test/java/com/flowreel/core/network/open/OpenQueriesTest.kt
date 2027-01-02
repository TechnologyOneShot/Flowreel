package com.flowreel.core.network.open

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OpenQueriesTest {
    @Test
    fun `special characters of the query language become spaces`() {
        assertThat(OpenQueries.clean("c++ (tutorial) \"intro\": a/b*")).isEqualTo("c tutorial intro a b")
        assertThat(OpenQueries.clean(null)).isEmpty()
        assertThat(OpenQueries.clean(" -- ")).isEmpty()
    }

    @Test
    fun `the archive query always keeps the licence and playability filters`() {
        val q = OpenQueries.archive("night of the living dead", null)
        assertThat(q).startsWith("mediatype:movies AND ")
        assertThat(q).contains("licenseurl:[* TO *]")
        assertThat(q).contains("-access-restricted-item:true")
        assertThat(q).contains("title:(night of the living dead)")
    }

    @Test
    fun `a blank search adds no empty parentheses`() {
        assertThat(OpenQueries.archive("   ", null)).doesNotContain("()")
        assertThat(OpenQueries.archive(null, null)).doesNotContain("()")
    }

    @Test
    fun `a category and a creator narrow the query`() {
        assertThat(OpenQueries.archive(null, "MUSIC")).contains("subject:(music OR concert)")
        assertThat(OpenQueries.archive(null, null, creator = "Blender Foundation")).contains("creator:(\"Blender Foundation\")")
    }

    @Test
    fun `the user's words cannot add clauses or unbalance the query`() {
        val q = OpenQueries.archive("x) OR collection:(secret", null, creator = "a\" OR b:(c")
        assertThat(q.count { it == '(' }).isEqualTo(q.count { it == ')' })
        assertThat(Regex("collection:").findAll(q).count()).isEqualTo(1)       // only our own filter
        assertThat(q).contains("title:(x or collection secret)")                // the words stay inside their own group
        assertThat(q).contains("creator:(\"a or b c\")")
    }

    @Test
    fun `capital operator words in a title are plain words`() {
        assertThat(OpenQueries.clean("Night OR Day AND NOT dark")).isEqualTo("Night or Day and not dark")
        assertThat(OpenQueries.clean("ORDER ANDROID")).isEqualTo("ORDER ANDROID")      // whole words only
    }

    @Test
    fun `the text is searched in title, subject, description and creator, not in the whole text`() {
        val q = OpenQueries.archive("hindi cooking", null)
        assertThat(q).contains("title:(hindi cooking)")
        assertThat(q).contains("subject:(hindi cooking)")
        assertThat(q).contains("description:(hindi cooking)")
    }

    @Test
    fun `a language clause and the popularity floor are added when asked for, and only then`() {
        val plain = OpenQueries.archive(null, null)
        assertThat(plain).doesNotContain("language:")
        assertThat(plain).doesNotContain("downloads:")
        val q = OpenQueries.archive(null, null, languageClause = "language:(Hindi OR hin OR hi)", popularOnly = true)
        assertThat(q).contains("language:(Hindi OR hin OR hi)")
        assertThat(q).contains("downloads:[20 TO *]")
    }

    @Test
    fun `related uses the first tag, else the meaningful words of the title`() {
        assertThat(OpenQueries.related("blender", "Whatever")).isEqualTo("blender")
        assertThat(OpenQueries.related(null, "The Making of a Short Film about Dogs")).isEqualTo("Making Short Film")
        assertThat(OpenQueries.related(null, "")).isEmpty()
    }
}
