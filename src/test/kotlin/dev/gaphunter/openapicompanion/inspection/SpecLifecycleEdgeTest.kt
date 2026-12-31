package dev.gaphunter.openapicompanion.inspection

import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.gaphunter.openapicompanion.reference.OpenApiGotoDeclarationHandler
import org.jetbrains.yaml.psi.YAMLKeyValue
import org.jetbrains.yaml.psi.YAMLScalar

/**
 * A spec while it's being edited: referenced files renamed or moved, the version header changed, a license bought or
 * lost between two uses, and what the unused-component check offers (and doesn't) on shared names.
 */
class SpecLifecycleEdgeTest : BasePlatformTestCase() {

    private val d = "$"

    private fun navigate(licensed: () -> Boolean = { true }): String? {
        val ref = PsiTreeUtil.findChildrenOfType(myFixture.file, YAMLScalar::class.java)
            .first { (it.parent as? YAMLKeyValue)?.keyText == "${d}ref" }
        val targets = OpenApiGotoDeclarationHandler(isLicensed = licensed)
            .getGotoDeclarationTargets(ref.firstChild ?: ref, ref.textOffset, myFixture.editor)
        val e = targets?.singleOrNull() ?: return null
        return "${e.containingFile.name}:${(e.parent as? YAMLKeyValue)?.keyText}"
    }

    private fun openSpecReferencingPet() {
        myFixture.configureByText("api.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: 'schemas/pet.yaml#/Pet'\n")
    }

    fun `test a renamed referenced file leaves the ref unresolved, without errors`() {
        val pet = myFixture.addFileToProject("schemas/pet.yaml", "Pet:\n  type: object\n").virtualFile
        openSpecReferencingPet()
        assertEquals("pet.yaml:Pet", navigate())
        WriteAction.runAndWait<Throwable> { pet.rename(this, "animal.yaml") }
        assertNull(navigate())
        myFixture.doHighlighting()
    }

    fun `test a moved referenced file leaves the ref unresolved, without errors`() {
        val pet = myFixture.addFileToProject("schemas/pet.yaml", "Pet:\n  type: object\n").virtualFile
        val other = myFixture.addFileToProject("archive/keep.txt", "").virtualFile.parent
        openSpecReferencingPet()
        assertEquals("pet.yaml:Pet", navigate())
        WriteAction.runAndWait<Throwable> { pet.move(this, other) }
        assertNull(navigate())
        myFixture.doHighlighting()
    }

    /** The license is asked on every use: a purchase or an expiry counts at the next click, not after a restart. */
    fun `test the license is asked on every use`() {
        myFixture.addFileToProject("schemas/pet.yaml", "Pet:\n  type: object\n")
        openSpecReferencingPet()
        var licensed = false
        var calls = 0
        val check = { calls++; licensed }
        assertNull(navigate(check))
        licensed = true
        assertEquals("pet.yaml:Pet", navigate(check))
        licensed = false
        assertNull(navigate(check))
        assertEquals(3, calls)
    }

    /** OAS 3.2 rules (dataValue) start applying as soon as the header says 3.2, without reopening the file. */
    fun `test changing the version header changes the rules in place`() {
        myFixture.enableInspections(OpenApiYamlExampleSchemaInspection { true })
        myFixture.configureByText("api.yaml", """
            openapi: 3.1.0
            paths:
              /n:
                get:
                  responses:
                    '200':
                      description: ok
                      content:
                        application/json:
                          schema:
                            type: integer
                          examples:
                            one:
                              dataValue: abc
        """.trimIndent() + "\n")
        fun findings() = myFixture.doHighlighting().filter { it.description != null && "abc" in myFixture.editor.document.getText(com.intellij.openapi.util.TextRange(it.startOffset, it.endOffset)) }
        assertEquals("3.1 has no dataValue", 0, findings().size)
        WriteCommandAction.runWriteCommandAction(project) {
            val doc = myFixture.editor.document
            val at = doc.text.indexOf("3.1.0")
            doc.replaceString(at, at + 5, "3.2.0")
        }
        assertEquals("3.2 checks dataValue", 1, findings().size)
    }

    /** Documented: two files declaring the same component name share their references, so neither is flagged. */
    fun `test the same component name in two specs shares its references`() {
        myFixture.enableInspections(OpenApiYamlUnusedComponentInspection { true })
        myFixture.addFileToProject("orders.yaml", "openapi: 3.0.3\npaths:\n  /o:\n    get:\n      responses:\n        '200':\n          description: ok\n          content:\n            application/json:\n              schema:\n                ${d}ref: '#/components/schemas/Money'\ncomponents:\n  schemas:\n    Money:\n      type: object\n")
        myFixture.configureByText("billing.yaml", "openapi: 3.0.3\npaths: {}\ncomponents:\n  schemas:\n    Money:\n      type: object\n")
        assertEquals(emptyList<String>(), myFixture.doHighlighting().mapNotNull { it.description }.filter { it.startsWith("Potentially unused component") })
    }

    /** A consumer in another repository can't be seen: a component is deleted one by one, by name, never all at once. */
    fun `test the only fix that deletes an unused component names it`() {
        myFixture.enableInspections(OpenApiYamlUnusedComponentInspection { true })
        myFixture.configureByText("api.yaml", "openapi: 3.0.3\npaths: {}\ncomponents:\n  schemas:\n    Lonely:\n      type: object\n")
        val flagged = myFixture.doHighlighting().filter { it.description?.startsWith("Potentially unused component") == true }
        assertEquals(1, flagged.size)
        val fixes = myFixture.getAllQuickFixes().map { it.text }
        assertEquals(listOf("Delete unused component 'Lonely'"), fixes.filter { it.contains("delete", ignoreCase = true) || it.contains("remove", ignoreCase = true) })
    }
}
