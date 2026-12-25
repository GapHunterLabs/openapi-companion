package dev.gaphunter.openapicompanion.detection

import com.intellij.psi.PsiFile
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager

/**
 * A file's spec version, detected once per version of its text. [OpenApiDetector] scans the whole text, and the
 * references and the annotator ask at every `$ref`, so on a large spec with thousands of refs the scan used to run
 * thousands of times per pass. The cached answer is dropped when the file changes.
 */
object SpecFiles {

    /** What reads a text; a test swaps it to count the scans. */
    internal var detector: (String) -> OpenApiDetector.SpecVersion? = OpenApiDetector::detect

    fun versionOf(file: PsiFile): OpenApiDetector.SpecVersion? {
        val original = file.originalFile
        return CachedValuesManager.getCachedValue(original) {
            CachedValueProvider.Result.create(detector(original.text), original)
        }
    }
}
