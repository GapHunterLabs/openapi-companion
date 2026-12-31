package dev.gaphunter.openapicompanion.fixes

import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.ThrowableComputable
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import dev.gaphunter.openapicompanion.usage.ProjectRefTextSearch
import dev.gaphunter.openapicompanion.usage.UnusedComponents

/**
 * Deletes a component nothing in the project uses. The warning may be older than the last edit, so the project is
 * searched again first, and nothing is deleted if the component has a use by then or if that can't be checked.
 *
 * One component at a time, on purpose: a use from another repository can't be seen, so each one is a decision. That is
 * also why it isn't available for a whole file or in a batch run.
 */
internal class DeleteUnusedComponentFix(private val section: String, private val name: String) : LocalQuickFix {

    private val component: List<String> get() = section.split("/") + name

    override fun getName(): String = "Delete unused component '${SpecEditor.shorten(name)}'"

    override fun getFamilyName(): String = "Delete unused component"

    override fun startInWriteAction(): Boolean = false

    override fun availableInBatchMode(): Boolean = false

    override fun generatePreview(project: Project, previewDescriptor: ProblemDescriptor): IntentionPreviewInfo {
        val anchor = previewDescriptor.psiElement ?: return IntentionPreviewInfo.EMPTY
        return ComponentRemoval.plan(anchor, component)?.let { SpecEditor.preview(anchor.containingFile, it) } ?: IntentionPreviewInfo.EMPTY
    }

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        PsiDocumentManager.getInstance(project).commitAllDocuments()
        val anchor = descriptor.psiElement ?: return
        val shown = SpecEditor.shorten(name)
        if (DumbService.isDumb(project)) {
            SpecEditor.say(project, "'$shown' wasn't deleted: its uses can't be searched while the project is being indexed.")
            return
        }
        val edits = ProgressManager.getInstance().runProcessWithProgressSynchronously(
            ThrowableComputable<Result, RuntimeException> { ReadAction.compute<Result, RuntimeException> { check(anchor) } },
            "Searching for Uses of '$shown'",
            true,
            project,
        )
        when {
            !edits.unused -> SpecEditor.say(project, "'$shown' wasn't deleted: a file of the project uses it, or couldn't be read.")
            edits.plan == null -> SpecEditor.say(project, "'$shown' wasn't deleted: it can't be taken out without changing something else in the spec.")
            else -> SpecEditor.apply(project, anchor.containingFile, getName(), edits.plan)
        }
    }

    private class Result(val unused: Boolean, val plan: List<TextEdit>?)

    private fun check(anchor: PsiElement): Result {
        val file = anchor.containingFile
        val unused = UnusedComponents.of(file).any { it.anchor == anchor && it.section == section && it.name == name } &&
            !ProjectRefTextSearch(file.project).isReferencedInLargeFiles(section, name)
        return Result(unused, if (unused) ComponentRemoval.plan(anchor, component) else null)
    }
}
