package dev.gaphunter.openapicompanion.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every value a finding quotes is cut to 40 characters, so a huge string in an example or a schema can't make a huge message. */
class SchemaMessageBoundsTest {

    private fun check(value: Any?, schema: Any?, oas31: Boolean = false): List<String> {
        val root = node(mapOf("schema" to schema, "value" to value)) as SpecNode.Obj<String>
        val validator = SchemaValidator<String>(oas31, { _, _ -> null })
        return validator.validate(root["value"]!!, root["schema"]!!)
            .map { if (it.path.isEmpty()) it.detail else "${it.path}: ${it.detail}" }
    }

    private val huge = "x".repeat(1_000_000)

    @Test
    fun aHugeStringIsCutInEveryMessageThatQuotesIt() {
        val cases = mapOf(
            "the value, against an enum" to check(huge, mapOf("enum" to listOf("a"))),
            "an allowed value of the enum" to check("a", mapOf("enum" to listOf(huge))),
            "the value, against a const" to check(huge, mapOf("const" to "a"), oas31 = true),
            "the const" to check("a", mapOf("const" to huge), oas31 = true),
            "a required property's name" to check(emptyMap<String, Any?>(), mapOf("type" to "object", "required" to listOf(huge))),
            "a property's name in the path" to check(mapOf(huge to 5), mapOf("type" to "object", "properties" to mapOf(huge to mapOf("type" to "string")))),
        )
        val tooLong = cases.filter { (_, messages) -> messages.size != 1 || messages.single().length > 200 }
            .mapValues { (_, messages) -> messages.map { it.length } }
        assertTrue("message lengths: $tooLong", tooLong.isEmpty())
    }

    @Test
    fun aStringIsShownWholeUpToFortyCharacters() {
        val forty = "y".repeat(40)
        assertEquals(listOf("'$forty' is not one of the allowed values: 'a'"), check(forty, mapOf("enum" to listOf("a"))))
        assertEquals(listOf("'$forty...' is not one of the allowed values: 'a'"), check(forty + "z", mapOf("enum" to listOf("a"))))
        assertEquals(listOf("'' is not one of the allowed values: 'a'"), check("", mapOf("enum" to listOf("a"))))
    }
}
