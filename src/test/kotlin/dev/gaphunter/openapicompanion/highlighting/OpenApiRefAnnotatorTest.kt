package dev.gaphunter.openapicompanion.highlighting

import com.intellij.lang.annotation.Annotation
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.testFramework.fixtures.CodeInsightTestUtil

/**
 * The warning on a `$ref` that doesn't resolve, with the license given or not: its text, severity and range, the
 * Swagger 2.0 / OpenAPI 3 convention hint, what counts towards the rating prompt, and how often the license is asked.
 * The annotator runs directly on every element of the file, with the license and the counter injected.
 */
class OpenApiRefAnnotatorTest : BasePlatformTestCase() {

    private val d = "$"
    private val hits = mutableListOf<String>()
    private var licenseCalls = 0

    private var licensed = true

    private fun register(licensed: Boolean) {
        this.licensed = licensed
    }

    private fun annotate(): List<Annotation> {
        val annotator = OpenApiRefAnnotator(isLicensed = { licenseCalls++; licensed }, recordHit = { _, key -> hits += key })
        val elements = PsiTreeUtil.collectElements(myFixture.file) { true }
        return CodeInsightTestUtil.testAnnotator(annotator, *elements)
    }

    private fun broken(): List<Annotation> = annotate().filter { it.message.startsWith("Cannot resolve reference") }

    private fun textOf(a: Annotation) = myFixture.editor.document.getText(com.intellij.openapi.util.TextRange(a.startOffset, a.endOffset))

    // ---------- the message (licensed) ----------

    fun `test a missing file is reported with the ref as written`() {
        register(licensed = true)
        myFixture.configureByText("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: 'missing.yaml#/Pet'\n")
        val info = broken().single()
        assertEquals("Cannot resolve reference 'missing.yaml#/Pet'", info.message)
        assertEquals(HighlightSeverity.WARNING, info.severity)
        assertEquals("'missing.yaml#/Pet'", textOf(info))
    }

    fun `test a missing fragment in an existing file is reported`() {
        register(licensed = true)
        myFixture.addFileToProject("models.json", "{\"Pet\": {}}")
        myFixture.configureByText("api.json", "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"R\": {\"${d}ref\": \"models.json#/Cat\"}}}}")
        assertEquals(listOf("Cannot resolve reference 'models.json#/Cat'"), broken().map { it.message })
    }

    fun `test an OpenAPI 3 document using the Swagger 2 path gets the convention hint`() {
        register(licensed = true)
        myFixture.configureByText("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    Pet: {}\n    R:\n      ${d}ref: '#/definitions/Pet'\n")
        val message = broken().single().message
        assertTrue(message, message.startsWith("Cannot resolve reference '#/definitions/Pet' -- it uses the Swagger 2.0"))
    }

    fun `test a Swagger 2 document using the OpenAPI 3 path gets the convention hint`() {
        register(licensed = true)
        myFixture.configureByText("api.json", "{\"swagger\": \"2.0\", \"definitions\": {\"Pet\": {}, \"R\": {\"${d}ref\": \"#/components/schemas/Pet\"}}}")
        val message = broken().single().message
        assertTrue(message, message.contains("uses the OpenAPI 3.x '#/components/schemas/...' convention"))
    }

    /** A fragment has no version of its own, so there's no convention to compare: the plain message. */
    fun `test a broken ref in a fragment gets the plain message`() {
        register(licensed = true)
        myFixture.addFileToProject("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    O:\n      ${d}ref: 'order.yaml#/Order'\n")
        myFixture.configureByText("order.yaml", "Order:\n  ${d}ref: '#/definitions/Item'\n")
        assertEquals(listOf("Cannot resolve reference '#/definitions/Item'"), broken().map { it.message })
    }

    fun `test a ref that resolves gets no warning and counts nothing`() {
        register(licensed = true)
        myFixture.configureByText("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    Pet: {}\n    R:\n      ${d}ref: '#/components/schemas/Pet'\n")
        assertEquals(emptyList<Annotation>(), broken())
        assertEquals(emptyList<String>(), hits)
    }

    // ---------- without a license ----------

    fun `test without a license no ref is called broken and nothing counts`() {
        register(licensed = false)
        myFixture.configureByText("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: 'missing.yaml#/Pet'\n")
        val infos = annotate()
        assertEquals(emptyList<Annotation>(), infos.filter { it.message.startsWith("Cannot resolve reference") })
        val license = infos.filter { it.message == "OpenAPI Companion: license required to resolve \$ref values" }
        assertEquals(1, license.size)
        assertEquals("'missing.yaml#/Pet'", textOf(license.single()))
        assertTrue(license.all { it.severity == HighlightSeverity.WEAK_WARNING })
        assertEquals(emptyList<String>(), hits)
    }

    // ---------- what counts, and how often the license is asked ----------

    fun `test each broken ref counts once per pass, keyed by line and ref`() {
        register(licensed = true)
        myFixture.configureByText("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      ${d}ref: 'a.yaml'\n    B:\n      ${d}ref: '#/nope'\n    C: {}\n")
        broken()
        assertEquals(2, hits.size)
        assertTrue(hits.toString(), hits[0].endsWith(":5:a.yaml") && hits[1].endsWith(":7:#/nope"))
    }

    fun `test the license is asked once per ref`() {
        register(licensed = true)
        myFixture.configureByText("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    P: {}\n    A:\n      ${d}ref: '#/components/schemas/P'\n    B:\n      ${d}ref: 'missing.yaml'\n")
        broken()
        assertEquals(2, licenseCalls)
    }

    fun `test a file that isn't part of a spec isn't looked at`() {
        register(licensed = true)
        myFixture.configureByText("person.schema.json", "{\"properties\": {\"a\": {\"${d}ref\": \"missing.json\"}}}")
        assertEquals(emptyList<Annotation>(), broken())
        assertEquals(0, licenseCalls)
    }

    /** plugin.xml instantiates the class by name: the no-argument constructor must exist. */
    fun `test the registered class has a no-argument constructor`() {
        OpenApiRefAnnotator::class.java.getConstructor().newInstance()
    }
}
