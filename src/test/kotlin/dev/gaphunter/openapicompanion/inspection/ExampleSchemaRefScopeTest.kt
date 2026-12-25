package dev.gaphunter.openapicompanion.inspection

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.gaphunter.openapicompanion.reference.OutsideProjectFiles

/**
 * The example check reads a schema `$ref` by the same rule as Ctrl+Click: a file name is percent-decoded, and the
 * file must be inside the project. A schema outside it is never read, so none of its values can show in a message.
 */
class ExampleSchemaRefScopeTest : BasePlatformTestCase() {

    private val d = "$"
    private val outside by lazy { OutsideProjectFiles(myFixture, testRootDisposable) }
    private val status = "Status:\n  enum: [a]\n"
    private val finding = "'example' doesn't match its schema: 'b' is not one of the allowed values: 'a'"

    override fun setUp() {
        super.setUp()
        myFixture.enableInspections(OpenApiYamlExampleSchemaInspection { true }, OpenApiJsonExampleSchemaInspection { true })
    }

    override fun tearDown() {
        try {
            outside.deleteAll()
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    /** The example check's findings for a response whose schema is [ref] and whose example is `b`. */
    private fun findings(path: String, ref: String): Set<String> {
        val text = "openapi: 3.0.3\npaths:\n  /x:\n    get:\n      responses:\n        '200':\n          description: ok\n" +
            "          content:\n            application/json:\n              schema:\n                ${d}ref: '$ref'\n" +
            "              example: b\n"
        myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject(path, text).virtualFile)
        return myFixture.doHighlighting().mapNotNull { it.description }.filter { "doesn't match its schema" in it }.toSet()
    }

    fun `test a schema in the project is read, by a relative or a percent-encoded name`() {
        myFixture.addFileToProject("shared/status.yaml", status)
        myFixture.addFileToProject("api/my schema.yaml", status)
        assertEquals("same folder", setOf(finding), findings("shared/spec.yaml", "status.yaml#/Status"))
        assertEquals("up and down", setOf(finding), findings("api/a.yaml", "../shared/status.yaml#/Status"))
        assertEquals("percent-encoded space", setOf(finding), findings("api/b.yaml", "my%20schema.yaml#/Status"))
    }

    fun `test a malformed file name reads nothing`() {
        myFixture.addFileToProject("api/my schema.yaml", status)
        assertEquals("a byte that isn't UTF-8", emptySet<String>(), findings("api/c.yaml", "my%FFschema.yaml#/Status"))
        assertEquals("a broken escape", emptySet<String>(), findings("api/d.yaml", "my%2schema.yaml#/Status"))
    }

    fun `test a schema outside the project is never read`() {
        outside.inMemory("elsewhere", "status.yaml", status)
        val path = outside.onDisk("status.yaml", status)
        assertEquals("dot dot", emptySet<String>(), findings("a.yaml", "../elsewhere/status.yaml#/Status"))
        assertEquals("percent-encoded dots", emptySet<String>(), findings("b.yaml", "%2E%2E/elsewhere/status.yaml#/Status"))
        assertEquals("absolute path", emptySet<String>(), findings("c.yaml", "$path#/Status"))
        assertEquals("file URI", emptySet<String>(), findings("e.yaml", OutsideProjectFiles.fileUri(path) + "#/Status"))
    }
}
