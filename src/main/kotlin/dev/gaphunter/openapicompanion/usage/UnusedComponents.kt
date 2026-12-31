package dev.gaphunter.openapicompanion.usage

import com.intellij.json.psi.JsonProperty
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.SyntaxTraverser
import com.intellij.psi.util.PsiTreeUtil
import dev.gaphunter.openapicompanion.detection.SpecFiles
import org.jetbrains.yaml.psi.YAMLAlias
import org.jetbrains.yaml.psi.YAMLAnchor
import org.jetbrains.yaml.psi.YAMLKeyValue

/**
 * The components of a spec that nothing in the project uses: the one rule for the warning and for the fix that deletes
 * the component, which asks again before it deletes anything.
 *
 * A component counts as used when:
 * - its pointer is written somewhere in the project ([ProjectRefTextSearch]);
 * - a discriminator uses it by name ([ComponentUsageMatcher.usedByDiscriminator]);
 * - it can be referenced by a name of its own (`$id`, `$anchor`), which isn't looked up;
 * - a YAML alias outside it points at it, into it or at something that contains it.
 *
 * Only the project's content can be searched, so a spec outside it (opened on its own, or in an excluded folder) has
 * no unused components as far as this can tell: not even the refs inside that spec would be found.
 */
object UnusedComponents {

    /** The JSON Schema keywords that give a schema another name to be referenced by. */
    private val OWN_NAME_KEYWORDS = setOf("\$id", "\$anchor", "\$dynamicAnchor", "\$recursiveAnchor")

    /** Those of [file], or only the ones that are also [wanted]: each one that isn't used takes a search of its own. */
    fun of(file: PsiFile, wanted: (ComponentDeclaration<PsiElement>) -> Boolean = { true }): List<ComponentDeclaration<PsiElement>> {
        val version = SpecFiles.versionOf(file) ?: return emptyList()
        val source = file.originalFile.virtualFile ?: return emptyList()
        if (!ProjectFileIndex.getInstance(file.project).isInContent(source)) return emptyList()
        val declarations = ComponentCollector.collect(file, version)
        if (declarations.isEmpty()) return emptyList()

        val usedByDiscriminator = ComponentUsageMatcher.usedByDiscriminator(declarations)
        val search = ProjectRefTextSearch(file.project)
        val aliases by lazy(LazyThreadSafetyMode.NONE) { aliasesOf(file) }
        return declarations.filter(wanted).filter { declaration ->
            ProgressManager.checkCanceled()
            ComponentUsageMatcher.pointerOf(declaration.section, declaration.name) !in usedByDiscriminator &&
                !search.isReferencedAnywhere(declaration.section, declaration.name) &&
                entryOf(declaration.anchor)?.let { hasOwnName(it) || isAliased(it, aliases) } == false
        }
    }

    private fun entryOf(anchor: PsiElement): PsiElement? =
        PsiTreeUtil.getParentOfType(anchor, false, YAMLKeyValue::class.java, JsonProperty::class.java)

    private fun hasOwnName(entry: PsiElement): Boolean = SyntaxTraverser.psiTraverser(entry).any {
        when (it) {
            is YAMLKeyValue -> it.keyText in OWN_NAME_KEYWORDS
            is JsonProperty -> it.name in OWN_NAME_KEYWORDS
            else -> false
        }
    }

    /** Where an alias is written, and the part of the file it stands for. */
    private class Alias(val offset: Int, val target: TextRange)

    private fun aliasesOf(file: PsiFile): List<Alias> = SyntaxTraverser.psiTraverser(file).filter(YAMLAlias::class.java).mapNotNull { alias ->
        val anchor = alias.reference?.resolve() as? YAMLAnchor
        anchor?.markedValue?.let { Alias(alias.textRange.startOffset, it.textRange) }
    }

    private fun isAliased(entry: PsiElement, aliases: List<Alias>): Boolean {
        val range = entry.textRange
        return aliases.any { !range.contains(it.offset) && (range.contains(it.target) || it.target.contains(range)) }
    }
}
