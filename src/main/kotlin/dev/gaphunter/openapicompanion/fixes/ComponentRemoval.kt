package dev.gaphunter.openapicompanion.fixes

import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonProperty
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.yaml.YAMLTokenTypes
import org.jetbrains.yaml.psi.YAMLKeyValue
import org.jetbrains.yaml.psi.YAMLMapping

/**
 * The edits that take one component out of a spec, and only it: its lines go, comments inside it included. The last
 * component of a section leaves `{}` behind, since a section with no value isn't valid. A comment above the component
 * stays, because it may belong to more than that component.
 */
object ComponentRemoval {

    /** [from] and [to] delimit the component itself, with the comments that go with it. */
    private class Removal(val edits: List<TextEdit>, val from: Int, val to: Int)

    /**
     * [anchor] is the component's key; [component] is its path in the spec. Null when it can't be taken out without
     * changing something else.
     */
    fun plan(anchor: PsiElement, component: List<String>): List<TextEdit>? {
        val file = anchor.containingFile ?: return null
        val entry: PsiElement = PsiTreeUtil.getParentOfType(anchor, false, YAMLKeyValue::class.java, JsonProperty::class.java) ?: return null
        val layout = TextLayout(file.text)
        val removal = when (entry) {
            is YAMLKeyValue -> fromYaml(entry, layout)
            is JsonProperty -> (entry.parent as? JsonObject)?.let { fromBraces(entry, it, it.propertyList) }
            else -> null
        } ?: return null
        val before = SpecOutline.of(file) ?: return null
        val after = SpecOutline.of(TextEdits.apply(layout.text, removal.edits), file) ?: return null
        return removal.edits.takeIf { before.losesOnly(component, removal.from, removal.to, after) }
    }

    private fun fromYaml(entry: YAMLKeyValue, layout: TextLayout): Removal? {
        val mapping = entry.parent as? YAMLMapping ?: return null
        if (TextLayout.isFlow(mapping)) return fromBraces(entry, mapping, mapping.keyValues.toList())
        val start = entry.textRange.startOffset
        layout.indentBefore(start) ?: return null
        val lineStart = layout.lineStart(start)
        val end = layout.blockEntryEnd(start, entry.textRange.endOffset)
        if (mapping.keyValues.size > 1) return Removal(listOf(TextEdit(lineStart, afterGap(layout, lineStart, end), "")), lineStart, end)

        val owner = mapping.parent as? YAMLKeyValue ?: return null
        val colon = owner.node.findChildByType(YAMLTokenTypes.COLON) ?: return null
        val after = colon.textRange.endOffset
        // The line break before the component goes with it, so the section's own line is the last one left.
        return Removal(listOf(TextEdit(after, after, " {}"), TextEdit(lineStart - 1, end, "")), lineStart - 1, end)
    }

    /** Past the line break and, when blank lines were on both sides, past the ones below, so they don't pile up. */
    private fun afterGap(layout: TextLayout, lineStart: Int, end: Int): Int {
        val text = layout.text
        if (end >= text.length) return end
        var next = end + 1
        val blankAbove = lineStart > 0 && layout.indentBefore(lineStart - 1) != null
        if (blankAbove) while (next < text.length && layout.lineEnd(next) < text.length && layout.indentBefore(layout.lineEnd(next)) != null) next = layout.lineEnd(next) + 1
        return next
    }

    private fun fromBraces(entry: PsiElement, container: PsiElement, entries: List<PsiElement>): Removal? {
        val index = entries.indexOf(entry)
        if (index < 0) return null
        val range = entry.textRange
        val edit = when {
            entries.size == 1 -> TextEdit(container.textRange.startOffset + 1, container.textRange.endOffset - 1, "")
            index < entries.lastIndex -> TextEdit(range.startOffset, entries[index + 1].textRange.startOffset, "")
            else -> TextEdit(entries[index - 1].textRange.endOffset, range.endOffset, "")
        }
        return Removal(listOf(edit), range.startOffset, range.endOffset)
    }
}
