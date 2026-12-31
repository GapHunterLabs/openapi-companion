package dev.gaphunter.openapicompanion.fixes

import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import org.jetbrains.yaml.YAMLTokenTypes
import org.jetbrains.yaml.psi.YAMLFile
import org.jetbrains.yaml.psi.YAMLKeyValue
import org.jetbrains.yaml.psi.YAMLMapping

/** Lines and indentation of a file's [text], for the fixes that edit it. */
class TextLayout(val text: String) {

    fun lineStart(offset: Int): Int = text.lastIndexOf('\n', offset - 1) + 1

    /** Where the line of [offset] ends, before its line break. */
    fun lineEnd(offset: Int): Int = text.indexOf('\n', offset).let { if (it < 0) text.length else it }

    /** The whitespace before [offset] on its line, or null if there is anything else before it. */
    fun indentBefore(offset: Int): String? = text.substring(lineStart(offset), offset).takeIf { it.isBlank() }

    /** The whitespace the line of [offset] starts with. */
    fun lineIndent(offset: Int): String = text.substring(lineStart(offset)).takeWhile { it == ' ' || it == '\t' }

    /**
     * Where a block YAML entry that starts at [start] and whose last value ends at [end] stops: the end of its last line
     * that isn't blank, taking in the comment lines below it that are indented deeper than its key.
     */
    fun blockEntryEnd(start: Int, end: Int): Int {
        var last = end
        while (last > start && text[last - 1].isWhitespace()) last--
        var result = lineEnd(last)
        val keyColumn = start - lineStart(start)
        var next = result + 1
        while (next < text.length) {
            val line = text.substring(next, lineEnd(next))
            val content = line.trimStart()
            if (content.isNotEmpty()) {
                if (!content.startsWith("#") || line.length - content.length <= keyColumn) break
                result = lineEnd(next)
            }
            next = lineEnd(next) + 1
        }
        return result
    }

    companion object {
        private const val MAX_YAML_STEP = 8
        private const val DEFAULT_STEP = "  "

        fun isFlow(mapping: YAMLMapping): Boolean = mapping.node.findChildByType(YAMLTokenTypes.LBRACE) != null

        /** True for an entry of a block mapping, as opposed to one inside `{ }`. */
        fun isBlockEntry(entry: YAMLKeyValue): Boolean = (entry.parent as? YAMLMapping)?.let { !isFlow(it) } ?: false

        /** The spaces, or the tab in JSON, one level adds in this file: read from its first nested level. */
        fun stepOf(file: PsiFile, layout: TextLayout): String = when (file) {
            is YAMLFile -> yamlStep(file, layout)
            is JsonFile -> (file.topLevelValue as? JsonObject)?.propertyList?.firstOrNull()
                ?.let { layout.indentBefore(it.textRange.startOffset) }?.ifEmpty { null }
            else -> null
        } ?: DEFAULT_STEP

        private fun yamlStep(file: YAMLFile, layout: TextLayout): String? {
            val root = file.documents.firstOrNull()?.topLevelValue as? YAMLMapping ?: return null
            for (entry in root.keyValues) {
                val child = (entry.value as? YAMLMapping)?.takeIf { !isFlow(it) }?.keyValues?.firstOrNull() ?: continue
                val width = column(layout, child) - column(layout, entry)
                if (width in 1..MAX_YAML_STEP) return " ".repeat(width)
            }
            return null
        }

        private fun column(layout: TextLayout, element: PsiElement): Int =
            element.textRange.startOffset.let { it - layout.lineStart(it) }
    }
}
