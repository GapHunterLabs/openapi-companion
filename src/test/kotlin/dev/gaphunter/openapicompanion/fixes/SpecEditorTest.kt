package dev.gaphunter.openapicompanion.fixes

import com.intellij.openapi.progress.ProgressManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/** What the fixes share: work that can be cancelled, and names short enough for a menu. */
class SpecEditorTest : BasePlatformTestCase() {

    fun `test the result of the work, unless it is cancelled`() {
        assertEquals("done", SpecEditor.compute(project, "Work") { "done" })
        val late = SpecEditor.compute(project, "Work") {
            ProgressManager.getInstance().progressIndicator.cancel()
            "done"
        }
        assertNull("cancelled when it was about to end", late)
    }

    fun `test a name is cut in the middle from 61 characters on`() {
        val whole = "a".repeat(30) + "b".repeat(30)
        assertEquals("", SpecEditor.shorten(""))
        assertEquals(whole, SpecEditor.shorten(whole))
        assertEquals("a".repeat(30) + "..." + "b".repeat(30), SpecEditor.shorten(whole.replaceFirst("ab", "axb")))
    }
}
