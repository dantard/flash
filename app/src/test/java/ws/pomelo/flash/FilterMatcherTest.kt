package ws.pomelo.flash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FilterMatcherTest {

    private fun pick(filters: List<String>, content: String) = FilterMatcher.best(filters, content) { it }

    @Test
    fun accentAndCaseInsensitive() {
        assertEquals("mama", pick(listOf("mama"), "Hola MAMÁ"))
        assertEquals("mamá", pick(listOf("mamá"), "hola mama"))
        assertEquals("canción", pick(listOf("canción"), "Nueva CANCION"))
    }

    @Test
    fun severalWords() {
        assertEquals("hhh, urgente", pick(listOf("hhh, urgente"), "es URGENTE"))
        assertEquals("hhh, urgente", pick(listOf("hhh, urgente"), "hhh"))
        assertNull(pick(listOf("hhh, urgente"), "nada"))
    }

    @Test
    fun emptyFilterIsOnlyTheFallback() {
        assertEquals("xxx", pick(listOf("", "xxx"), "xxx"))
        assertEquals("", pick(listOf("", "xxx"), "something else"))
    }

    @Test
    fun longestMatchWins() {
        assertEquals("urgent call", pick(listOf("urgent", "urgent call"), "an urgent call now"))
        assertEquals("urgent call", pick(listOf("urgent call", "urgent"), "an urgent call now"))
    }

    @Test
    fun tieIsDeterministic() {
        val content = "hhh and xxx"
        assertEquals("hhh", pick(listOf("xxx", "hhh"), content))
        assertEquals("hhh", pick(listOf("hhh", "xxx"), content))
    }

    @Test
    fun noMatch() {
        assertNull(pick(listOf("xxx", "hhh"), "hello"))
        assertNull(pick(emptyList(), "hello"))
    }

    @Test
    fun blankWordsIgnored() {
        assertEquals(listOf("a", "b"), FilterMatcher.keywords(" a, ,b ,"))
    }
}
