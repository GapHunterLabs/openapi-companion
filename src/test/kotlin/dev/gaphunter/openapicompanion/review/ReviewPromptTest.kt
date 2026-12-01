package dev.gaphunter.openapicompanion.review

import com.intellij.ide.util.PropertiesComponent
import com.intellij.notification.Notification
import com.intellij.notification.Notifications
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.ui.UIUtil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The rating prompt: once, after ten distinct findings, never again once shown or answered. */
class ReviewPromptTest : BasePlatformTestCase() {
    private val seenKey = "dev.gaphunter.openapicompanion.review.seenFindingHashes"
    private val legacyKey = "dev.gaphunter.openapicompanion.review.seenFindings"
    private val answeredKey = "dev.gaphunter.openapicompanion.review.answered"
    private val shown = mutableListOf<Notification>()
    private val saved = HashMap<String, Any?>()

    override fun setUp() {
        super.setUp()
        val p = PropertiesComponent.getInstance()
        saved[seenKey] = p.getList(seenKey)
        saved[answeredKey] = p.getValue(answeredKey)
        saved[legacyKey] = p.getList(legacyKey)
        p.setList(seenKey, null)
        p.setList(legacyKey, null)
        p.unsetValue(answeredKey)
        project.messageBus.connect(testRootDisposable).subscribe(Notifications.TOPIC, object : Notifications {
            override fun notify(notification: Notification) {
                if (notification.groupId == "OpenAPI Companion") synchronized(shown) { shown += notification }
            }
        })
    }

    override fun tearDown() {
        try {
            val p = PropertiesComponent.getInstance()
            @Suppress("UNCHECKED_CAST")
            p.setList(seenKey, saved[seenKey] as List<String>?)
            @Suppress("UNCHECKED_CAST")
            p.setList(legacyKey, saved[legacyKey] as List<String>?)
            p.setValue(answeredKey, saved[answeredKey] as String?)
        } finally {
            super.tearDown()
        }
    }

    private fun hits(from: Int, count: Int) = (from until from + count).forEach { ReviewPrompt.recordHit(project, "file.yaml:$it:#/x") }

    fun `test the tenth distinct finding shows the prompt once`() {
        hits(0, 9)
        assertEquals(0, shown.size)
        hits(9, 1)
        assertEquals(1, shown.size)
        hits(10, 30)
        assertEquals(1, shown.size)
    }

    fun `test the same finding seen again doesn't count`() {
        repeat(30) { ReviewPrompt.recordHit(project, "file.yaml:1:#/x") }
        assertEquals(0, shown.size)
    }

    fun `test the stored keys are fingerprints, not paths`() {
        ReviewPrompt.recordHit(project, "C:/Users/someone/api/orders.yaml:12:#/components/schemas/Order")
        val stored = PropertiesComponent.getInstance().getList(seenKey).orEmpty()
        assertEquals(1, stored.size)
        assertFalse(stored.single(), stored.single().contains("someone") || stored.single().contains("orders"))
        assertTrue(stored.single().matches(Regex("[0-9a-f]{16}")))
    }

    fun `test an answered install is never asked`() {
        PropertiesComponent.getInstance().setValue(answeredKey, true)
        hits(0, 20)
        assertEquals(0, shown.size)
    }

    /**
     * Up to 2026.4.0 the counter kept raw "path:line:ref" keys with setList. Since 2026.4.1 the release notes say the
     * plugin deletes that list; it has to be gone after the first finding, answered or not.
     */
    fun `test the old list of file paths is deleted`() {
        for (answered in listOf(false, true)) {
            val p = PropertiesComponent.getInstance()
            p.setList(legacyKey, listOf("C:/Users/someone/api/orders.yaml:12:#/components/schemas/Order"))
            p.setValue(answeredKey, answered)
            ReviewPrompt.recordHit(project, "file.yaml:1:#/x")
            assertNull("answered=$answered: the old list of paths is still stored", p.getList(legacyKey))
        }
    }

    /** The same legacy name holding a plain value instead of a list is removed too. */
    fun `test the old key stored as a plain value is deleted`() {
        val p = PropertiesComponent.getInstance()
        p.setValue(legacyKey, "C:/Users/someone/api/orders.yaml:12")
        ReviewPrompt.recordHit(project, "file.yaml:1:#/x")
        assertNull(p.getValue(legacyKey))
        assertNull(p.getList(legacyKey))
    }

    /** Nothing to delete: no legacy entry is created by the cleanup itself. */
    fun `test the cleanup creates nothing when there is no old list`() {
        val p = PropertiesComponent.getInstance()
        ReviewPrompt.recordHit(project, "file.yaml:1:#/x")
        assertNull(p.getList(legacyKey))
        assertNull(p.getValue(legacyKey))
    }

    private fun seed(count: Int) =
        PropertiesComponent.getInstance().setList(seenKey, (0 until count).map { "%016x".format(it) })

    fun `test with nine stored findings the next new one prompts`() {
        seed(9)
        ReviewPrompt.recordHit(project, "file.yaml:1:#/x")
        assertEquals(1, shown.size)
    }

    fun `test just below the cap a new finding is still stored`() {
        seed(499)
        ReviewPrompt.recordHit(project, "file.yaml:1:#/x")
        assertEquals(500, PropertiesComponent.getInstance().getList(seenKey)!!.size)
        assertEquals(0, shown.size)
    }

    fun `test at the cap a new finding is not stored and nothing is reset`() {
        seed(500)
        ReviewPrompt.recordHit(project, "file.yaml:1:#/x")
        assertEquals(500, PropertiesComponent.getInstance().getList(seenKey)!!.size)
        assertEquals(0, shown.size)
    }

    /** A list longer than the cap (written by an older version) is left alone and never restarts the count. */
    fun `test above the cap nothing is reset and no prompt shows`() {
        seed(520)
        hits(0, 30)
        assertEquals(520, PropertiesComponent.getInstance().getList(seenKey)!!.size)
        assertEquals(0, shown.size)
    }

    /** A large project passes the cap on tracked findings: the stored list stays bounded and the prompt doesn't return. */
    fun `test passing the cap keeps the list bounded and asks only once`() {
        hits(0, 10)
        assertEquals(1, shown.size)
        hits(10, 600)
        assertEquals(1, shown.size)
        assertTrue(PropertiesComponent.getInstance().getList(seenKey).orEmpty().size <= 500)
    }

    /** Annotators run in parallel: ten findings reported at once still show exactly one prompt. */
    fun `test ten threads at once show exactly one prompt`() {
        repeat(20) { round ->
            synchronized(shown) { shown.clear() }
            PropertiesComponent.getInstance().setList(seenKey, null)
            val start = CountDownLatch(1)
            val pool = Executors.newFixedThreadPool(10)
            try {
                repeat(10) { i -> pool.submit { start.await(); ReviewPrompt.recordHit(project, "r$round:$i") } }
                start.countDown()
                pool.shutdown()
                assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS))
            } finally {
                pool.shutdownNow()
            }
            UIUtil.dispatchAllInvocationEvents()
            assertEquals("round $round: counted", 10, PropertiesComponent.getInstance().getList(seenKey).orEmpty().size)
            assertEquals("round $round: prompts", 1, synchronized(shown) { shown.size })
        }
    }
}
