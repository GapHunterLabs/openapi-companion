package dev.gaphunter.openapicompanion.reference

import com.intellij.json.psi.JsonStringLiteral
import com.intellij.psi.ElementManipulators
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReferenceBase
import dev.gaphunter.openapicompanion.licensing.CheckLicense

/**
 * Resolves a `$ref` value inside a JSON-formatted OpenAPI/Swagger spec
 * (`"#/components/schemas/Pet"`, `"pet.json"`,
 * `"./schemas/pet.json#/components/schemas/Pet"`, `"pet.yaml#/Pet"`)
 * purely against local files, through [OpenApiRefTarget]: it only ever
 * walks relative to the referencing file's own directory, into a JSON or
 * a YAML file. There is no HTTP client anywhere in this plugin; an
 * `http(s)://` $ref never resolves and is never fetched. This is the
 * direct fix for the cited competitor complaint: a paid alternative in
 * this exact space doesn't support external references at all ("not
 * usable").
 *
 * [isLicensed] is injectable (defaults to the real [CheckLicense] check)
 * so tests can exercise real resolution logic without a live
 * [com.intellij.ui.LicensingFacade], which is never initialized in a
 * test sandbox -- the same dependency-injection shape already used
 * elsewhere in this catalog (e.g. FirestoreRestClient's injectable
 * httpGet/httpPost) for the same reason.
 */
class JsonOpenApiRefReference(
    element: JsonStringLiteral,
    private val isLicensed: () -> Boolean = { CheckLicense.isLicensed() == true },
) : PsiReferenceBase<JsonStringLiteral>(element, ElementManipulators.getValueTextRange(element)) {

    override fun resolve(): PsiElement? {
        // 100% Paid, no free tier: navigation itself is the product, so it
        // never works without a license -- unlike this catalog's Freemium
        // plugins, where the base plugin stays fully functional and only a
        // specific extra feature gates on isLicensed().
        if (!isLicensed()) return null
        return OpenApiRefTarget.resolve(element, element.value)
    }

    override fun getVariants(): Array<Any> = emptyArray()
}
