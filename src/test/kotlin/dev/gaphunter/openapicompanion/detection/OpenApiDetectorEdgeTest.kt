package dev.gaphunter.openapicompanion.detection

import dev.gaphunter.openapicompanion.detection.OpenApiDetector.SpecVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The version header as specs really write it, and the text around it that must not count. */
class OpenApiDetectorEdgeTest {

    @Test
    fun everyOpenApi3VersionInEveryQuotingStyle() {
        for (header in listOf("openapi: 3.0.3", "openapi: '3.1.0'", "openapi: \"3.2.0\"", "openapi: 3.1.1 # current")) {
            assertEquals(header, SpecVersion.OPENAPI_3, OpenApiDetector.detect("$header\ninfo:\n  title: x\n"))
        }
        assertEquals(SpecVersion.OPENAPI_3, OpenApiDetector.detect("{\n  \"openapi\" : \"3.1.0\",\n  \"info\": {}\n}"))
    }

    @Test
    fun swagger2InEveryQuotingStyle() {
        for (header in listOf("swagger: '2.0'", "swagger: \"2.0\"", "swagger: 2.0")) {
            assertEquals(header, SpecVersion.SWAGGER_2, OpenApiDetector.detect("$header\ninfo:\n  title: x\n"))
        }
        assertEquals(SpecVersion.SWAGGER_2, OpenApiDetector.detect("{\"swagger\": \"2.0\"}"))
    }

    @Test
    fun theHeaderAfterAComment() {
        assertEquals(SpecVersion.OPENAPI_3, OpenApiDetector.detect("# Orders API\n---\nopenapi: 3.0.3\n"))
    }

    /** Only a top-level header makes a spec: indented, commented out, or another version doesn't. */
    @Test
    fun textThatOnlyLooksLikeAHeader() {
        for (text in listOf(
            "  openapi: 3.0.0\n",
            "# openapi: 3.0.0\nfoo: bar\n",
            "openapi: 2.0\n",
            "openapi: 4.0.0\n",
            "x-openapi: 3.0.0\n",
            "swagger: '1.2'\n",
            "",
        )) {
            assertNull(text, OpenApiDetector.detect(text))
        }
    }

    /** A JSON document that merely contains an `openapi` member somewhere inside isn't a spec. */
    @Test
    fun aNestedJsonOpenapiMemberIsNotAHeader() {
        assertNull(OpenApiDetector.detect("{\n  \"tools\": {\n    \"generator\": {\"openapi\": \"3.0.0\"}\n  }\n}"))
    }

    @Test
    fun jsonThatMustNotCount() {
        for (text in listOf(
            "{\"servers\": [{\"openapi\": \"3.0.0\"}]}",                  // inside an array
            "[{\"openapi\": \"3.0.0\"}]",                                 // root is an array
            "{\"description\": \"\\\"openapi\\\": \\\"3.0.0\\\"\"}",      // only inside a string value
            "{\"openapi\": 3.0}",                                         // not a string
            "{\"openapi\": \"2.0\"}",
            "{\"openapi\": \"\"}",
            "{\"swagger\": \"2.0.1\"}",
            "{\"x-openapi\": \"3.0.0\"}",
            "{} {\"openapi\": \"3.0.0\"}",                                // after the root closed
            "{\"d\": \"never closed, \"openapi\": \"3.0.0\"}",            // malformed: the key's quotes are swallowed
            "{", "{}", "   ", "\uFEFF",
        )) {
            assertNull(text, OpenApiDetector.detect(text))
        }
    }

    @Test
    fun jsonHeadersThatCount() {
        val cases = mapOf(
            "{\"info\": {\"openapi\": \"x\"}, \"openapi\": \"3.0.3\"}" to SpecVersion.OPENAPI_3,      // after a nested object
            "{\"d\": \"{{[[\", \"openapi\": \"3.1.0\"}" to SpecVersion.OPENAPI_3,                    // brackets inside a string
            "{\"d\": \"a\\\\\", \"openapi\": \"3.0.0\"}" to SpecVersion.OPENAPI_3,                   // escaped backslash before the quote
            "{\"d\": \"\\\"\", \"openapi\": \"3.0.0\"}" to SpecVersion.OPENAPI_3,                      // escaped quote before the header
            "\uFEFF \n {\"openapi\":\"3.2.0\"}" to SpecVersion.OPENAPI_3,                            // BOM and leading space
            "{\"openapi\": \"3.0.0\"" to SpecVersion.OPENAPI_3,                                      // unclosed after the header
            "{\"swagger\": \"2.0\", \"openapi\": \"3.0.0\"}" to SpecVersion.OPENAPI_3,              // same precedence as before
            "{\"paths\": {}, \"swagger\": \"2.0\"}" to SpecVersion.SWAGGER_2,
        )
        for ((text, expected) in cases) assertEquals(text, expected, OpenApiDetector.detect(text))
    }

    @Test
    fun yamlWithAQuotedKey() {
        assertEquals(SpecVersion.OPENAPI_3, OpenApiDetector.detect("\"openapi\": 3.0.3\ninfo: {}\n"))
        assertEquals(SpecVersion.SWAGGER_2, OpenApiDetector.detect("'swagger': '2.0'\ninfo: {}\n"))
        assertNull(OpenApiDetector.detect("tools:\n  \"openapi\": \"3.0.0\"\n"))
    }

    /** YAML needs a space after the colon of a plain key: `openapi:3.0.0` is one plain scalar, not a key and a value. */
    @Test
    fun aPlainYamlKeyNeedsASpaceAfterItsColon() {
        for (text in listOf("openapi:3.0.0\n", "openapi:'3.0.0'\n", "swagger:2.0\n", "swagger:'2.0'\n")) {
            assertNull(text, OpenApiDetector.detect(text))
        }
        val headers = mapOf(
            "openapi:\t3.0.0\n" to SpecVersion.OPENAPI_3,
            "openapi  : 3.0.0\n" to SpecVersion.OPENAPI_3,
            "openapi:\n  3.0.0\n" to SpecVersion.OPENAPI_3,
            "openapi: 3.0.0\r\ninfo: {}\r\n" to SpecVersion.OPENAPI_3,
            "\"openapi\":3.0.3\n" to SpecVersion.OPENAPI_3,
            "swagger: '2.0'\n" to SpecVersion.SWAGGER_2,
        )
        for ((text, expected) in headers) assertEquals(text, expected, OpenApiDetector.detect(text))
    }

    /** A YAML spec written in flow style, `{openapi: 3.0.0, ...}`, has its header as a plain or single-quoted key. */
    @Test
    fun yamlFlowStyleHeadersThatCount() {
        val cases = mapOf(
            "{openapi: 3.0.0, info: {title: x}}" to SpecVersion.OPENAPI_3,
            "{openapi: '3.1.0'}" to SpecVersion.OPENAPI_3,
            "{'openapi': \"3.0.0\"}" to SpecVersion.OPENAPI_3,
            "{ swagger: '2.0', paths: {} }" to SpecVersion.SWAGGER_2,
            "{\n  info: {title: x},\n  openapi: 3.0.3,\n  paths: {}\n}\n" to SpecVersion.OPENAPI_3,
            "{d: it's, openapi: 3.0.0}" to SpecVersion.OPENAPI_3,
            "{d: 'it''s', openapi: 3.0.0}" to SpecVersion.OPENAPI_3,
            "{d: [a, 'b, c'], openapi: 3.2.0}" to SpecVersion.OPENAPI_3,
        )
        for ((text, expected) in cases) assertEquals(text, expected, OpenApiDetector.detect(text))
    }

    @Test
    fun yamlFlowStyleThatMustNotCount() {
        for (text in listOf(
            "{tools: {openapi: 3.0.0}}",            // nested
            "[openapi: 3.0.0]",                     // root is a sequence
            "{openapi:3.0.0}",                      // no space: one plain scalar
            "{x-openapi: 3.0.0}",
            "{openapiX: 3.0.0}",
            "{openapi: 2.0}",
            "{swagger: 2.0.1}",
            "{d: 'a, openapi: 3.0.0'}",             // only inside a quoted value
            "{d: x} {openapi: 3.0.0}",              // after the root closed
        )) {
            assertNull(text, OpenApiDetector.detect(text))
        }
    }

    /** A large document without a header is read once, without running out of stack or time. */
    @Test
    fun deepAndLargeJsonWithoutAHeader() {
        val deep = "{\"a\":".repeat(5_000) + "{}" + "}".repeat(5_000)
        assertNull(OpenApiDetector.detect(deep))
        val wide = "{" + (0 until 50_000).joinToString(",") { "\"k$it\": \"v\"" } + "}"
        assertNull(OpenApiDetector.detect(wide))
    }
}
