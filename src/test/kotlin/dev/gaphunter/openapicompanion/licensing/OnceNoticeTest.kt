package dev.gaphunter.openapicompanion.licensing

import com.intellij.notification.Notification
import com.intellij.notification.Notifications
import com.intellij.openapi.project.Project
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** The license notice is shown once per session, never while the license service hasn't answered. */
class OnceNoticeTest : BasePlatformTestCase() {

    fun `test it shows once however often it is asked`() {
        var shown = 0
        val notice = OnceNotice({ true }) { shown++ }
        repeat(5) { notice.request(project) }
        assertEquals(1, shown)
    }

    fun `test a request while the answer is unknown doesn't use up the showing`() {
        var unlicensed = false
        var shown = 0
        val notice = OnceNotice({ unlicensed }) { shown++ }
        repeat(3) { notice.request(project) }
        assertEquals("not unlicensed yet", 0, shown)
        unlicensed = true
        repeat(3) { notice.request(project) }
        assertEquals(1, shown)
    }

    /** A test IDE has no license service, as a real one at startup: the answer is null, neither yes nor no. */
    fun `test the real notice says nothing until the license service answers`() {
        assertNull("this test needs an IDE that hasn't answered", CheckLicense.isLicensed())
        val said = mutableListOf<String>()
        project.messageBus.connect(testRootDisposable).subscribe(Notifications.TOPIC, object : Notifications {
            override fun notify(notification: Notification) {
                said += notification.content
            }
        })
        LicenseNotice.request(project)
        assertEquals(emptyList<String>(), said)
    }

    fun `test it shows once when many threads ask at the same time`() {
        val shown = AtomicInteger()
        val notice = OnceNotice({ true }) { shown.incrementAndGet() }
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(8)
        val p: Project = project
        repeat(8) { pool.execute { start.await(); repeat(100) { notice.request(p) } } }
        start.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        assertEquals(1, shown.get())
    }
}
