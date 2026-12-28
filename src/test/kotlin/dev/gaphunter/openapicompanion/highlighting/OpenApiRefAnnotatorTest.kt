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
        assertEquals(
            "Cannot resolve reference '#/definitions/Pet': it uses the Swagger 2.0 '#/definitions/...' convention, " +
                "but this is an OpenAPI 3.x document, where schemas live under '#/components/schemas/...'",
            message,
        )
    }

    fun `test a Swagger 2 document using the OpenAPI 3 path gets the convention hint`() {
        register(licensed = true)
        myFixture.configureByText("api.json", "{\"swagger\": \"2.0\", \"definitions\": {\"Pet\": {}, \"R\": {\"${d}ref\": \"#/components/schemas/Pet\"}}}")
        val message = broken().single().message
        assertEquals(
            "Cannot resolve reference '#/components/schemas/Pet': it uses the OpenAPI 3.x '#/components/schemas/...' " +
                "convention, but this is a Swagger 2.0 document, where schemas live under '#/definitions/...'",
            message,
        )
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

    fun `test a ref into an existing file of the other format gets no warning`() {
        register(licensed = true)
        myFixture.addFileToProject("shared/address.json", "{\"Address\": {\"type\": \"object\"}}")
        myFixture.configureByText("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      ${d}ref: 'shared/address.json#/Address'\n")
        assertEquals(emptyList<Annotation>(), broken())
        assertEquals(emptyList<String>(), hits)
    }

    fun `test a ref into the other format with a missing fragment is still reported`() {
        register(licensed = true)
        myFixture.addFileToProject("shared/money.yaml", "Money:\n  type: object\n")
        myFixture.configureByText("api.json",
            "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"M\": {\"${d}ref\": \"shared/money.yaml#/Cash\"}}}}")
        assertEquals(listOf("Cannot resolve reference 'shared/money.yaml#/Cash'"), broken().map { it.message })
        assertEquals(1, hits.size)
    }

    /**
     * Only a relative path resolves. The same existing file of the project, named by its absolute path, by its URL
     * (`temp://` in the test file system, `file://` on disk) or by a drive path, gets the warning.
     */
    fun `test an absolute path into the project is reported and the relative path is not`() {
        register(licensed = true)
        val target = myFixture.addFileToProject("shared/pet.yaml", "Pet:\n  type: object\n").virtualFile
        myFixture.configureByText("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: 'shared/pet.yaml#/Pet'\n")
        assertEquals("relative", emptyList<Annotation>(), broken())
        for (ref in listOf(target.path + "#/Pet", target.url + "#/Pet", "C:" + target.path + "#/Pet")) {
            myFixture.configureByText("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: '$ref'\n")
            assertEquals(ref, listOf("Cannot resolve reference '$ref'"), broken().map { it.message })
        }
    }

    // ---------- remote refs ----------

    /** Nothing is fetched over the network, so a remote ref is left alone: not called broken, and not counted. */
    fun `test a remote ref gets no annotation and counts nothing`() {
        register(licensed = true)
        for (ref in listOf("https://example.com/s.yaml#/A", "http://example.com/s.yaml", "HTTPS://EXAMPLE.COM/s.json#/A", "//example.com/s.yaml#/A")) {
            hits.clear()
            myFixture.configureByText("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: '$ref'\n")
            assertEquals(ref, emptyList<String>(), annotate().map { it.message })
            assertEquals(ref, emptyList<String>(), hits)
        }
    }

    fun `test a local ref that only looks remote is still reported`() {
        register(licensed = true)
        for (ref in listOf("./missing.yaml", "http.yaml#/A", "file:///tmp/s.yaml#/A", "/https://x", "missing%zz.yaml")) {
            hits.clear()
            myFixture.configureByText("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: '$ref'\n")
            assertEquals(ref, listOf("Cannot resolve reference '$ref'"), broken().map { it.message })
            assertEquals(ref, 1, hits.size)
        }
    }

    // ---------- without a license ----------

    /** Without a license no ref is annotated at all: neither called broken nor marked one by one. Nothing counts. */
    fun `test without a license no ref is annotated and nothing counts`() {
        register(licensed = false)
        myFixture.configureByText("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    P: {}\n    R:\n      ${d}ref: 'missing.yaml#/Pet'\n    S:\n      ${d}ref: '#/components/schemas/P'\n")
        assertEquals(emptyList<String>(), annotate().map { it.message })
        assertEquals(emptyList<String>(), hits)
    }

    fun `test without a license the notice is asked for, and with one it isn't`() {
        var notices = 0
        val text = "openapi: 3.0.3\ncomponents:\n  schemas:\n    P: {}\n    R:\n      ${d}ref: 'missing.yaml#/Pet'\n    S:\n      ${d}ref: 'https://example.com/s.yaml'\n"
        myFixture.configureByText("api.yaml", text)
        val elements = PsiTreeUtil.collectElements(myFixture.file) { true }
        CodeInsightTestUtil.testAnnotator(OpenApiRefAnnotator(isLicensed = { false }, recordHit = { _, _ -> }, licenseNotice = { notices++ }), *elements)
        assertEquals("once per local ref; the remote one isn't asked", 1, notices)
        notices = 0
        CodeInsightTestUtil.testAnnotator(OpenApiRefAnnotator(isLicensed = { true }, recordHit = { _, _ -> }, licenseNotice = { notices++ }), *elements)
        assertEquals(0, notices)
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
