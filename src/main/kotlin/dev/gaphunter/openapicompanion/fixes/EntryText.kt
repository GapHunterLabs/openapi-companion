package dev.gaphunter.openapicompanion.fixes

/** Writes one `key: value` entry, where a value is a text or a map of entries, as block YAML or as JSON. */
object EntryText {

    /** What YAML reads as a plain text for sure: starts with a letter or `_`, and holds no character with a meaning. */
    private val PLAIN = Regex("^[A-Za-z_][A-Za-z0-9_./-]*$")

    /** Words some YAML version reads as something other than a text. */
    private val RESERVED = setOf("true", "false", "null", "yes", "no", "on", "off", "y", "n")

    /** Block YAML lines, without a line break at the end. */
    fun yaml(key: String, value: Any, indent: String, step: String): String = buildString { yaml(this, key, value, indent, step) }

    private fun yaml(out: StringBuilder, key: String, value: Any, indent: String, step: String) {
        out.append(indent).append(yamlText(key)).append(':')
        when {
            value !is Map<*, *> -> out.append(' ').append(yamlText(value.toString()))
            value.isEmpty() -> out.append(" {}")
            else -> for ((childKey, child) in value) {
                out.append('\n')
                yaml(out, childKey.toString(), child!!, indent + step, step)
            }
        }
    }

    /**
     * False for a name that needs an escape inside either kind of quotes: the IDE reads a YAML key without undoing its
     * escapes, so a ref wouldn't find it.
     */
    fun canBeYamlKey(name: String): Boolean = "'" !in name || ('"' !in name && '\\' !in name)

    fun yamlText(text: String): String = when {
        PLAIN.matches(text) && text.lowercase() !in RESERVED -> text
        "'" in text && canBeYamlKey(text) -> "\"" + text + "\""
        else -> "'" + text.replace("'", "''") + "'"
    }

    /** `"key": value` over several lines. The first one isn't indented: whoever inserts it is already at the place. */
    fun json(key: String, value: Any, indent: String, step: String): String = jsonText(key) + ": " + jsonValue(value, indent, step)

    private fun jsonValue(value: Any, indent: String, step: String): String = when {
        value !is Map<*, *> -> jsonText(value.toString())
        value.isEmpty() -> "{}"
        else -> value.entries.joinToString(",\n", "{\n", "\n$indent}") { (key, child) ->
            indent + step + json(key.toString(), child!!, indent + step, step)
        }
    }

    /** The same on one line. It is also valid YAML inside `{ }`. */
    fun compactJson(key: String, value: Any): String = jsonText(key) + ": " + compactValue(value)

    private fun compactValue(value: Any): String =
        if (value !is Map<*, *>) jsonText(value.toString())
        else value.entries.joinToString(", ", "{", "}") { (key, child) -> compactJson(key.toString(), child!!) }

    private fun jsonText(text: String): String = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
