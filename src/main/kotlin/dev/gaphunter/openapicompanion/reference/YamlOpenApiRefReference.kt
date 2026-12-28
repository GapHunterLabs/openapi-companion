package dev.gaphunter.openapicompanion.reference

import com.intellij.psi.ElementManipulators
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReferenceBase
import dev.gaphunter.openapicompanion.licensing.CheckLicense
import org.jetbrains.yaml.psi.YAMLScalar

/**
 * YAML counterpart of [JsonOpenApiRefReference]: the same resolution
 * ([OpenApiRefTarget]: local files only, JSON or YAML, RFC 6901 pointer)
 * for a `$ref` scalar value inside a YAML-formatted OpenAPI/Swagger spec.
 * `getTextValue()` already gives the decoded scalar content regardless
 * of quoting style (plain, single-, or double-quoted), so there's no
 * separate unquoting step needed the way [JsonStringLiteral.value]
 * already handles it for JSON.
 *
 * [isLicensed] is injectable for the same reason as
 * [JsonOpenApiRefReference]'s -- see its own doc comment.
 */
class YamlOpenApiRefReference(
    element: YAMLScalar,
    private val isLicensed: () -> Boolean = { CheckLicense.isLicensed() == true },
) : PsiReferenceBase<YAMLScalar>(element, ElementManipulators.getValueTextRange(element)) {

    override fun resolve(): PsiElement? {
        // 100% Paid, no free tier -- see JsonOpenApiRefReference's own comment.
        if (!isLicensed()) return null
        return OpenApiRefTarget.resolve(element, element.textValue)
    }

    override fun getVariants(): Array<Any> = emptyArray()
}
