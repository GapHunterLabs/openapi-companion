package dev.gaphunter.openapicompanion.detection

import com.intellij.json.psi.JsonStringLiteral
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.IdempotenceChecker
import dev.gaphunter.openapicompanion.detection.OpenApiDetector.SpecVersion
import java.util.concurrent.atomic.AtomicInteger

/** A file's spec version is read once per version of its text, however many `$ref`s ask for it. */
class SpecFilesTest : BasePlatformTestCase() {

    private val d = "$"

    /**
     * In tests the platform recomputes a cached value now and then, to check it comes out the same. Each of those runs
     * would count as a scan here, so they're off for these tests.
     */
    override fun setUp() {
        super.setUp()
        IdempotenceChecker.disableRandomChecksUntil(testRootDisposable)
    }

    /** How many times [block] makes the detector scan a text. */
    private fun scans(block: () -> Unit): Int {
        val calls = AtomicInteger()
        val real = SpecFiles.detector
        SpecFiles.detector = { calls.incrementAndGet(); real(it) }
        try {
            block()
        } finally {
            SpecFiles.detector = real
        }
        return calls.get()
    }

    private fun replaceText(text: String) {
        WriteCommandAction.runWriteCommandAction(project) { myFixture.editor.document.setText(text) }
        PsiDocumentManager.getInstance(project).commitAllDocuments()
    }

    /** The header comes last, so every scan reads the whole text. */
    fun `test a spec with two thousand refs is scanned once`() {
        val schemas = (1..2000).joinToString(", ") { "\"S$it\": {\"${d}ref\": \"#/components/schemas/S${it % 2000 + 1}\"}" }
        val file = myFixture.configureByText("api.json", "{\"components\": {\"schemas\": {$schemas}}, \"paths\": {}, \"openapi\": \"3.0.3\"}")
        val count = scans {
            repeat(3) { assertEquals(SpecVersion.OPENAPI_3, SpecFiles.versionOf(file)) }
            for (literal in PsiTreeUtil.findChildrenOfType(file, JsonStringLiteral::class.java)) literal.references.forEach { it.resolve() }
        }
        assertEquals(1, count)
    }

    fun `test the answer follows every edit of the file`() {
        val file = myFixture.configureByText("api.yaml", "openapi: 3.0.3\npaths: {}\n")
        assertEquals(SpecVersion.OPENAPI_3, SpecFiles.versionOf(file))
        replaceText("swagger: '2.0'\npaths: {}\n")
        assertEquals(SpecVersion.SWAGGER_2, SpecFiles.versionOf(myFixture.file))
        replaceText("paths: {}\n")
        assertNull(SpecFiles.versionOf(myFixture.file))
        assertEquals("a file that isn't a spec is remembered too", 0, scans { repeat(3) { SpecFiles.versionOf(myFixture.file) } })
        replaceText("openapi: 3.1.0\npaths: {}\n")
        assertEquals(SpecVersion.OPENAPI_3, SpecFiles.versionOf(myFixture.file))
    }
}
