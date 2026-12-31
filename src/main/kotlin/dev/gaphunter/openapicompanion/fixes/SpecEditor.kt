package dev.gaphunter.openapicompanion.fixes

import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile

/** Makes the edits of a fix, shows them beforehand, or says why nothing changed. */
internal object SpecEditor {

    private const val GROUP_ID = "OpenAPI Companion"
    private const val SHOWN_REF_LENGTH = 60

    /** Each change to a document takes longer the larger the file is: 4,000 of them took minutes in a 500 KB spec. */
    private const val MAX_SEPARATE_EDITS = 20

    /** [work] in the background, with a window to cancel it if it takes a while. Null when it was cancelled. */
    fun <T : Any> compute(project: Project, title: String, work: () -> T): T? {
        var result: T? = null
        val finished = ProgressManager.getInstance().runProcessWithProgressSynchronously(
            { ApplicationManager.getApplication().runReadAction(Runnable { result = work() }) },
            title,
            true,
            project,
        )
        return if (finished) result else null
    }

    /** One undo step. The offsets of [edits] are those of the committed file. The caret of [editor] keeps its place. */
    fun apply(project: Project, file: PsiFile, name: String, edits: List<TextEdit>, editor: Editor?) {
        WriteCommandAction.runWriteCommandAction(project, name, null, Runnable {
            val documents = PsiDocumentManager.getInstance(project)
            val document = documents.getDocument(file) ?: return@Runnable
            val ordered = TextEdits.inApplyOrder(edits)
            if (ordered.any { it.end > document.textLength }) return@Runnable
            if (ordered.size <= MAX_SEPARATE_EDITS) ordered.forEach { document.replaceString(it.start, it.end, it.replacement) }
            else replaceAtOnce(document, edits, editor?.takeIf { it.document === document })
            documents.commitDocument(document)
        }, file)
    }

    private fun replaceAtOnce(document: Document, edits: List<TextEdit>, editor: Editor?) {
        val caret = editor?.caretModel?.offset
        val from = edits.minOf { it.start }
        val to = edits.maxOf { it.end }
        document.replaceString(from, to, editedPart(document.charsSequence, from, to, edits))
        if (caret != null) editor.caretModel.moveToOffset(TextEdits.moved(caret, edits))
    }

    private fun editedPart(text: CharSequence, from: Int, to: Int, edits: List<TextEdit>): String =
        TextEdits.apply(text.substring(from, to), edits.map { TextEdit(it.start - from, it.end - from, it.replacement) })

    /** The lines the edits touch, before and after. */
    fun preview(file: PsiFile, edits: List<TextEdit>): IntentionPreviewInfo {
        if (edits.isEmpty()) return IntentionPreviewInfo.EMPTY
        val layout = TextLayout(file.text)
        val from = layout.lineStart(edits.minOf { it.start })
        val to = layout.lineEnd(edits.maxOf { it.end })
        return IntentionPreviewInfo.CustomDiff(file.fileType, layout.text.substring(from, to), editedPart(layout.text, from, to, edits))
    }

    /** [text] is shown as it is: a notification is HTML, and a name in it comes from the file. */
    fun say(project: Project, text: String) {
        NotificationGroupManager.getInstance().getNotificationGroup(GROUP_ID)
            .createNotification(text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"), NotificationType.WARNING)
            .notify(project)
    }

    /** A name or a ref as a menu item or a notification shows it: whole if it is short, cut in the middle if not. */
    fun shorten(text: String): String =
        if (text.length <= SHOWN_REF_LENGTH) text
        else text.take(SHOWN_REF_LENGTH / 2) + "..." + text.takeLast(SHOWN_REF_LENGTH / 2)
}
