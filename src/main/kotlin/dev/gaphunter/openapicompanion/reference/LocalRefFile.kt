package dev.gaphunter.openapicompanion.reference

import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import dev.gaphunter.openapicompanion.example.SpecPointer

/**
 * The file a `$ref`'s file part names, by one rule for Ctrl+Click and for the example check.
 *
 * The file part is percent-decoded first, and every check runs on the decoded text, so `%2E%2E/` is `../`. Then:
 * - only a relative path is followed: an absolute path, a Windows drive and any URI scheme (`file:`, `jar:`, `http:`)
 *   are not, whatever their case;
 * - the file found must be in the project's content. A spec that isn't in the project, such as one opened on its own,
 *   can reach the files below its own folder, and no others.
 *
 * So a spec cloned from somewhere else can't make the IDE open, or quote, a file outside the project. A file in an
 * excluded folder of the project isn't reached either.
 */
object LocalRefFile {

    /** A URI scheme, or a Windows drive such as `C:`, which RFC 3986 also reads as one. */
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

    fun find(from: PsiFile, filePart: String): PsiFile? {
        val source = from.originalFile.virtualFile ?: return null
        val target = find(from.project, source, filePart) ?: return null
        return PsiManager.getInstance(from.project).findFile(target)
    }

    /** The same, for a ref written in [source]. */
    fun find(project: Project, source: VirtualFile, filePart: String): VirtualFile? {
        val path = SpecPointer.percentDecode(filePart) ?: return null
        if (path.isEmpty() || path.startsWith("/") || path.startsWith("\\") || SCHEME.containsMatchIn(path)) return null
        val baseDir = source.parent ?: return null
        val target = VfsUtilCore.findRelativeFile(path, baseDir) ?: return null
        return target.takeIf { isReachable(project, source, baseDir, it) }
    }

    private fun isReachable(project: Project, source: VirtualFile, baseDir: VirtualFile, target: VirtualFile): Boolean {
        val index = ProjectFileIndex.getInstance(project)
        return if (index.isInContent(source)) index.isInContent(target) else VfsUtilCore.isAncestor(baseDir, target, true)
    }
}
