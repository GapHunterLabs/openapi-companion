package dev.gaphunter.openapicompanion.fixes

import com.intellij.json.psi.JsonArray
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.json.psi.JsonValue
import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.PsiComment
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.SyntaxTraverser
import org.jetbrains.yaml.psi.YAMLAnchor
import org.jetbrains.yaml.psi.YAMLBlockScalar
import org.jetbrains.yaml.psi.YAMLFile
import org.jetbrains.yaml.psi.YAMLMapping
import org.jetbrains.yaml.psi.YAMLQuotedText
import org.jetbrains.yaml.psi.YAMLScalar
import org.jetbrains.yaml.psi.YAMLSequence
import org.jetbrains.yaml.psi.YAMLValue

/**
 * Everything a spec says, as flat lists: each scalar and each empty object or array with its path, in file order, plus
 * the comments, anchors and tags. Two texts with the same outline mean the same spec, however they are laid out.
 *
 * The fixes that add or delete a component edit the file's text, so they keep its layout. Before anything is changed,
 * the edited text is parsed on the side and its outline is compared with the current one: if anything other than that
 * component would change, the fix makes no change at all.
 */
class SpecOutline private constructor(private val leaves: List<Leaf>, private val marks: List<Mark>) {

    private data class Leaf(val path: String, val value: String)

    /** A comment, an anchor or a tag: text that isn't a value but must not be lost. */
    private data class Mark(val offset: Int, val text: String)

    fun has(component: List<String>): Boolean {
        val path = pathOf(component)
        return leaves.any { it.path == path || it.path.startsWith(path + SEPARATOR) }
    }

    /** True if [after] is this spec plus [component], and nothing else. */
    fun gainsOnly(component: List<String>, after: SpecOutline): Boolean =
        !has(component) && after.has(component) && restOf(component) == after.restOf(component) &&
            marks.map { it.text } == after.marks.map { it.text }

    /** True if [after] is this spec without [component]; only the marks between [from] and [to] may go with it. */
    fun losesOnly(component: List<String>, from: Int, to: Int, after: SpecOutline): Boolean =
        has(component) && !after.has(component) && restOf(component) == after.restOf(component) &&
            marks.filter { it.offset !in from until to }.map { it.text } == after.marks.map { it.text }

    /** Everything but [component] and the emptiness of what holds it: `schemas:` and `schemas: {}` both hold nothing. */
    private fun restOf(component: List<String>): List<Leaf> {
        val path = pathOf(component)
        val holders = component.indices.map { pathOf(component.take(it)) }.toSet()
        return leaves.filterNot { it.path == path || it.path.startsWith(path + SEPARATOR) || it.path in holders }
    }

    companion object {
        /** A character that can't be part of a key, so a key with a `/` never looks like two. */
        private val SEPARATOR = 0.toChar().toString()

        private fun pathOf(component: List<String>): String = (listOf("0") + component).joinToString(SEPARATOR)

        /** Null for a file with a syntax error, or of another format: neither can be compared. */
        fun of(file: PsiFile): SpecOutline? {
            val all = SyntaxTraverser.psiTraverser(file)
            val marks = mutableListOf<Mark>()
            for (element in all) {
                ProgressManager.checkCanceled()
                if (element is PsiErrorElement) return null
                if (element is PsiComment || element is YAMLAnchor) marks += Mark(element.textRange.startOffset, element.text)
                if (element is YAMLValue) element.tag?.let { marks += Mark(it.textRange.startOffset, it.text) }
            }
            val roots: List<PsiElement?> = when (file) {
                is YAMLFile -> file.documents.map { it.topLevelValue }
                is JsonFile -> file.allTopLevelValues
                else -> return null
            }
            return SpecOutline(leavesOf(roots), marks)
        }

        /** The outline [text] would have as the content of [file]. */
        fun of(text: String, file: PsiFile): SpecOutline? =
            PsiFileFactory.getInstance(file.project).createFileFromText(file.name, file.fileType, text)?.let(::of)

        /** With a stack of its own: a very deep document can't overflow the thread's. */
        private fun leavesOf(roots: List<PsiElement?>): List<Leaf> {
            val leaves = mutableListOf<Leaf>()
            val pending = ArrayDeque<Pair<String, PsiElement?>>()
            roots.withIndex().reversed().forEach { (index, root) -> pending.addLast(index.toString() to root) }
            while (pending.isNotEmpty()) {
                ProgressManager.checkCanceled()
                val (path, node) = pending.removeLast()
                val children: List<Pair<String, PsiElement?>>? = when (node) {
                    is YAMLMapping -> node.keyValues.map { it.keyText to it.value }
                    is YAMLSequence -> node.items.mapIndexed { index, item -> index.toString() to item.value }
                    is JsonObject -> node.propertyList.map { it.name to it.value }
                    is JsonArray -> node.valueList.mapIndexed { index, item -> index.toString() to item }
                    else -> null
                }
                if (children.isNullOrEmpty()) {
                    leaves += Leaf(path, valueOf(node))
                } else {
                    children.asReversed().forEach { (key, child) -> pending.addLast(path + SEPARATOR + key to child) }
                }
            }
            return leaves
        }

        private fun valueOf(node: PsiElement?): String = when (node) {
            null -> "null"
            is YAMLMapping, is JsonObject -> "{}"
            is YAMLSequence, is JsonArray -> "[]"
            is YAMLQuotedText, is YAMLBlockScalar -> "text " + (node as YAMLScalar).textValue
            is YAMLScalar -> "plain " + node.textValue
            is JsonStringLiteral -> "text " + node.value
            is JsonValue -> "plain " + node.text
            else -> "other " + node.text
        }
    }
}
