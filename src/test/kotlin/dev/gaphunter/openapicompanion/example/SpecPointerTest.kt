package dev.gaphunter.openapicompanion.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpecPointerTest {

    @Test
    fun splitsRefsIntoFileAndPointer() {
        assertEquals(SpecPointer.Ref("", "/components/schemas/Pet"), SpecPointer.splitRef("#/components/schemas/Pet"))
        assertEquals(SpecPointer.Ref("schemas/pet.yaml", ""), SpecPointer.splitRef("schemas/pet.yaml"))
        assertEquals(SpecPointer.Ref("common.json", "/Pet"), SpecPointer.splitRef("common.json#/Pet"))
    }

    @Test
    fun decodesPercentEncodingButNotPlus() {
        assertEquals("/components/schemas/Order Item", SpecPointer.splitRef("#/components/schemas/Order%20Item")?.pointer)
        assertEquals("/components/schemas/Größe", SpecPointer.splitRef("#/components/schemas/Gr%C3%B6%C3%9Fe")?.pointer)
        assertEquals("/a+b", SpecPointer.splitRef("#/a+b")?.pointer)
    }

    @Test
    fun refusesWhatItCannotResolve() {
        assertNull("plain-name anchor", SpecPointer.splitRef("#Pet"))
        assertNull("broken percent-encoding", SpecPointer.splitRef("#/a%2"))
        assertNull("broken percent-encoding", SpecPointer.splitRef("#/a%zz"))
    }

    @Test
    fun refusesPercentBytesThatAreNotUtf8() {
        val notUtf8 = mapOf(
            "%FF" to "a byte UTF-8 never uses",
            "%C3" to "a sequence cut short",
            "%C3%28" to "a lead byte without its continuation",
            "%C0%AF" to "an overlong form",
            "%ED%A0%80" to "an encoded surrogate",
            "%F4%90%80%80" to "past U+10FFFF",
        )
        for ((bytes, why) in notUtf8) {
            assertNull(why, SpecPointer.percentDecode("a${bytes}b"))
            assertNull("$why, in a ref", SpecPointer.splitRef("#/a$bytes"))
        }
        assertNull("a lone percent", SpecPointer.percentDecode("100%"))
    }

    @Test
    fun decodesValidUtf8InEitherCase() {
        assertEquals("{", SpecPointer.percentDecode("%7b"))
        assertEquals("{", SpecPointer.percentDecode("%7B"))
        assertEquals("a" + Char(0xF6), SpecPointer.percentDecode("a%c3%b6"))
        assertEquals(String(Character.toChars(0x10FFFF)), SpecPointer.percentDecode("%F4%8F%BF%BF"))
        // A replacement character written as such is text like any other.
        assertEquals("A" + Char(0xFFFD), SpecPointer.percentDecode("%41" + Char(0xFFFD)))
        assertEquals("", SpecPointer.percentDecode(""))
    }

    @Test
    fun resolvesToTheValueThroughObjectsAndArrays() {
        val root = node(mapOf("a" to mapOf("list" to listOf("x", mapOf("b" to 1)))))
        assertEquals("#/a/list/1/b", SpecPointer.resolve(root, "/a/list/1/b")?.anchor)
        assertEquals("#", SpecPointer.resolve(root, "")?.anchor)
        assertNull(SpecPointer.resolve(root, "/a/missing"))
        assertNull(SpecPointer.resolve(root, "/a/list/9"))
    }

    @Test
    fun unescapesSlashBeforeTilde() {
        val root = node(mapOf("a/b" to 1, "~1" to 2))
        assertEquals("#/a/b", SpecPointer.resolve(root, "/a~1b")?.anchor)
        assertEquals("#/~1", SpecPointer.resolve(root, "/~01")?.anchor)
    }
}
