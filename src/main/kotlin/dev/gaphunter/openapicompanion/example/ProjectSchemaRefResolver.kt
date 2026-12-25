package dev.gaphunter.openapicompanion.example

import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import dev.gaphunter.openapicompanion.reference.LocalRefFile

/**
 * Resolves a schema `$ref` for [SchemaValidator] by the same rule as
 * go-to-definition ([LocalRefFile]): a relative path to a file of the
 * project, percent-decoded. A remote ref is never fetched, and a file
 * outside the project is never read: the ref just doesn't resolve, and the
 * value is then skipped, not reported. Relative paths are taken from the
 * file that contains the `$ref`, so a schema pulled in from
 * `schemas/pet.yaml` resolves its own refs from there. Each file is
 * converted at most once per inspection pass.
 */
class ProjectSchemaRefResolver(currentFile: PsiFile, currentRoot: SpecNode<PsiElement>) {
    private val roots = HashMap<PsiFile, SpecNode<PsiElement>?>().apply { put(currentFile, currentRoot) }

    fun resolve(ref: String, from: SpecNode<PsiElement>): SpecNode<PsiElement>? {
        val (filePart, pointer) = SpecPointer.splitRef(ref) ?: return null
        val fromFile = from.anchor.containingFile ?: return null
        val targetFile = if (filePart.isEmpty()) fromFile else LocalRefFile.find(fromFile, filePart) ?: return null
        val root = roots.getOrPut(targetFile) { PsiSpecNodes.of(targetFile) } ?: return null
        return SpecPointer.resolve(root, pointer)
    }
}
