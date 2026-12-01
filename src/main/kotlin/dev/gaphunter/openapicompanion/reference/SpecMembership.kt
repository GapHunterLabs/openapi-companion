package dev.gaphunter.openapicompanion.reference

import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.PsiSearchHelper
import com.intellij.psi.search.UsageSearchContext
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import dev.gaphunter.openapicompanion.detection.OpenApiDetector
import dev.gaphunter.openapicompanion.example.SpecPointer

/**
 * Decides whether a file's `$ref` values belong to an OpenAPI/Swagger document: the file is a spec itself (it has an
 * `openapi:`/`swagger:` header), or it's a fragment that a spec reaches through file `$ref`s, directly or through
 * other fragments, at most [MAX_HOPS] files away.
 *
 * A file with `$ref` values that no spec uses (a standalone JSON Schema, any other YAML with a `$ref` key) is not
 * treated as part of a spec: it gets no navigation from this plugin and no "cannot resolve" warnings.
 *
 * Known gap: a fragment whose name is written percent-encoded inside another fragment's `$ref` (`my%20file.yaml`) is
 * not found by the word-index search, so a chain through such a file stops there. A spec that references it directly
 * still navigates to it.
 */
object SpecMembership {

    /** How many fragment-to-fragment hops are followed back towards a spec. */
    const val MAX_HOPS = 8

    /** The file part of every `$ref` value written in a YAML or JSON text (quoted or plain). */
    private val REF_FILE_PART = Regex("""["']?\${'$'}ref["']?\s*:\s*["']?([^"'#\s,}\]]+)""")

    fun isPartOfSpec(file: PsiFile): Boolean {
        val original = file.originalFile
        if (OpenApiDetector.detect(original.text) != null) return true
        val virtualFile = original.virtualFile ?: return false
        // The word index isn't available while indexing; answer "no" without caching it.
        if (DumbService.isDumb(original.project)) return false
        return CachedValuesManager.getCachedValue(original) {
            CachedValueProvider.Result.create(isReachedFromSpec(original, virtualFile), PsiModificationTracker.MODIFICATION_COUNT)
        }
    }

    private fun isReachedFromSpec(file: PsiFile, target: VirtualFile): Boolean {
        val project = file.project
        val psiManager = PsiManager.getInstance(project)
        val scope = GlobalSearchScope.projectScope(project)
        val visited = hashSetOf(target)
        var frontier = listOf(target)
        repeat(MAX_HOPS) {
            val next = mutableListOf<VirtualFile>()
            for (referenced in frontier) {
                var reachedSpec = false
                PsiSearchHelper.getInstance(project)
                    .processCandidateFilesForText(scope, UsageSearchContext.ANY, true, referenced.name) { candidate ->
                        ProgressManager.checkCanceled()
                        if (candidate in visited) return@processCandidateFilesForText true
                        val text = psiManager.findFile(candidate)?.viewProvider?.contents?.toString()
                            ?: return@processCandidateFilesForText true
                        if (!pointsAt(text, candidate, referenced)) return@processCandidateFilesForText true
                        visited += candidate
                        if (OpenApiDetector.detect(text) != null) {
                            reachedSpec = true
                            return@processCandidateFilesForText false
                        }
                        next += candidate
                        true
                    }
                if (reachedSpec) return true
            }
            if (next.isEmpty()) return false
            frontier = next
        }
        return false
    }

    /** True when one of [text]'s `$ref` file parts, read relative to [from], is [referenced]. */
    private fun pointsAt(text: String, from: VirtualFile, referenced: VirtualFile): Boolean {
        val baseDir = from.parent ?: return false
        return REF_FILE_PART.findAll(text).any { match ->
            val path = SpecPointer.percentDecode(match.groupValues[1]) ?: return@any false
            // A remote ref (`https://...`, `//host/...`) never resolves to a local file here.
            VfsUtilCore.findRelativeFile(path, baseDir) == referenced
        }
    }
}
