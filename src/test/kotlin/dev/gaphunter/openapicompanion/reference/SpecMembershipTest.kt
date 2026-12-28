package dev.gaphunter.openapicompanion.reference

import com.intellij.json.psi.JsonProperty
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.testFramework.fixtures.CodeInsightTestUtil
import dev.gaphunter.openapicompanion.highlighting.OpenApiRefAnnotator
import org.jetbrains.yaml.psi.YAMLKeyValue

/**
 * Which files count as part of a spec: the spec itself, and fragments a spec reaches through file `$ref`s. Anything
 * else with a `$ref` key (a standalone JSON Schema, a fragment nobody uses) is left alone.
 */
class SpecMembershipTest : BasePlatformTestCase() {

    private val d = "$"

    private fun target(path: String, text: String): String? {
        val offset = text.indexOf("<caret>")
        require(offset >= 0)
        val file = myFixture.addFileToProject(path, text.replace("<caret>", ""))
        myFixture.configureFromExistingVirtualFile(file.virtualFile)
        return navigateAt(offset)
    }

    private fun navigateAt(offset: Int): String? {
        val element = myFixture.file.findElementAt(offset)
        val targets = OpenApiGotoDeclarationHandler(isLicensed = { true }).getGotoDeclarationTargets(element, offset, myFixture.editor)
        return targets?.singleOrNull()?.let(::describe)
    }

    private fun describe(e: PsiElement): String {
        val key = (e as? YAMLKeyValue)?.keyText ?: (e.parent as? YAMLKeyValue)?.keyText ?: (e.parent as? JsonProperty)?.name
        return "${e.containingFile.name}:${key ?: "<root>"}"
    }

    private fun spec(path: String, ref: String) =
        myFixture.addFileToProject(path, "openapi: 3.0.3\npaths: {}\ncomponents:\n  schemas:\n    Root:\n      ${d}ref: '$ref'\n")

    private val orderWithItemRef = "Order:\n  type: object\n  properties:\n    item:\n      ${d}ref: 'item.yaml#/It<caret>em'\n"

    fun `test a fragment used by a spec navigates`() {
        spec("api.yaml", "schemas/order.yaml#/Order")
        myFixture.addFileToProject("schemas/item.yaml", "Item:\n  type: object\n")
        assertEquals("item.yaml:Item", target("schemas/order.yaml", orderWithItemRef))
    }

    fun `test a json fragment used by a json spec navigates`() {
        myFixture.addFileToProject("api.json", "{\"openapi\": \"3.0.3\", \"paths\": {}, \"components\": {\"schemas\": {\"C\": {\"${d}ref\": \"schemas/cart.json#/Cart\"}}}}")
        myFixture.addFileToProject("schemas/line.json", "{\"Line\": {\"type\": \"object\"}}")
        assertEquals("line.json:Line", target("schemas/cart.json",
            "{\"Cart\": {\"properties\": {\"line\": {\"${d}ref\": \"line.json#/Li<caret>ne\"}}}}"))
    }

    fun `test a fragment reached through other fragments navigates`() {
        spec("api.yaml", "a/one.yaml#/X")
        myFixture.addFileToProject("a/one.yaml", "X:\n  ${d}ref: '../b/two.yaml#/Y'\n")
        myFixture.addFileToProject("b/two.yaml", "Y:\n  ${d}ref: './three/order.yaml#/Order'\n")
        myFixture.addFileToProject("b/three/item.yaml", "Item:\n  type: object\n")
        assertEquals("item.yaml:Item", target("b/three/order.yaml", orderWithItemRef))
    }

    // ---------- what is not part of a spec ----------

    /** A spec reaches a fragment only by a ref Ctrl+Click would follow, so not by climbing out of the project. */
    fun `test a fragment outside the project isn't part of the spec that climbs out to it`() {
        val outside = OutsideProjectFiles(myFixture, testRootDisposable)
        try {
            spec("api.yaml", "../elsewhere/order.yaml#/Order")
            outside.inMemory("elsewhere", "item.yaml", "Item:\n  type: object\n")
            val text = orderWithItemRef
            val order = outside.inMemory("elsewhere", "order.yaml", text.replace("<caret>", ""))
            myFixture.configureFromExistingVirtualFile(order)
            assertNull(navigateAt(text.indexOf("<caret>")))
        } finally {
            outside.deleteAll()
        }
    }

    fun `test a fragment no spec uses doesn't navigate`() {
        myFixture.addFileToProject("schemas/item.yaml", "Item:\n  type: object\n")
        assertNull(target("schemas/order.yaml", orderWithItemRef))
    }

    fun `test a fragment used only by a file that isn't a spec doesn't navigate`() {
        myFixture.addFileToProject("config.yaml", "settings:\n  ${d}ref: 'schemas/order.yaml#/Order'\n")
        myFixture.addFileToProject("schemas/item.yaml", "Item:\n  type: object\n")
        assertNull(target("schemas/order.yaml", orderWithItemRef))
    }

    fun `test a spec naming the file only in a remote ref doesn't count`() {
        spec("api.yaml", "https://example.com/schemas/order.yaml#/Order")
        myFixture.addFileToProject("schemas/item.yaml", "Item:\n  type: object\n")
        assertNull(target("schemas/order.yaml", orderWithItemRef))
    }

    fun `test a spec pointing at a different file with the same name doesn't count`() {
        spec("api.yaml", "other/order.yaml#/Order")
        myFixture.addFileToProject("other/order.yaml", "Order: {}\n")
        myFixture.addFileToProject("schemas/item.yaml", "Item:\n  type: object\n")
        assertNull(target("schemas/order.yaml", orderWithItemRef))
    }

    fun `test fragments referencing each other without a spec end without a result`() {
        myFixture.addFileToProject("a.yaml", "A:\n  ${d}ref: 'b.yaml#/B'\n")
        myFixture.addFileToProject("b.yaml", "B:\n  ${d}ref: 'a.yaml#/A'\n")
        assertNull(target("c.yaml", "C:\n  ${d}ref: 'a.yaml#/<caret>A'\n"))
        assertNull(target("d.yaml", "D:\n  ${d}ref: 'd.yaml#/<caret>D'\n"))
    }

    /** spec -> f1 -> ... -> fN, the ref clicked inside fN. */
    private fun chain(hops: Int): String? {
        spec("api.yaml", "f1.yaml#/K")
        for (i in 1 until hops) myFixture.addFileToProject("f$i.yaml", "K:\n  ${d}ref: 'f${i + 1}.yaml#/K'\n")
        myFixture.addFileToProject("leaf.yaml", "L:\n  type: object\n")
        return target("f$hops.yaml", "K:\n  ${d}ref: 'leaf.yaml#/<caret>L'\n")
    }

    fun `test a chain of the maximum length navigates`() {
        assertEquals("leaf.yaml:L", chain(SpecMembership.MAX_HOPS))
    }

    fun `test a chain one longer than the maximum doesn't navigate`() {
        assertNull(chain(SpecMembership.MAX_HOPS + 1))
    }

    // ---------- warnings ----------

    /** The annotator with a license, so a broken ref in a file it looks at shows up as a warning. */
    private fun licensedWarnings(): List<String> {
        val annotator = OpenApiRefAnnotator(isLicensed = { true }, recordHit = { _, _ -> }, licenseNotice = { })
        val elements = PsiTreeUtil.collectElements(myFixture.file) { true }
        return CodeInsightTestUtil.testAnnotator(annotator, *elements).map { it.message }
    }

    /** What the registered annotator shows in a test, where there is no license: nothing on any ref. */
    private fun unlicensedHighlights(): List<String> = myFixture.doHighlighting().mapNotNull { it.description }
        .filter { it.startsWith("OpenAPI Companion") || it.startsWith("Cannot resolve reference") }

    /** A standalone JSON Schema with a `$ref` that doesn't resolve gets nothing from this plugin. */
    fun `test a standalone schema with a broken ref gets no warning`() {
        myFixture.configureByText("person.schema.json", "{\"properties\": {\"a\": {\"${d}ref\": \"missing.json#/X\"}}}")
        assertEquals("licensed", emptyList<String>(), licensedWarnings())
        assertEquals("unlicensed", emptyList<String>(), unlicensedHighlights())
    }

    /** The annotator covers fragments a spec uses too. */
    fun `test a used fragment is checked by the annotator`() {
        spec("api.yaml", "order.yaml#/Order")
        myFixture.configureByText("order.yaml", "Order:\n  ${d}ref: 'missing.yaml#/X'\n")
        assertEquals(listOf("Cannot resolve reference 'missing.yaml#/X'"), licensedWarnings())
        assertEquals("unlicensed", emptyList<String>(), unlicensedHighlights())
    }

    // ---------- the answer follows edits ----------

    fun `test adding and removing the spec reference is seen without reopening`() {
        val api = spec("api.yaml", "unrelated.yaml#/X")
        myFixture.addFileToProject("schemas/item.yaml", "Item:\n  type: object\n")
        val offset = orderWithItemRef.indexOf("<caret>")
        assertNull(target("schemas/order.yaml", orderWithItemRef))

        val doc = PsiDocumentManager.getInstance(project).getDocument(api)!!
        fun setRef(from: String, to: String) = WriteCommandAction.runWriteCommandAction(project) {
            val at = doc.text.indexOf(from)
            doc.replaceString(at, at + from.length, to)
            PsiDocumentManager.getInstance(project).commitDocument(doc)
        }
        setRef("unrelated.yaml#/X", "schemas/order.yaml#/Order")
        assertEquals("item.yaml:Item", navigateAt(offset))
        setRef("schemas/order.yaml#/Order", "unrelated.yaml#/X")
        assertNull(navigateAt(offset))
    }
}
