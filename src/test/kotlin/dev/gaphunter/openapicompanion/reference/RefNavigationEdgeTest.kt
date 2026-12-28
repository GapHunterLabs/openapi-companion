package dev.gaphunter.openapicompanion.reference

import com.intellij.json.psi.JsonProperty
import com.intellij.psi.PsiElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.jetbrains.yaml.psi.YAMLKeyValue

/**
 * Ctrl+Click on `$ref` values through the real GotoDeclarationHandler, the way the editor asks for it: pointer escapes,
 * percent-encoding, whole-file refs, refs written inside fragment files, refs that must not resolve, and refs from one
 * format into the other.
 */
class RefNavigationEdgeTest : BasePlatformTestCase() {

    private val d = "$"

    /** Where Ctrl+Click at `<caret>` goes, as "file:key" ("file:<root>" for a whole document), or null. */
    private fun target(path: String, text: String): String? {
        val offset = text.indexOf("<caret>")
        require(offset >= 0)
        val file = myFixture.addFileToProject(path, text.replace("<caret>", ""))
        myFixture.configureFromExistingVirtualFile(file.virtualFile)
        val element = myFixture.file.findElementAt(offset)
        val targets = OpenApiGotoDeclarationHandler(isLicensed = { true }).getGotoDeclarationTargets(element, offset, myFixture.editor)
        return targets?.singleOrNull()?.let(::describe)
    }

    private fun describe(e: PsiElement): String {
        val key = (e as? YAMLKeyValue)?.keyText ?: (e.parent as? YAMLKeyValue)?.keyText ?: (e.parent as? JsonProperty)?.name
        return "${e.containingFile.name}:${key ?: "<root>"}"
    }

    // ---------- detection by content, whatever the file is called ----------

    fun `test a spec with an unusual file name navigates`() {
        assertEquals("billing-api.v2.yml:Invoice", target("billing-api.v2.yml",
            "openapi: '3.1.0'\npaths: {}\ncomponents:\n  schemas:\n    Wrap:\n      ${d}ref: '#/components/schemas/Inv<caret>oice'\n    Invoice:\n      type: object\n"))
    }

    // Refs written inside fragment files: SpecMembershipTest.

    fun `test a broken yaml file doesn't affect json resolution`() {
        myFixture.addFileToProject("broken.yaml", "openapi: 3.0.3\npaths: [\n  {bad: \n")
        assertEquals("api.json:Order", target("api.json",
            "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"Order\": {}, \"Ref\": {\"${d}ref\": \"#/components/schemas/Or<caret>der\"}}}}"))
    }

    // ---------- what a ref points at ----------

    fun `test a ref to a whole file`() {
        myFixture.addFileToProject("common.yaml", "Error:\n  type: object\n")
        assertEquals("common.yaml:<root>", target("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    E:\n      ${d}ref: 'comm<caret>on.yaml'\n"))
        myFixture.addFileToProject("common.json", "{\"Error\": {}}")
        assertEquals("common.json:<root>", target("api.json",
            "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"E\": {\"${d}ref\": \"comm<caret>on.json\"}}}}"))
    }

    fun `test swagger 2 definitions in json`() {
        assertEquals("v2.json:Order", target("v2.json",
            "{\"swagger\": \"2.0\", \"definitions\": {\"Order\": {}, \"Ref\": {\"${d}ref\": \"#/definitions/Or<caret>der\"}}}"))
    }

    /** RFC 6901 escapes, and the percent-encoding a URI fragment needs for `{` and `}`. */
    fun `test escaped and percent-encoded pointers`() {
        assertEquals("api.yaml:/users/{id}", target("api.yaml",
            "openapi: 3.0.3\npaths:\n  /users/{id}:\n    get: {}\ncomponents:\n  pathItems:\n    U:\n      ${d}ref: '#/paths/~1users~1%7B<caret>id%7D'\n"))
        assertEquals("tilde.yaml:a~b", target("tilde.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    a~b: {}\n    R:\n      ${d}ref: '#/components/schemas/a~<caret>0b'\n"))
        assertEquals("api.json:/users/{id}", target("api.json",
            "{\"openapi\": \"3.0.3\", \"paths\": {\"/users/{id}\": {}}, \"components\": {\"pathItems\": {\"U\": {\"${d}ref\": \"#/paths/~1users~1%7B<caret>id%7D\"}}}}"))
    }

    /** In a URI fragment `+` is a plus sign. Decoding it as a space (form encoding) loses names that contain it. */
    fun `test a plus sign in a pointer is a plus sign`() {
        assertEquals("api.yaml:a+b", target("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    a+b: {}\n    R:\n      ${d}ref: '#/components/schemas/a<caret>+b'\n"))
        assertEquals("api.json:a+b", target("api.json",
            "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"a+b\": {}, \"R\": {\"${d}ref\": \"#/components/schemas/a<caret>+b\"}}}}"))
    }

    fun `test percent-encoded plus and space in a pointer`() {
        assertEquals("api.yaml:a+b", target("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    a+b: {}\n    R:\n      ${d}ref: '#/components/schemas/a<caret>%2Bb'\n"))
        assertEquals("sp.yaml:a b", target("sp.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    a b: {}\n    R:\n      ${d}ref: '#/components/schemas/a<caret>%20b'\n"))
    }

    /** A `%` not followed by two hex digits isn't read as text: the ref stays unresolved. */
    fun `test a malformed percent sequence doesn't resolve`() {
        assertNull(target("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    '%zz': {}\n    R:\n      ${d}ref: '#/components/schemas/<caret>%zz'\n"))
        assertNull(target("api.json",
            "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"a%\": {}, \"R\": {\"${d}ref\": \"#/components/schemas/<caret>a%\"}}}}"))
        myFixture.addFileToProject("m.yaml", "M: {}\n")
        assertNull(target("bad-file.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: '<caret>m%2.yaml#/M'\n"))
    }

    /** A file name with a space is written percent-encoded in a URI reference. */
    fun `test a percent-encoded file name`() {
        myFixture.addFileToProject("shared models.yaml", "Money:\n  type: object\n")
        assertEquals("shared models.yaml:Money", target("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    M:\n      ${d}ref: 'shared%20models.yaml#/Mon<caret>ey'\n"))
    }

    fun `test a self-reference resolves without looping`() {
        assertEquals("api.yaml:Node", target("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    Node:\n      properties:\n        next:\n          ${d}ref: '#/components/schemas/No<caret>de'\n"))
    }

    // ---------- what must not resolve ----------

    fun `test a missing fragment in an existing file, and a missing file`() {
        myFixture.addFileToProject("models.yaml", "Pet:\n  type: object\n")
        assertNull("missing fragment", target("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: 'models.yaml#/NoSu<caret>ch'\n"))
        assertNull("missing file", target("api2.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: './no-such.yaml#/Fo<caret>o'\n"))
    }

    /** Remote and absolute references are never fetched or opened, whatever their form. */
    fun `test remote and absolute refs never resolve`() {
        for ((i, ref) in listOf("https://example.com/s.yaml#/A", "//example.com/s.yaml#/A", "file:///tmp/s.yaml#/A", "/etc/s.yaml#/A").withIndex()) {
            val at = ref.indexOf("#") - 2
            val withCaret = ref.substring(0, at) + "<caret>" + ref.substring(at)
            assertNull(ref, target("remote$i.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: '$withCaret'\n"))
        }
    }

    /** A ref resolves into a file of the other format too: a YAML spec can point into JSON, and the other way. */
    fun `test a ref resolves into the other format`() {
        myFixture.addFileToProject("shared/address.json", "{\"Address\": {\"type\": \"object\"}}")
        assertEquals("yaml to json", "address.json:Address", target("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      ${d}ref: 'shared/address.json#/Addr<caret>ess'\n"))
        myFixture.addFileToProject("shared/money.yaml", "Money:\n  type: object\n")
        assertEquals("json to yaml", "money.yaml:Money", target("api.json",
            "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"M\": {\"${d}ref\": \"shared/money.yaml#/Mon<caret>ey\"}}}}"))
        assertEquals("a whole json file", "address.json:<root>", target("whole.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      ${d}ref: 'shared/addr<caret>ess.json'\n"))
        assertEquals("a whole yaml file", "money.yaml:<root>", target("whole.json",
            "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"M\": {\"${d}ref\": \"shared/mon<caret>ey.yaml\"}}}}"))
    }

    fun `test a ref into the other format still fails where it should`() {
        myFixture.addFileToProject("shared/address.json", "{\"Address\": {\"type\": \"object\"}}")
        assertNull("missing fragment", target("api.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      ${d}ref: 'shared/address.json#/No<caret>Such'\n"))
        assertNull("missing file", target("api2.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      ${d}ref: 'shared/missing.json#/Addr<caret>ess'\n"))
        myFixture.addFileToProject("shared/notes.txt", "Address: x\n")
        assertNull("neither json nor yaml", target("api3.yaml",
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    A:\n      ${d}ref: 'shared/notes.txt#/Addr<caret>ess'\n"))
    }
}
