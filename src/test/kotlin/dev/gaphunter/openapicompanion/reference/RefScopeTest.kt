package dev.gaphunter.openapicompanion.reference

import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.psi.PsiManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Ctrl+Click on a `$ref` stays inside the project: a relative path that climbs out of it, an absolute path and a
 * `file://` URI never open a file, in any spelling. Every target here exists, so each check could fail.
 */
class RefScopeTest : BasePlatformTestCase() {

    private val d = "$"
    private val outside by lazy { OutsideProjectFiles(myFixture, testRootDisposable) }

    override fun tearDown() {
        try {
            outside.deleteAll()
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    /** Whether Ctrl+Click on [ref], written in a spec at [path], goes anywhere. */
    private fun resolves(path: String, ref: String): Boolean {
        val text = "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: '$ref'\n"
        val file = myFixture.addFileToProject(path, text)
        myFixture.configureFromExistingVirtualFile(file.virtualFile)
        val offset = text.indexOf(ref) + 2
        val element = myFixture.file.findElementAt(offset)
        return !OpenApiGotoDeclarationHandler(isLicensed = { true }).getGotoDeclarationTargets(element, offset, myFixture.editor).isNullOrEmpty()
    }

    fun `test a ref inside the project resolves, through dot dot too`() {
        myFixture.addFileToProject("shared/in.yaml", "A:\n  type: object\n")
        assertTrue("down", resolves("spec.yaml", "shared/in.yaml#/A"))
        assertTrue("up and down", resolves("api/spec.yaml", "../shared/in.yaml#/A"))
        assertTrue("dot first", resolves("api/spec2.yaml", "./../shared/in.yaml#/A"))
        assertTrue("percent-encoded dots", resolves("api/spec3.yaml", "%2E%2E/shared/in.yaml#/A"))
    }

    fun `test a ref never climbs out of the project`() {
        outside.inMemory("elsewhere", "s.yaml", "A:\n  type: object\n")
        assertFalse("dot dot", resolves("spec.yaml", "../elsewhere/s.yaml#/A"))
        assertFalse("percent-encoded dots", resolves("spec2.yaml", "%2E%2E/elsewhere/s.yaml#/A"))
        assertFalse("backslashes", resolves("spec3.yaml", "..\\elsewhere\\s.yaml#/A"))
        assertFalse("a whole file", resolves("spec4.yaml", "../elsewhere/s.yaml"))
        assertFalse("deeper first", resolves("api/v1/spec.yaml", "../../../elsewhere/s.yaml#/A"))
    }

    fun `test a ref never opens a file by an absolute path or a file URI`() {
        val path = outside.onDisk("s.yaml", "A:\n  type: object\n")
        assertNotNull("the file is there", LocalFileSystem.getInstance().findFileByPath(path))
        assertFalse("absolute path", resolves("spec.yaml", "$path#/A"))
        assertFalse("file URI", resolves("spec2.yaml", OutsideProjectFiles.fileUri(path) + "#/A"))
        assertFalse("upper-case scheme", resolves("spec3.yaml", "FILE" + OutsideProjectFiles.fileUri(path).removePrefix("file") + "#/A"))
        assertFalse("percent-encoded first character", resolves("spec4.yaml", OutsideProjectFiles.encodeFirst(path) + "#/A"))
    }

    /**
     * The platform's own lookup would find `pet.yaml` next to the spec for each of these, so only the rule on what a
     * relative path is says no. The file is in the project: this is about the spelling, not about where it points.
     */
    fun `test a path that isn't relative doesn't resolve, even to a file next to the spec`() {
        myFixture.addFileToProject("pet.yaml", "A:\n  type: object\n")
        assertTrue("the file is there", resolves("spec.yaml", "pet.yaml#/A"))
        assertFalse("a leading slash", resolves("spec2.yaml", "/pet.yaml#/A"))
        assertFalse("a leading backslash", resolves("spec3.yaml", "\\pet.yaml#/A"))
        assertFalse("a scheme", resolves("spec4.yaml", "file:pet.yaml#/A"))
        assertFalse("a percent-encoded slash", resolves("spec5.yaml", "%2Fpet.yaml#/A"))
    }

    /** A spec outside the project (opened on its own) can still use the files below its own folder, and no others. */
    fun `test a file outside the project resolves refs below its own folder only`() {
        val spec = outside.inMemory("standalone", "spec.yaml", "openapi: 3.0.3\npaths: {}\n")
        outside.inMemory("standalone", "models/m.yaml", "M:\n  type: object\n")
        myFixture.addFileToProject("inside.yaml", "I:\n  type: object\n")
        val from = PsiManager.getInstance(project).findFile(spec)!!
        assertNotNull("below its folder", OpenApiRefTarget.resolve(from, "models/m.yaml#/M"))
        assertNotNull("its own fragment", OpenApiRefTarget.resolve(from, "#/paths"))
        assertNull("up into the project", OpenApiRefTarget.resolve(from, "../${outside.sourceRootName}/inside.yaml#/I"))
    }
}
