package dev.gaphunter.openapicompanion.usage

import com.intellij.json.JsonFileType
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.PsiSearchHelper
import com.intellij.psi.search.UsageSearchContext
import org.jetbrains.yaml.YAMLFileType
import java.io.IOException

/**
 * Answers "is this component's pointer written anywhere in the project?". Deliberately
 * textual rather than going through this plugin's own `$ref` resolver: that
 * resolver only runs inside files `OpenApiDetector` recognizes, while real
 * multi-file specs point at components from fragment files with no
 * top-level `openapi:` key. The word index narrows the search to
 * candidate files first (`WordIndexCoverageTest` pins down that it covers
 * text inside YAML/JSON strings), so this never reads every file.
 *
 * A pointer written with escapes is looked for only when the plain search
 * finds nothing, in the files that name the section (see [EscapedPointers]).
 *
 * One instance per inspection pass: file texts are cached for that pass
 * only, so a spec with hundreds of components reads each candidate once.
 */
class ProjectRefTextSearch(private val project: Project, private val read: (VirtualFile) -> CharSequence = { textOf(it) }) {
    private val scope = GlobalSearchScope.projectScope(project)
    private val psiManager = PsiManager.getInstance(project)
    private val texts = HashMap<VirtualFile, CharSequence?>()
    private val writtenBySection = HashMap<String, Set<String>>()

    fun isReferencedAnywhere(section: String, name: String): Boolean {
        val pointer = ComponentUsageMatcher.pointerOf(section, name)
        // One pass over the files answers for nearly every component in use; the rest are searched for one by one.
        return pointer in writtenBySection.getOrPut(section) { findWritten(section) } ||
            ComponentUsageMatcher.needles(pointer).any { needle -> anyCandidateContains(needle) }
    }

    /**
     * The same question for the YAML and JSON files the IDE may not index because of their size (over 2.5 MB unless
     * configured otherwise), which [isReferencedAnywhere] can't see. No index has them, so it walks the project's content
     * and reads each one: it is for a check made once, not for every inspection pass. A file that can't be read counts as
     * a use. One over [MAX_SIZE] isn't read.
     */
    fun isReferencedInLargeFiles(section: String, name: String): Boolean {
        val pointer = ComponentUsageMatcher.pointerOf(section, name)
        val needles = ComponentUsageMatcher.needles(pointer)
        return largeFiles().any { file ->
            ProgressManager.checkCanceled()
            try {
                val text = read(file)
                needles.any { ComponentUsageMatcher.containsPointer(text, it) } || pointer in WrittenPointers.componentsIn(text, section)
            } catch (e: IOException) {
                true
            }
        }
    }

    private fun largeFiles(): List<VirtualFile> {
        val found = mutableListOf<VirtualFile>()
        ProjectFileIndex.getInstance(project).iterateContent { file ->
            ProgressManager.checkCanceled()
            if (!file.isDirectory && file.length in LARGE_SIZE..MAX_SIZE && (file.fileType is YAMLFileType || file.fileType is JsonFileType)) found += file
            true
        }
        return found
    }

    private fun anyCandidateContains(needle: String): Boolean {
        var found = false
        forEachCandidate(needle) { text ->
            found = ComponentUsageMatcher.containsPointer(text, needle)
            !found
        }
        return found
    }

    private fun findWritten(section: String): Set<String> {
        val found = HashSet<String>()
        // In the index, an escaped slash is part of the word after it: `components%2Fschemas` has no word `schemas`.
        val escaped = section.split("/").flatMap { word -> ESCAPED_SLASHES.map { it + word } }
        for (words in listOf("#/$section/") + escaped) {
            forEachCandidate(words) { text ->
                found += WrittenPointers.componentsIn(text, section)
                true
            }
        }
        return found
    }

    /** Calls [process] with the text of each file that holds every word of [words], until it returns false. */
    private fun forEachCandidate(words: String, process: (CharSequence) -> Boolean) {
        PsiSearchHelper.getInstance(project).processCandidateFilesForText(scope, UsageSearchContext.ANY, true, words) { file ->
            ProgressManager.checkCanceled()
            val text = texts.getOrPut(file) { psiManager.findFile(file)?.viewProvider?.contents }
            text == null || process(text)
        }
    }

    private companion object {
        const val LARGE_SIZE = 1024L * 1024
        const val MAX_SIZE = 20L * 1024 * 1024

        /** A slash as a percent escape and as a JSON one, in both cases, without the character the index skips. */
        val ESCAPED_SLASHES = listOf("2F", "2f", "u002F", "u002f")

        /** As it is in the editor if it is open there, saved or not. */
        fun textOf(file: VirtualFile): CharSequence =
            FileDocumentManager.getInstance().getCachedDocument(file)?.immutableCharSequence ?: VfsUtilCore.loadText(file)
    }
}
