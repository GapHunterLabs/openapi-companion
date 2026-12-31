package dev.gaphunter.openapicompanion.usage

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.io.IOException

/** The search in the files that are too large for the IDE to index, on its own. The deletion test covers it in use. */
class LargeFilesTest : BasePlatformTestCase() {

    fun `test a very large file that can't be read counts as a use`() {
        myFixture.addFileToProject("large.yaml", "x: 1\n" + "# padding padding padding padding padding padding\n".repeat(60_000))
        assertFalse("it can be read", ProjectRefTextSearch(project).isReferencedInLargeFiles("components/schemas", "A"))
        assertTrue("it can't", ProjectRefTextSearch(project) { throw IOException("locked") }.isReferencedInLargeFiles("components/schemas", "A"))
    }
}
