package dev.gaphunter.openapicompanion.fixes

import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.SmartPointerManager
import dev.gaphunter.openapicompanion.detection.SpecFiles
import dev.gaphunter.openapicompanion.reference.OpenApiRefTarget
import org.jetbrains.yaml.psi.YAMLScalar

/** The fixes offered on a `$ref` that doesn't resolve. */
internal object RefFixes {

    /** Empty unless there is a path that resolves, or a place in this file for the component the ref names. */
    fun of(element: PsiElement, refText: String): List<IntentionAction> {
        val file = element.containingFile
        if (InjectedLanguageManager.getInstance(file.project).isInjectedFragment(file)) return emptyList()
        RefConventionRewrite.of(element)?.let { rewrite ->
            return listOf(RewriteRefFix(element, rewrite.text), RewriteAllRefsFix(element))
        }
        val version = SpecFiles.versionOf(file) ?: return emptyList()
        val component = MissingComponent.of(refText, version)?.takeIf { ComponentInsertion.hasRoomFor(it, file) } ?: return emptyList()
        return listOf(CreateComponentFix(element, component))
    }
}

/**
 * A fix on one `$ref`. It is planned again when it runs, from the file as it is then, and it changes nothing if the
 * ref is gone or already resolves. It doesn't start in a write action, so finding nothing to do makes no undo step.
 */
internal abstract class RefFix(element: PsiElement, private val label: String, private val family: String) : IntentionAction {
    protected val ref = SmartPointerManager.createPointer(element)

    override fun getText(): String = label

    override fun getFamilyName(): String = family

    override fun startInWriteAction(): Boolean = false

    override fun isAvailable(project: Project, editor: Editor?, file: PsiFile?): Boolean = ref.element != null

    override fun generatePreview(project: Project, editor: Editor, file: PsiFile): IntentionPreviewInfo {
        val element = ref.element ?: return IntentionPreviewInfo.EMPTY
        return plan(element)?.let { SpecEditor.preview(element.containingFile, it) } ?: IntentionPreviewInfo.EMPTY
    }

    override fun invoke(project: Project, editor: Editor?, file: PsiFile?) {
        PsiDocumentManager.getInstance(project).commitAllDocuments()
        val element = ref.element ?: return
        val edits = SpecEditor.compute(project, label) { plan(element).orEmpty() } ?: return
        if (edits.isEmpty()) {
            SpecEditor.say(project, "Nothing was changed: $NOT_SAFE")
            return
        }
        SpecEditor.apply(project, element.containingFile, label, edits, editor)
        applied(editor)
    }

    /** Null or empty when there is nothing to change, or no safe way to. */
    protected abstract fun plan(element: PsiElement): List<TextEdit>?

    protected open fun applied(editor: Editor?) {}

    private companion object {
        const val NOT_SAFE = "the spec has changed since, or it is laid out in a way this fix can't edit without touching something else."
    }
}

/** `#/definitions/Pet` to `#/components/schemas/Pet` in an OpenAPI 3.x spec, and the other way round in Swagger 2.0. */
internal class RewriteRefFix(element: PsiElement, private val newRef: String) :
    RefFix(element, "Change to '${SpecEditor.shorten(newRef)}'", RefConventionFamily.NAME) {

    override fun plan(element: PsiElement): List<TextEdit>? =
        RefConventionRewrite.of(element)?.takeIf { it.text == newRef }?.let { listOf(it.edit) }
}

/** The same for the whole file, in one undo step: a migrated spec has the old path in every ref. */
internal class RewriteAllRefsFix(element: PsiElement) :
    RefFix(element, "Change every \$ref in this file that uses the other version's path", RefConventionFamily.NAME) {

    override fun plan(element: PsiElement): List<TextEdit> = RefConventionRewrite.allIn(element.containingFile)
}

private object RefConventionFamily {
    const val NAME = "Change \$ref to this version's path"
}

/** Adds the component the ref names, with the least content that is valid for its kind, and goes to it. */
internal class CreateComponentFix(element: PsiElement, private val component: MissingComponent) :
    RefFix(element, "Create '${SpecEditor.shorten(component.name)}' in ${component.section.joinToString("/")}", "Create missing component") {

    override fun plan(element: PsiElement): List<TextEdit>? {
        val file = element.containingFile
        val named = MissingComponent.of(refTextOf(element) ?: return null, SpecFiles.versionOf(file) ?: return null)
        // The ref may name something else by now: the menu item says what it creates.
        return if (named == component) ComponentInsertion.plan(component, file) else null
    }

    override fun applied(editor: Editor?) {
        val element = ref.element ?: return
        val created = OpenApiRefTarget.resolve(element, refTextOf(element) ?: return) ?: return
        editor?.caretModel?.moveToOffset(created.textRange.startOffset)
        editor?.scrollingModel?.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    private fun refTextOf(element: PsiElement): String? = when (element) {
        is JsonStringLiteral -> element.value
        is YAMLScalar -> element.textValue
        else -> null
    }
}
