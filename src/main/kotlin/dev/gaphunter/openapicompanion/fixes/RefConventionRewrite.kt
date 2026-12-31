package dev.gaphunter.openapicompanion.fixes

import com.intellij.json.psi.JsonStringLiteral
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.SyntaxTraverser
import dev.gaphunter.openapicompanion.detection.OpenApiDetector.SpecVersion
import dev.gaphunter.openapicompanion.detection.RefConventionMismatch
import dev.gaphunter.openapicompanion.detection.SpecFiles
import dev.gaphunter.openapicompanion.reference.JsonOpenApiRefUtil
import dev.gaphunter.openapicompanion.reference.OpenApiRefTarget
import dev.gaphunter.openapicompanion.reference.YamlOpenApiRefUtil
import org.jetbrains.yaml.psi.YAMLScalar

/**
 * Rewrites a ref that uses the other version's path for schemas (see [RefConventionMismatch]) to this version's. Only
 * a ref that is broken now and resolves once rewritten is touched, so the rewrite never trades one broken ref for
 * another. The file part, the quotes, the escapes and the rest of the pointer stay as they are written.
 */
object RefConventionRewrite {

    /** [text] is the whole new ref; [edit] changes only the part of it that differs. */
    class Rewrite(val text: String, val edit: TextEdit)

    // JSON may write a slash as `\/`, as PHP does by default.
    private val SWAGGER_2_PATH = Regex("""#(\\?/)definitions(?=\\?/)""")
    private val OPENAPI_3_PATH = Regex("""#(\\?/)components\\?/schemas(?=\\?/)""")

    /** Null for an element that isn't a `$ref` value of a spec, or whose ref shouldn't change. */
    fun of(element: PsiElement): Rewrite? {
        val refText = refTextOf(element) ?: return null
        val version = SpecFiles.versionOf(element.containingFile) ?: return null
        RefConventionMismatch.describe(refText, version) ?: return null
        if (OpenApiRefTarget.isRemote(refText)) return null

        val raw = element.text
        val path = if (version == SpecVersion.OPENAPI_3) SWAGGER_2_PATH else OPENAPI_3_PATH
        val match = path.find(raw)?.takeIf { it.range.first == raw.indexOf('#') } ?: return null
        val slash = match.groupValues[1]
        val written = if (version == SpecVersion.OPENAPI_3) "#${slash}components${slash}schemas" else "#${slash}definitions"
        val rewritten = refText.replaceFirst(match.value.replace("\\", ""), written.replace("\\", ""))

        if (OpenApiRefTarget.resolve(element, refText) != null || OpenApiRefTarget.resolve(element, rewritten) == null) return null
        val start = element.textRange.startOffset + match.range.first
        return Rewrite(rewritten, TextEdit(start, start + match.value.length, written))
    }

    /** The same for every ref of the file that can be rewritten. */
    fun allIn(file: PsiFile): List<TextEdit> = SyntaxTraverser.psiTraverser(file).mapNotNull { of(it)?.edit }

    private fun refTextOf(element: PsiElement): String? = when (element) {
        is JsonStringLiteral -> JsonOpenApiRefUtil.asRefProperty(element)?.let { element.value }
        is YAMLScalar -> YamlOpenApiRefUtil.asRefKeyValue(element)?.let { element.textValue }
        else -> null
    }
}
