package dev.gaphunter.openapicompanion.fixes

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/** The comparison that decides whether a fix may edit the file: any difference other than the component stops it. */
class SpecOutlineTest : BasePlatformTestCase() {

    private val path = listOf("components", "schemas", "B")
    private val without = "components:\n  schemas:\n    A: &a !!map\n      type: object # note\n      size: 1\n      list: [1, 2]\n---\nx: 1\n"
    private val with = without.replace("---", "    B:\n      type: string\n---")

    private fun outline(text: String): SpecOutline {
        val file = myFixture.configureByText("a.yaml", "x: 1\n")
        return SpecOutline.of(text, file)!!
    }

    fun `test the component and nothing else`() {
        assertTrue(outline(without).gainsOnly(path, outline(with)))
        assertTrue(outline(with).losesOnly(path, 0, 0, outline(without)))
        assertTrue("another layout", outline(without).gainsOnly(path, outline(with.replace("list: [1, 2]", "list:\n        - 1\n        - 2"))))
    }

    fun `test any other difference`() {
        val changes = mapOf(
            "a value" to ("size: 1" to "size: 2"),
            "a text instead of a number" to ("size: 1" to "size: '1'"),
            "the order" to ("list: [1, 2]" to "list: [2, 1]"),
            "an item" to ("list: [1, 2]" to "list: [1]"),
            "a key" to ("size:" to "Size:"),
            "a comment" to (" # note" to ""),
            "an anchor" to ("&a " to ""),
            "a tag" to ("!!map" to ""),
            "another document" to ("x: 1" to "x: 2"),
            "a document less" to ("---\nx: 1\n" to ""),
        )
        for ((what, change) in changes) {
            val (old, new) = change
            assertEquals(what, 1, with.split(old).size - 1)
            assertFalse("gains, $what", outline(without).gainsOnly(path, outline(with.replace(old, new))))
            assertFalse("loses, $what", outline(with).losesOnly(path, 0, 0, outline(without.replace(old, new))))
        }
    }

    fun `test the component must really come or go`() {
        assertFalse(outline(without).gainsOnly(path, outline(without)))
        assertFalse("it was there", outline(with).gainsOnly(path, outline(with)))
        assertFalse(outline(with).losesOnly(path, 0, 0, outline(with)))
        assertFalse("it wasn't there", outline(without).losesOnly(path, 0, 0, outline(without)))
    }

    /** Only what is written inside the component goes with it. */
    fun `test a comment inside the component`() {
        val commented = with.replace("type: string", "type: string # B's")
        val from = commented.indexOf("    B:")
        val to = commented.indexOf("---")
        assertTrue(outline(commented).losesOnly(path, from, to, outline(without)))
        assertFalse("outside", outline(commented).losesOnly(path, from, from + 1, outline(without)))
    }

    fun `test a file that can't be compared`() {
        val file = myFixture.configureByText("a.json", "{}")
        assertNull("a syntax error", SpecOutline.of("{\"a\": }", file))
        assertNull("another format", SpecOutline.of(myFixture.configureByText("a.txt", "a: 1")))
    }
}
