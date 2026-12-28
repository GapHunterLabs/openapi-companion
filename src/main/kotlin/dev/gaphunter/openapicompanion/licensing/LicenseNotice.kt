package dev.gaphunter.openapicompanion.licensing

import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.project.Project
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shows [show] at most once, and only while [unlicensed] says so. A request made while [unlicensed] is false doesn't
 * use up the one showing.
 */
class OnceNotice(private val unlicensed: () -> Boolean, private val show: (Project) -> Unit) {
    private val shown = AtomicBoolean(false)

    fun request(project: Project) {
        if (shown.get() || !unlicensed()) return
        if (shown.compareAndSet(false, true)) show(project)
    }
}

/**
 * Says once per IDE session that `$ref` values need a license, instead of marking every one of them. It waits while
 * the license service hasn't answered yet ([CheckLicense.isLicensed] is null), so a licensed user starting the IDE
 * never sees it.
 */
object LicenseNotice {
    private const val GROUP_ID = "OpenAPI Companion"

    private val once = OnceNotice({ CheckLicense.isLicensed() == false }, ::show)

    fun request(project: Project) = once.request(project)

    private fun show(project: Project) {
        NotificationGroupManager.getInstance().getNotificationGroup(GROUP_ID)
            .createNotification("OpenAPI Companion needs a license to resolve and check \$ref values.", NotificationType.INFORMATION)
            .addAction(NotificationAction.createSimpleExpiring("Register") { CheckLicense.requestLicense(null) })
            .notify(project)
    }
}
