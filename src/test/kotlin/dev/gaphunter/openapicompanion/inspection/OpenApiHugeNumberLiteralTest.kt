package dev.gaphunter.openapicompanion.inspection

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * A number literal such as `1e2147483647` is cheap to parse and enormous to write out in plain
 * notation (two billion digits). The example check must never expand one. Every spec below also holds
 * a control example that has to be reported, so a test can't pass just because the check didn't run.
 */
class OpenApiHugeNumberLiteralTest : BasePlatformTestCase() {

    private val control =
        "'example' doesn't match its schema: 3000000000 is outside the range of int32 (-2147483648 to 2147483647)"

    private fun findings(fileName: String, text: String): Set<String> {
        myFixture.configureByText(fileName, text)
        myFixture.enableInspections(
            OpenApiYamlExampleSchemaInspection { true },
            OpenApiJsonExampleSchemaInspection { true },
        )
        return myFixture.doHighlighting()
            .mapNotNull { it.description }
            .filter { "doesn't match its schema" in it }
            .toSet()
    }

    private fun jsonSpec(example: String) = """
        {
          "openapi": "3.0.3",
          "info": { "title": "Numbers", "version": "1.0.0" },
          "paths": {},
          "components": {
            "schemas": {
              "Control": { "type": "integer", "format": "int32", "example": 3000000000 },
              "Probe": { "type": "integer", "format": "int32", "example": $example }
            }
          }
        }
    """.trimIndent()

    private fun yamlSpec(example: String) = """
        openapi: 3.0.3
        info:
          title: Numbers
          version: 1.0.0
        paths: {}
        components:
          schemas:
            Control:
              type: integer
              format: int32
              example: 3000000000
            Probe:
              type: integer
              format: int32
              example: $example
    """.trimIndent()

    private fun outOfInt32(number: String) =
        "'example' doesn't match its schema: $number is outside the range of int32 (-2147483648 to 2147483647)"

    fun testAYamlIntegerOfAHundredDigitsIsStillChecked() {
        val nines = "9".repeat(100)
        assertEquals(setOf(control, outOfInt32(nines)), findings("numbers.yaml", yamlSpec(nines)))
    }

    fun testAYamlIntegerLongerThanAHundredDigitsIsNotTakenAsANumber() {
        assertEquals(setOf(control), findings("numbers.yaml", yamlSpec("9".repeat(101))))
    }

    fun testAJsonIntegerOfAHundredDigitsIsStillChecked() {
        val nines = "9".repeat(100)
        assertEquals(setOf(control, outOfInt32(nines)), findings("numbers.json", jsonSpec(nines)))
    }

    fun testAJsonIntegerLongerThanAHundredDigitsIsNotTakenAsANumber() {
        assertEquals(setOf(control), findings("numbers.json", jsonSpec("9".repeat(101))))
    }

    fun testAnExponentTooLargeToWriteOutIsNeverExpanded() {
        assertEquals(setOf(control), findings("numbers.json", jsonSpec("1e2147483647")))
    }

    fun testANegativeNumberWithAHugeExponentIsNeverExpanded() {
        assertEquals(setOf(control), findings("numbers.json", jsonSpec("-1e2147483647")))
    }

    fun testAHugeExponentInAnEnumIsNeverExpanded() {
        val spec = jsonSpec("2").replace(
            "\"Probe\": { \"type\": \"integer\", \"format\": \"int32\", \"example\": 2 }",
            "\"Probe\": { \"type\": \"integer\", \"enum\": [1, 1e2147483647], \"example\": 2 }",
        )
        val found = findings("numbers.json", spec)
        assertTrue("control missing: $found", control in found)
        for (message in found) {
            assertTrue("a message is ${message.length} characters long", message.length < 300)
        }
    }
}
