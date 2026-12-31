package dev.gaphunter.openapicompanion.usage

import dev.gaphunter.openapicompanion.example.SpecPointer

/**
 * Finds the pointers a text writes with escapes, which a plain search for the pointer misses: percent escapes in any
 * mix (`%7bId%7D`, only some characters), and the JSON string escapes for a slash and for a character by its code,
 * which PHP writes by default for every slash and every letter outside ASCII.
 */
object EscapedPointers {

    private val JSON_SLASH_OR_CODE = Regex("""\\(?:/|u([0-9A-Fa-f]{4}))""")

    /** A longer one isn't read, so a line with thousands of `#` can't take quadratic time. */
    private const val MAX_POINTER_LENGTH = 4096

    /** False when [text] has no escape at all, so there is nothing for [componentsIn] to find. */
    fun mayBeIn(text: CharSequence): Boolean = text.any { it == '%' || it == '\\' }

    /**
     * The components of [section] (`components/schemas`) that some pointer in [text] goes to or into, each as
     * [ComponentUsageMatcher.pointerOf] writes it. The text is read as it is, not as a tree, so a pointer in a comment
     * counts too: a component is never called unused because of a doubt.
     */
    fun componentsIn(text: CharSequence, section: String): Set<String> {
        val prefix = "#/$section/"
        val found = HashSet<String>()
        var at = text.indexOf('#')
        while (at >= 0) {
            // A pointer starts with a slash, written as it is or as an escape.
            val ends = if (at + 1 < text.length && text[at + 1] in SLASH_STARTS) setOf(endOfToken(text, at), endOfQuoted(text, at)) else emptySet()
            for (end in ends) {
                val pointer = decode(text.substring(at, end)) ?: continue
                if (pointer.startsWith(prefix)) found += prefix + pointer.substring(prefix.length).substringBefore('/')
            }
            at = text.indexOf('#', at + 1)
        }
        return found
    }

    private const val SLASH_STARTS = "/%\\"

    private fun decode(written: String): String? {
        if (!mayBeIn(written)) return null
        val unescaped = JSON_SLASH_OR_CODE.replace(written) { match ->
            val code = match.groupValues[1]
            if (code.isEmpty()) "/" else code.toInt(16).toChar().toString()
        }
        return SpecPointer.percentDecode(unescaped)
    }

    private fun endOfToken(text: CharSequence, from: Int): Int {
        var end = from
        while (end < limit(text, from) && !text[end].isWhitespace() && text[end] !in "'\",]}") end++
        return end
    }

    /** For a quoted ref, whose name can hold spaces and brackets as they are. */
    private fun endOfQuoted(text: CharSequence, from: Int): Int {
        var end = from
        while (end < limit(text, from) && text[end] != '\n' && text[end] != '\'' && text[end] != '"') end++
        return end
    }

    private fun limit(text: CharSequence, from: Int): Int = minOf(text.length, from + MAX_POINTER_LENGTH)
}
