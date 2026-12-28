package dev.gaphunter.openapicompanion.reference

import com.intellij.json.psi.JsonFile
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import dev.gaphunter.openapicompanion.example.SpecPointer
import dev.gaphunter.openapicompanion.pointer.JsonPointer
import dev.gaphunter.openapicompanion.pointer.YamlPointer
import org.jetbrains.yaml.psi.YAMLFile

/**
 * Where a `$ref` value points, for both reference classes: a file relative to the one that holds the ref, then an
 * RFC 6901 pointer inside it. The target file may be JSON or YAML, whichever format the ref itself is written in, so a
 * YAML spec can point into a JSON file and the other way round.
 *
 * Local files only: there is no HTTP client anywhere in this plugin. A remote ref ([isRemote]) never resolves and is
 * never fetched.
 */
object OpenApiRefTarget {

    /** `http://`, `https://` (any case) or a network-path reference (`//host/...`). */
    fun isRemote(refText: String): Boolean {
        val lower = refText.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("//")
    }

    fun resolve(from: PsiElement, refText: String): PsiElement? {
        if (isRemote(refText)) return null
        val hashIndex = refText.indexOf('#')
        val filePart = if (hashIndex >= 0) refText.substring(0, hashIndex) else refText
        val pointerPart = if (hashIndex >= 0) refText.substring(hashIndex + 1) else ""

        val targetFile: PsiFile = if (filePart.isBlank()) {
            from.containingFile ?: return null
        } else {
            localFile(from, SpecPointer.percentDecode(filePart) ?: return null) ?: return null
        }

        // `%XX` decoded, `+` kept: a URI fragment isn't form data. A malformed `%` leaves the ref unresolved.
        val pointer = SpecPointer.percentDecode(pointerPart) ?: return null
        return when (targetFile) {
            is JsonFile -> {
                val root = targetFile.topLevelValue
                if (pointer.isEmpty()) root ?: targetFile else JsonPointer.resolve(root ?: return null, pointer)
            }
            is YAMLFile -> {
                val root = targetFile.documents.firstOrNull()?.topLevelValue
                if (pointer.isEmpty()) root ?: targetFile else YamlPointer.resolve(root ?: return null, pointer)
            }
            else -> null
        }
    }

    private fun localFile(from: PsiElement, relativePath: String): PsiFile? {
        val currentVirtualFile = from.containingFile?.originalFile?.virtualFile ?: return null
        val baseDir = currentVirtualFile.parent ?: return null
        val targetVirtualFile = VfsUtilCore.findRelativeFile(relativePath, baseDir) ?: return null
        return PsiManager.getInstance(from.project).findFile(targetVirtualFile)
    }
}
