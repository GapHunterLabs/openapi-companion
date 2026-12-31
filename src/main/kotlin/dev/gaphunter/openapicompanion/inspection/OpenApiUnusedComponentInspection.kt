package dev.gaphunter.openapicompanion.inspection

import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.psi.PsiFile
import dev.gaphunter.openapicompanion.detection.SpecFiles
import dev.gaphunter.openapicompanion.fixes.DeleteUnusedComponentFix
import dev.gaphunter.openapicompanion.licensing.CheckLicense
import dev.gaphunter.openapicompanion.usage.ComponentUsageMatcher
import dev.gaphunter.openapicompanion.usage.UnusedComponents

/**
 * Flags reusable components (`components/schemas/...` and the other
 * `$ref`-able sections, or Swagger 2.0 `definitions`) that nothing in the
 * project points to -- the same check as Spectral's
 * `oas3-unused-component`/`oas2-unused-definition` and Redocly's
 * `no-unused-components`, with no CLI or account involved. What counts as
 * a use is in [UnusedComponents]. Each finding offers to delete the
 * component ([DeleteUnusedComponentFix]).
 *
 * "Potentially" unused, same wording as Spectral: a consumer in another
 * repository is invisible from here. Reports nothing when unlicensed --
 * `OpenApiRefAnnotator` already says a license is required on every
 * `$ref`, and a second notice per component would be noise. Never feeds
 * `ReviewPrompt`, whose counter is defined as broken-`$ref` findings only.
 */
abstract class OpenApiUnusedComponentInspectionBase(
    private val isLicensed: () -> Boolean,
) : LocalInspectionTool() {

    override fun checkFile(file: PsiFile, manager: InspectionManager, isOnTheFly: Boolean): Array<ProblemDescriptor>? {
        SpecFiles.versionOf(file) ?: return null
        if (!isLicensed()) return null
        return UnusedComponents.of(file).map { declaration ->
            val pointer = ComponentUsageMatcher.pointerOf(declaration.section, declaration.name)
            manager.createProblemDescriptor(
                declaration.anchor,
                "Potentially unused component '${declaration.name}': no \$ref to $pointer found in this project",
                isOnTheFly,
                arrayOf(DeleteUnusedComponentFix(declaration.section, declaration.name)),
                ProblemHighlightType.LIKE_UNUSED_SYMBOL,
            )
        }.toTypedArray()
    }
}

// Each class name minus "Inspection" is the platform's default shortName,
// which has to match the shortName registered in plugin.xml.
class OpenApiYamlUnusedComponentInspection(
    isLicensed: () -> Boolean = { CheckLicense.isLicensed() == true },
) : OpenApiUnusedComponentInspectionBase(isLicensed)

class OpenApiJsonUnusedComponentInspection(
    isLicensed: () -> Boolean = { CheckLicense.isLicensed() == true },
) : OpenApiUnusedComponentInspectionBase(isLicensed)
