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
    // The key may be plain or quoted in YAML; at column 0 it's a top-level key either way. A plain key needs whitespace
    // after its colon (`openapi:3.0.0` is one plain scalar, not a key), or its value indented on the next line; a
    // quoted key may have the value right after the colon.
    private const val AFTER_PLAIN_COLON = """(?:[ \t]+|[ \t]*\r?\n[ \t]+)"""
    private val YAML_OPENAPI_3 = Regex("""(?m)^(?:openapi[ \t]*:$AFTER_PLAIN_COLON|(?:"openapi"|'openapi')[ \t]*:[ \t]*)["']?3\.""")
    private val YAML_SWAGGER_2 = Regex("""(?m)^(?:swagger[ \t]*:$AFTER_PLAIN_COLON|(?:"swagger"|'swagger')[ \t]*:[ \t]*)["']?2\.0""")

    enum class SpecVersion { OPENAPI_3, SWAGGER_2 }

    /** Null means "not recognized as an OpenAPI/Swagger spec at all". */
    fun detect(text: String): SpecVersion? {
        if (startsAsJsonObject(text)) return detectFlowHeader(text)
        return when {
            YAML_OPENAPI_3.containsMatchIn(text) -> SpecVersion.OPENAPI_3
            YAML_SWAGGER_2.containsMatchIn(text) -> SpecVersion.SWAGGER_2
            else -> null
        }
    }

    private fun startsAsJsonObject(text: String): Boolean =
        text.firstOrNull { !it.isWhitespace() && it != '\uFEFF' } == '{'

    /**
     * Only a member of the root mapping is a header: `{"tools": {"openapi": "3.0.0"}}` is not a spec. Reads JSON and
     * YAML flow style (`{openapi: 3.0.0, ...}`) alike:
     * - a key in double quotes takes a value in double quotes, as JSON writes it;
     * - a plain key needs whitespace after its colon, and a plain or single-quoted key takes a plain or quoted value.
     *
     * Walks the text once, skipping quoted text (escapes included), and stops at the first header found at depth 1.
     * Malformed text never throws; whatever was read up to the error decides.
     */
    private fun detectFlowHeader(text: String): SpecVersion? {
        var depth = 0
        var swagger2 = false
        // At depth 1, right after `{` or `,`: the next token is a key.
        var atKey = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '{' || c == '[' -> { depth++; atKey = c == '{' && depth == 1; i++ }
                c == '}' || c == ']' -> { depth--; i++; if (depth <= 0) break }
                c == ',' -> { atKey = depth == 1; i++ }
                c == '"' -> {
                    val end = stringEnd(text, i)
                    if (end < 0) break
                    if (depth == 1) {
                        val key = text.substring(i + 1, end)
                        val colon = skipWhitespace(text, end + 1)
                        if (colon < text.length && text[colon] == ':' && (key == "openapi" || key == "swagger")) {
                            val valueStart = skipWhitespace(text, colon + 1)
                            val value = if (valueStart < text.length && text[valueStart] == '"') flowValue(text, valueStart) else null
                            if (key == "openapi" && value != null && value.startsWith("3.")) return SpecVersion.OPENAPI_3
                            if (key == "swagger" && value == "2.0") swagger2 = true
                        }
                    }
                    atKey = false
                    i = end + 1
                }
                c == '\'' && startsToken(text, i) -> {
                    val end = singleQuotedEnd(text, i)
                    if (end < 0) break
                    if (depth == 1 && atKey) {
                        val colon = skipWhitespace(text, end + 1)
                        if (colon < text.length && text[colon] == ':') {
                            when (isHeader(text.substring(i + 1, end).replace("''", "'"), flowValue(text, colon + 1))) {
                                SpecVersion.OPENAPI_3 -> return SpecVersion.OPENAPI_3
                                SpecVersion.SWAGGER_2 -> swagger2 = true
                                null -> {}
                            }
                        }
                    }
                    atKey = false
                    i = end + 1
                }
                depth == 1 && atKey && !c.isWhitespace() -> {
                    // A plain key runs up to a colon followed by whitespace, or to the end of the entry.
                    var end = i
                    while (end < text.length && text[end] !in ",{}[]" && !isPlainColon(text, end)) end++
                    if (end < text.length && text[end] == ':') {
                        when (isHeader(text.substring(i, end).trim(), flowValue(text, end + 1))) {
                            SpecVersion.OPENAPI_3 -> return SpecVersion.OPENAPI_3
                            SpecVersion.SWAGGER_2 -> swagger2 = true
                            null -> {}
                        }
                    }
                    atKey = false
                    i = end
                }
                else -> i++
            }
        }
        return if (swagger2) SpecVersion.SWAGGER_2 else null
    }

    private fun isHeader(key: String, value: String?): SpecVersion? = when {
        value == null -> null
        key == "openapi" && value.startsWith("3.") -> SpecVersion.OPENAPI_3
        key == "swagger" && value == "2.0" -> SpecVersion.SWAGGER_2
        else -> null
    }

    private fun isPlainColon(text: String, at: Int): Boolean =
        text[at] == ':' && (at + 1 >= text.length || text[at + 1].isWhitespace())

    /** The scalar that starts at or after [from]: double-quoted, single-quoted or plain. Null if a quote never closes. */
    private fun flowValue(text: String, from: Int): String? {
        val start = skipWhitespace(text, from)
        if (start >= text.length) return null
        return when (text[start]) {
            '"' -> stringEnd(text, start).takeIf { it > 0 }?.let { text.substring(start + 1, it) }
            '\'' -> singleQuotedEnd(text, start).takeIf { it > 0 }?.let { text.substring(start + 1, it).replace("''", "'") }
            else -> {
                var end = start
                while (end < text.length && text[end] !in ",{}[]" && !text[end].isWhitespace()) end++
                text.substring(start, end).ifEmpty { null }
            }
        }
    }

    /** True when a quote at [at] opens a quoted scalar: the text before it, past whitespace, is `{`, `[`, `,` or `:`. */
    private fun startsToken(text: String, at: Int): Boolean {
        var j = at - 1
        while (j >= 0 && text[j].isWhitespace()) j--
        return j < 0 || text[j] in "{[,:"
    }

    /** Index of the quote closing the single-quoted scalar that opens at [start] (`''` is a quote), or -1. */
    private fun singleQuotedEnd(text: String, start: Int): Int {
        var i = start + 1
        while (i < text.length) {
            if (text[i] != '\'') i++
            else if (i + 1 < text.length && text[i + 1] == '\'') i += 2
            else return i
        }
        return -1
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
