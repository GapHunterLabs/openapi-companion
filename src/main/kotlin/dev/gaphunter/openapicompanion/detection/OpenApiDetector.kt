package dev.gaphunter.openapicompanion.detection

/**
 * Detects an OpenAPI/Swagger spec by real content, never by file
 * extension -- a `.json`/`.yaml`/`.yml` file is meaningless on its own,
 * the same principle already established across this catalog
 * (`json-schema-companion`'s `$schema` check, `ansible-companion`'s
 * content heuristic). A real spec always declares its version at the
 * top level: `openapi: "3.x.x"` (OAS 3.x) or `swagger: "2.0"` (OAS 2.0
 * / Swagger). Pure text scan -- callers pass in the already-loaded file
 * text, no I/O here.
 */
object OpenApiDetector {
    // YAML's top-level keys are conventionally unindented at column 0, so a
    // line-start anchor is a real, format-specific signal there. JSON has no
    // such convention (a compact, single-line document is completely valid),
    // so a document that starts with `{` is read by nesting depth instead:
    // only a member of the root object counts (see detectJsonHeader).
    // The key may be plain or quoted in YAML; at column 0 it's a top-level key either way.
    private val YAML_OPENAPI_3 = Regex("""(?m)^(openapi|"openapi"|'openapi')\s*:\s*["']?3\.""")
    private val YAML_SWAGGER_2 = Regex("""(?m)^(swagger|"swagger"|'swagger')\s*:\s*["']?2\.0""")

    enum class SpecVersion { OPENAPI_3, SWAGGER_2 }

    /** Null means "not recognized as an OpenAPI/Swagger spec at all". */
    fun detect(text: String): SpecVersion? {
        if (startsAsJsonObject(text)) return detectJsonHeader(text)
        return when {
            YAML_OPENAPI_3.containsMatchIn(text) -> SpecVersion.OPENAPI_3
            YAML_SWAGGER_2.containsMatchIn(text) -> SpecVersion.SWAGGER_2
            else -> null
        }
    }

    private fun startsAsJsonObject(text: String): Boolean =
        text.firstOrNull { !it.isWhitespace() && it != '\uFEFF' } == '{'

    /**
     * Only a member of the root object is a header: `{"tools": {"openapi": "3.0.0"}}` is not a spec. Walks the text
     * once, skipping string contents (escapes included), and stops at the first header found at depth 1. Malformed
     * JSON never throws; whatever was read up to the error decides.
     */
    private fun detectJsonHeader(text: String): SpecVersion? {
        var depth = 0
        var swagger2 = false
        var i = 0
        while (i < text.length) {
            when (text[i]) {
                '{', '[' -> { depth++; i++ }
                '}', ']' -> { depth--; i++; if (depth <= 0) break }
                '"' -> {
                    val end = stringEnd(text, i)
                    if (end < 0) break
                    if (depth == 1) {
                        val key = text.substring(i + 1, end)
                        val colon = skipWhitespace(text, end + 1)
                        if (colon < text.length && text[colon] == ':' && (key == "openapi" || key == "swagger")) {
                            val valueStart = skipWhitespace(text, colon + 1)
                            val valueEnd = if (valueStart < text.length && text[valueStart] == '"') stringEnd(text, valueStart) else -1
                            val value = if (valueEnd > 0) text.substring(valueStart + 1, valueEnd) else null
                            if (key == "openapi" && value != null && value.startsWith("3.")) return SpecVersion.OPENAPI_3
                            if (key == "swagger" && value == "2.0") swagger2 = true
                        }
                    }
                    i = end + 1
                }
                else -> i++
            }
        }
        return if (swagger2) SpecVersion.SWAGGER_2 else null
    }

    /** Index of the quote closing the string that opens at [start], or -1 if it never closes. */
    private fun stringEnd(text: String, start: Int): Int {
        var i = start + 1
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i += 2
                '"' -> return i
                else -> i++
            }
        }
        return -1
    }

    private fun skipWhitespace(text: String, from: Int): Int {
        var i = from
        while (i < text.length && text[i].isWhitespace()) i++
        return i
    }
}
