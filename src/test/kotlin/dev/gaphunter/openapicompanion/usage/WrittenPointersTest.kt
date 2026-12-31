package dev.gaphunter.openapicompanion.usage

import org.junit.Assert.assertEquals
import org.junit.Test

/** The pointers read from a text that writes them with escapes. */
class WrittenPointersTest {

    private val b = 92.toChar().toString() // a backslash

    private fun schemas(text: String) = WrittenPointers.componentsIn(text, "components/schemas")

    @Test
    fun `every escape is undone once`() {
        assertEquals(setOf("#/components/schemas/{Id}"), schemas("'#/components/schemas/%7bId%7D'"))
        assertEquals(setOf("#/components/schemas/Pet"), schemas("\"#$b/components$b/schemas$b/Pet\""))
        assertEquals(setOf("#/components/schemas/Caf" + 0xE9.toChar()), schemas("\"#/components/schemas/Caf${b}u00E9\""))
        assertEquals("%2541 is %41, not A", setOf("#/components/schemas/%41"), schemas("'#/components/schemas/%2541'"))
        assertEquals("a pointer escape stays, as a pointer is written", setOf("#/components/schemas/a~1b"), schemas("'#/components/schemas/a%7E1b'"))
    }

    @Test
    fun `a pointer into a component is that component`() {
        assertEquals(setOf("#/components/schemas/Pet"), schemas("'#/components/schemas/%50et/properties/id'"))
        assertEquals("the section alone", setOf("#/components/schemas/"), schemas("'#/components/%73chemas/'"))
    }

    @Test
    fun `only this section counts, and only from its start`() {
        assertEquals(emptySet<String>(), schemas("'#/components/responses/%50et'"))
        assertEquals(emptySet<String>(), schemas("'#/x/components/schemas/%50et'"))
        assertEquals(setOf("#/definitions/Pet"), WrittenPointers.componentsIn("'#/definitions/%50et'", "definitions"))
    }

    /** A name with a space is read both ways, as `C` and as `C D`: in doubt, both count as used. */
    @Test
    fun `several in one line, quoted or not`() {
        assertEquals(
            setOf("#/components/schemas/A", "#/components/schemas/B", "#/components/schemas/C", "#/components/schemas/C D"),
            schemas("[#/components/schemas/%41, a.yaml#/components/schemas/%42,'#/components/schemas/%43 D']").filter { ',' !in it && ']' !in it }.toSet(),
        )
    }

    @Test
    fun `malformed or cut text finds nothing and doesn't fail`() {
        for (text in listOf("", "#", "%", "#%", "#/components/schemas/%", "#/components/schemas/%4", "#/components/schemas/%ZZ", "#/components/schemas/%FF", "#${b}u12", b, "####%%%%")) {
            assertEquals(text, emptySet<String>(), schemas(text))
        }
    }

    @Test
    fun `a pointer with no escape is read as it is`() {
        assertEquals(setOf("#/components/schemas/Pet"), schemas("'#/components/schemas/Pet'"))
        assertEquals("the escapes of a pointer stay", setOf("#/components/schemas/a~1b"), schemas("#/components/schemas/a~1b/properties"))
        assertEquals(emptySet<String>(), schemas(""))
    }

    @Test
    fun `a pointer is read up to 4096 characters`() {
        val head = "#/components/schemas/%41"
        val longest = "b".repeat(4096 - head.length)
        assertEquals(setOf("#/components/schemas/A$longest"), schemas("'$head$longest'"))
        assertEquals("one more is cut", setOf("#/components/schemas/A$longest"), schemas("'$head${longest}c'"))
        assertEquals("the component of a longer pointer is still found", setOf("#/components/schemas/A"), schemas("'$head/properties/$longest'"))
    }

    /** A line with thousands of `#` and no quote: each one reads to the end of the line. */
    @Test(timeout = 20_000)
    fun `a long line of hashes doesn't take forever`() {
        assertEquals(emptySet<String>(), schemas("#%41".repeat(5_000)))
    }
}
