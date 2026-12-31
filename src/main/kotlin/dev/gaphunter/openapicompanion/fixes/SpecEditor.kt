package dev.gaphunter.openapicompanion.fixes

import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile

/** Makes the edits of a fix, shows them beforehand, or says why nothing changed. */
internal object SpecEditor {

    private const val GROUP_ID = "OpenAPI Companion"
    private const val SHOWN_REF_LENGTH = 60

    /** One undo step. The offsets of [edits] are those of the committed file. */
    fun apply(project: Project, file: PsiFile, name: String, edits: List<TextEdit>) {
        WriteCommandAction.runWriteCommandAction(project, name, null, Runnable {
            val documents = PsiDocumentManager.getInstance(project)
            val document = documents.getDocument(file) ?: return@Runnable
            val ordered = TextEdits.inApplyOrder(edits)
            if (ordered.any { it.end > document.textLength }) return@Runnable
            ordered.forEach { document.replaceString(it.start, it.end, it.replacement) }
            documents.commitDocument(document)
        }, file)
    }

    /** The lines the edits touch, before and after. */
    fun preview(file: PsiFile, edits: List<TextEdit>): IntentionPreviewInfo {
        if (edits.isEmpty()) return IntentionPreviewInfo.EMPTY
        val layout = TextLayout(file.text)
        val from = layout.lineStart(edits.minOf { it.start })
        val to = layout.lineEnd(edits.maxOf { it.end })
        val before = layout.text.substring(from, to)
        val after = TextEdits.apply(before, edits.map { TextEdit(it.start - from, it.end - from, it.replacement) })
        return IntentionPreviewInfo.CustomDiff(file.fileType, before, after)
    }

    fun say(project: Project, text: String) {
        NotificationGroupManager.getInstance().getNotificationGroup(GROUP_ID)
            .createNotification(text, NotificationType.WARNING)
            .notify(project)
    }

    /** A name or a ref as a menu item or a notification shows it: whole if it is short, cut in the middle if not. */
    fun shorten(text: String): String =
        if (text.length <= SHOWN_REF_LENGTH) text
        else text.take(SHOWN_REF_LENGTH / 2) + "..." + text.takeLast(SHOWN_REF_LENGTH / 2)
}
