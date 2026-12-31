package dev.gaphunter.openapicompanion.fixes

import dev.gaphunter.openapicompanion.detection.OpenApiDetector.SpecVersion.OPENAPI_3
import dev.gaphunter.openapicompanion.detection.OpenApiDetector.SpecVersion.SWAGGER_2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which refs name a component that can be created, with the limits of what a name can be, and how a name is written. */
class MissingComponentTest {

    private fun name(ref: String, version: dev.gaphunter.openapicompanion.detection.OpenApiDetector.SpecVersion = OPENAPI_3) =
        MissingComponent.of(ref, version)?.name

    @Test
    fun `a name is as long as 200 characters and no longer`() {
        val ref = "#/components/schemas/"
        assertEquals("a", name(ref + "a"))
        assertNotNull(name(ref + "a".repeat(200)))
        assertNull(name(ref + "a".repeat(201)))
        assertNull("empty", name(ref))
    }

    @Test
    fun `OpenAPI 3 allows letters, digits, dot, hyphen and underscore`() {
        assertEquals("a.B-c_9", name("#/components/schemas/a.B-c_9"))
        for (bad in listOf("a b", "a+b", "a~1b", "a~0b", "%C3%A9", "a:b", "{a}", "\$ref", "a%00")) assertNull(bad, name("#/components/schemas/$bad"))
    }

    @Test
    fun `Swagger 2 allows any name that fits on one line`() {
        assertEquals("a/b~c d", name("#/definitions/a~1b~0c%20d", SWAGGER_2))
        assertEquals("a slash as an escape is still a separator", null, name("#/definitions/a%2Fb", SWAGGER_2))
        for (bad in listOf("%20", "%20a", "a%20", "a%0Ab", "a%09b", "a%00", "%E2%80%A8", "%E2%80%8B", "%EF%BB%BFa", "%F0%9F%98%80", "%24ref", "%3C%3C")) {
            assertNull(bad, name("#/definitions/$bad", SWAGGER_2))
        }
    }

    @Test
    fun `only a pointer to exactly one component counts`() {
        for (bad in listOf("", "#", "#/", "#Pet", "/components/schemas/Pet", "a.yaml#/components/schemas/Pet", "#/components", "#/components/schemas", "#/components/schemas/a/b", "#/schemas/Pet", "#/components/pathItems/Pet", "#/components/mediaTypes/Pet", "#/components/securitySchemes/Pet", "#/components/schemas/%Z")) {
            assertNull(bad, name(bad))
        }
        assertNull("3.x section in 2.0", name("#/components/schemas/Pet", SWAGGER_2))
        assertNull("2.0 section in 3.x", name("#/definitions/Pet", OPENAPI_3))
        assertNull("2.0 securityDefinitions", name("#/securityDefinitions/Pet", SWAGGER_2))
    }

    @Test
    fun `a YAML text is quoted unless every version reads it as a text`() {
        for (plain in listOf("Pet", "_a", "a.b-c", "application/json", "TODO")) assertEquals(plain, EntryText.yamlText(plain))
        for (quoted in listOf("", "1", "1.0", "0x1F", "-a", ".a", "a b", "a:", "#a", "&a", "*a", "true", "False", "NULL", "yes", "Off", "y", "N", "a,b", "[a]", "{a}", "!a", "%a", "@a", "`a`", "\"a\"")) {
            assertEquals("'$quoted'", EntryText.yamlText(quoted))
        }
        assertEquals("an apostrophe takes double quotes", "\"it's\"", EntryText.yamlText("it's"))
        assertEquals("both take single ones", "'it''s \"x\"'", EntryText.yamlText("it's \"x\""))
    }

    @Test
    fun `a YAML key can't need an escape`() {
        for (good in listOf("a", "it's", "\"a\"", "a\\b")) assertTrue(good, EntryText.canBeYamlKey(good))
        for (bad in listOf("it's \"x\"", "it's\\")) assertFalse(bad, EntryText.canBeYamlKey(bad))
    }

    @Test
    fun `a JSON text escapes its quotes and backslashes`() {
        assertEquals("""{"a\"b\\c": "d\"e"}""", "{" + EntryText.compactJson("""a"b\c""", """d"e""") + "}")
    }

    @Test
    fun `an offset moves with the text around it`() {
        // "abcdef" to "-XYbcdf"
        val edits = listOf(TextEdit(1, 1, "X"), TextEdit(1, 1, "Y"), TextEdit(4, 5, ""), TextEdit(0, 1, "-"))
        assertEquals(listOf(0, 3, 4, 5, 6, 6, 7), (0..6).map { TextEdits.moved(it, edits) })
        val longer = listOf(TextEdit(2, 6, "12"), TextEdit(8, 9, "12345"))
        assertEquals("inside a replaced text", listOf(2, 3, 4, 4, 4, 5, 6, 11), (2..9).map { TextEdits.moved(it, longer) })
    }

    @Test
    fun `edits are made from the last one back, and two at one place keep their order`() {
        val edits = listOf(TextEdit(1, 1, "X"), TextEdit(1, 1, "Y"), TextEdit(4, 5, ""), TextEdit(0, 1, "-"))
        assertEquals("-XYbcdf", TextEdits.apply("abcdef", edits))
        assertEquals("abc", TextEdits.apply("abc", emptyList()))
        assertEquals("insert and delete at one place", "a{}c", TextEdits.apply("abc", listOf(TextEdit(1, 1, "{}"), TextEdit(1, 2, ""))))
    }
}
