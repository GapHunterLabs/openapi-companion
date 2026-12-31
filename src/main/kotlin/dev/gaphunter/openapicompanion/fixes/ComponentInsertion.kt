package dev.gaphunter.openapicompanion.fixes

import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonProperty
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import dev.gaphunter.openapicompanion.pointer.YamlEntries
import org.jetbrains.yaml.YAMLTokenTypes
import org.jetbrains.yaml.psi.YAMLFile
import org.jetbrains.yaml.psi.YAMLKeyValue
import org.jetbrains.yaml.psi.YAMLMapping

/**
 * Where a [MissingComponent] goes in its spec, and the edits that put it there: after the last component of its
 * section, or in a new section at the end when there is none. The file keeps its layout: its own indentation, block or
 * flow YAML, one-line or indented JSON.
 */
object ComponentInsertion {

    private const val REF = "\$ref"
    private const val MERGE = "<<"

    /** What already exists on the way to the component, and the keys still to write inside it. */
    private sealed class Spot(val missing: List<String>) {
        class Into(val container: PsiElement, missing: List<String>) : Spot(missing)

        /** `schemas:` with nothing after it. */
        class Valueless(val entry: YAMLKeyValue, missing: List<String>) : Spot(missing)
    }

    /**
     * False when something is in the way: a section that isn't an object, or that comes from somewhere else (`$ref`,
     * `<<`, an alias), so a component written here wouldn't be where the ref looks.
     */
    fun hasRoomFor(component: MissingComponent, file: PsiFile): Boolean = spotFor(component, file) != null

    /** Null when the component can't be added, or not without changing something else in the spec. */
    fun plan(component: MissingComponent, file: PsiFile): List<TextEdit>? {
        val before = SpecOutline.of(file) ?: return null
        val edits = edits(component, file) ?: return null
        val after = SpecOutline.of(TextEdits.apply(file.text, edits), file) ?: return null
        return edits.takeIf { before.gainsOnly(component.path, after) }
    }

    private fun spotFor(component: MissingComponent, file: PsiFile): Spot? = when (file) {
        is YAMLFile -> (file.documents.firstOrNull()?.topLevelValue as? YAMLMapping)
            ?.takeIf { EntryText.canBeYamlKey(component.name) }?.let { yamlSpot(it, component) }
        is JsonFile -> (file.topLevelValue as? JsonObject)?.let { jsonSpot(it, component) }
        else -> null
    }

    private fun yamlSpot(root: YAMLMapping, component: MissingComponent): Spot? {
        var mapping = root
        component.section.forEachIndexed { index, key ->
            if (has(mapping, MERGE) || has(mapping, REF)) return null
            val rest = component.path.drop(index)
            val entry = YamlEntries.find(mapping, key) ?: return Spot.Into(mapping, rest)
            val value = entry.value ?: return Spot.Valueless(entry, rest.drop(1))
            mapping = value as? YAMLMapping ?: return null
        }
        if (has(mapping, MERGE) || has(mapping, REF) || has(mapping, component.name)) return null
        return Spot.Into(mapping, listOf(component.name))
    }

    private fun has(mapping: YAMLMapping, key: String): Boolean = YamlEntries.find(mapping, key) != null

    private fun jsonSpot(root: JsonObject, component: MissingComponent): Spot? {
        var container = root
        component.section.forEachIndexed { index, key ->
            if (container.findProperty(REF) != null) return null
            val property = container.findProperty(key) ?: return Spot.Into(container, component.path.drop(index))
            container = property.value as? JsonObject ?: return null
        }
        if (container.findProperty(REF) != null || container.findProperty(component.name) != null) return null
        return Spot.Into(container, listOf(component.name))
    }

    private fun edits(component: MissingComponent, file: PsiFile): List<TextEdit>? {
        val spot = spotFor(component, file) ?: return null
        val layout = TextLayout(file.text)
        val step = TextLayout.stepOf(file, layout)
        val key = spot.missing.first()
        val value = spot.missing.drop(1).foldRight(component.content) { name, inner -> mapOf(name to inner) }
        return when (spot) {
            is Spot.Valueless -> inNewBlock(spot.entry, null, layout, key, value, step)
            is Spot.Into -> when (val container = spot.container) {
                is JsonObject -> listOf(inBraces(container, container.propertyList, container.parent as? JsonProperty, layout, key, value, step))
                is YAMLMapping -> inYaml(container, layout, key, value, step)
                else -> null
            }
        }
    }

    private fun inYaml(mapping: YAMLMapping, layout: TextLayout, key: String, value: Any, step: String): List<TextEdit>? {
        val entries = mapping.keyValues.toList()
        if (TextLayout.isFlow(mapping)) {
            val owner = mapping.parent as? YAMLKeyValue
            // `schemas: {}` in a block spec becomes a block, like the sections around it.
            return if (entries.isEmpty() && owner != null && TextLayout.isBlockEntry(owner)) inNewBlock(owner, mapping, layout, key, value, step)
            else listOf(inBraces(mapping, entries, owner, layout, key, value, step))
        }
        val first = entries.firstOrNull() ?: return null
        val last = entries.last()
        val indent = layout.indentBefore(first.textRange.startOffset) ?: return null
        val end = layout.blockEntryEnd(last.textRange.startOffset, last.textRange.endOffset)
        return listOf(TextEdit(end, end, "\n" + EntryText.yaml(key, value, indent, step)))
    }

    /** Under the key of [owner], whose value is nothing or the [empty] `{}`, which goes away. */
    private fun inNewBlock(owner: YAMLKeyValue, empty: YAMLMapping?, layout: TextLayout, key: String, value: Any, step: String): List<TextEdit>? {
        val indent = layout.indentBefore(owner.textRange.startOffset) ?: return null
        val line = layout.lineEnd((empty ?: owner).textRange.endOffset)
        val block = TextEdit(line, line, "\n" + EntryText.yaml(key, value, indent + step, step))
        if (empty == null) return listOf(block)
        val colon = owner.node.findChildByType(YAMLTokenTypes.COLON) ?: return null
        return listOf(TextEdit(colon.textRange.endOffset, empty.textRange.endOffset, ""), block)
    }

    /** Inside `{ }`: on a line of its own if the entry before it, or the key that holds the object, has one. */
    private fun inBraces(container: PsiElement, entries: List<PsiElement>, owner: PsiElement?, layout: TextLayout, key: String, value: Any, step: String): TextEdit {
        val last = entries.lastOrNull()
        if (last != null) {
            val at = last.textRange.endOffset
            val indent = layout.indentBefore(last.textRange.startOffset)
            return if (indent == null) TextEdit(at, at, ", " + EntryText.compactJson(key, value))
            else TextEdit(at, at, ",\n" + indent + EntryText.json(key, value, indent, step))
        }
        val inside = container.textRange.startOffset + 1
        val end = container.textRange.endOffset - 1
        val indent = owner?.let { layout.indentBefore(it.textRange.startOffset) }
        return if (indent == null || container !is JsonObject) TextEdit(inside, end, EntryText.compactJson(key, value))
        else TextEdit(inside, end, "\n" + indent + step + EntryText.json(key, value, indent + step, step) + "\n" + indent)
    }
}
