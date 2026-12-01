package dev.gaphunter.openapicompanion.highlighting

import com.intellij.json.psi.JsonStringLiteral
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import dev.gaphunter.openapicompanion.detection.OpenApiDetector
import dev.gaphunter.openapicompanion.detection.RefConventionMismatch
import dev.gaphunter.openapicompanion.licensing.CheckLicense
import dev.gaphunter.openapicompanion.reference.JsonOpenApiRefReference
import dev.gaphunter.openapicompanion.reference.JsonOpenApiRefUtil
import dev.gaphunter.openapicompanion.reference.YamlOpenApiRefReference
import dev.gaphunter.openapicompanion.reference.YamlOpenApiRefUtil
import dev.gaphunter.openapicompanion.review.ReviewPrompt
import org.jetbrains.yaml.psi.YAMLScalar

/**
 * Flags a `$ref` value that fails to resolve, in both JSON- and
 * YAML-formatted OpenAPI/Swagger specs -- real, visible feedback for a
 * broken reference, on top of the go-to-definition navigation the two
 * reference contributors already provide for valid ones. Handles both
 * languages in one class (registered twice in plugin.xml, once per
 * language) rather than duplicating this dispatch logic.
 *
 * Unlicensed: shows a distinct "license required" message instead of a
 * generic "cannot resolve" one -- both reference classes' `resolve()`
 * already return null unconditionally when unlicensed (100% Paid, no
 * free tier), so without this special case every single `$ref` would
 * misleadingly look broken instead of explaining why.
 *
 * [isLicensed] and [recordHit] are injectable so tests can check the real
 * messages without a live license and without writing to the IDE's settings.
 * The license is asked once per element, before anything is resolved.
 */
class OpenApiRefAnnotator(
    private val isLicensed: () -> Boolean = { CheckLicense.isLicensed() == true },
    private val recordHit: (Project, String) -> Unit = { project, key -> ReviewPrompt.recordHit(project, key) },
) : Annotator {
    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        val refText: String
        val resolve: (() -> Boolean) -> Boolean
        when (element) {
            is JsonStringLiteral -> {
                JsonOpenApiRefUtil.asRefProperty(element) ?: return
                refText = element.value
                resolve = { licensed -> JsonOpenApiRefReference(element, licensed).resolve() != null }
            }
            is YAMLScalar -> {
                YamlOpenApiRefUtil.asRefKeyValue(element) ?: return
                refText = element.textValue
                resolve = { licensed -> YamlOpenApiRefReference(element, licensed).resolve() != null }
            }
            else -> return
        }

        if (!isLicensed()) {
            holder.newAnnotation(HighlightSeverity.WEAK_WARNING, "OpenAPI Companion: license required to resolve \$ref values")
                .range(element.textRange)
                .create()
            return
        }
        // Already checked above; the reference must not ask again and get a different answer mid-pass.
        val resolves = resolve { true }

        if (!resolves) {
            val specVersion = OpenApiDetector.detect(element.containingFile.text)
            val conventionMismatch = specVersion?.let { RefConventionMismatch.describe(refText, it) }
            val message = if (conventionMismatch != null) {
                "Cannot resolve reference '$refText' -- it $conventionMismatch"
            } else {
                "Cannot resolve reference '$refText'"
            }
            holder.newAnnotation(HighlightSeverity.WARNING, message)
                .range(element.textRange)
                .create()
            // Only the real "broken reference" finding counts towards the CTA --
            // the "license required" branch above is a monetization gate, not a
            // problem in the user's spec, and must never inflate the counter.
            val file = element.containingFile
            val lineNumber = file.viewProvider.document?.getLineNumber(element.textRange.startOffset)?.plus(1) ?: 0
            recordHit(file.project, "${file.virtualFile?.path}:$lineNumber:$refText")
        }
    }
}
