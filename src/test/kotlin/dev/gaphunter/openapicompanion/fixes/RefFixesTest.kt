package dev.gaphunter.openapicompanion.fixes

import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.notification.Notification
import com.intellij.notification.Notifications
import com.intellij.json.JsonLanguage
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.lang.injection.MultiHostInjector
import com.intellij.lang.injection.MultiHostRegistrar
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiLanguageInjectionHost
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.testFramework.fixtures.CodeInsightTestUtil
import dev.gaphunter.openapicompanion.highlighting.OpenApiRefAnnotator
import dev.gaphunter.openapicompanion.usage.UnusedComponents
import org.jetbrains.yaml.psi.YAMLQuotedText

/** The fixes on a `$ref` that doesn't resolve, through the warning that offers them, with the license injected. */
class RefFixesTest : BasePlatformTestCase() {

    private val d = "$"
    private val b = 92.toChar().toString() // a backslash
    private val said = mutableListOf<String>()

    override fun setUp() {
        super.setUp()
        project.messageBus.connect(testRootDisposable).subscribe(Notifications.TOPIC, object : Notifications {
            override fun notify(notification: Notification) {
                said += notification.content
            }
        })
    }

    private fun broken(licensed: Boolean = true) = CodeInsightTestUtil.testAnnotator(
        OpenApiRefAnnotator(isLicensed = { licensed }, recordHit = { _, _ -> }, licenseNotice = {}),
        *PsiTreeUtil.collectElements(myFixture.file) { true },
    )

    private fun offered(licensed: Boolean = true): List<IntentionAction> =
        broken(licensed).flatMap { annotation -> annotation.quickFixes.orEmpty().map { it.quickFix } }

    private fun labels(file: String, text: String): List<String> {
        myFixture.configureByText(file, text)
        return offered().map { it.text }
    }

    /** The text after running the fix called [label], with every ref of the file resolving. */
    private fun run(file: String, text: String, label: String): String {
        myFixture.configureByText(file, text)
        myFixture.launchAction(offered().first { it.text == label })
        assertEquals("still broken", emptyList<String>(), broken().map { it.message })
        assertEquals(emptyList<String>(), said)
        return myFixture.file.text
    }

    // ---------- the other version's path ----------

    private val everyRef = "Change every ${d}ref in this file that uses the other version's path"

    fun `test an OpenAPI 3 spec with a Swagger 2 path`() {
        val text = "openapi: 3.0.3\ncomponents:\n  schemas:\n    Pet: {}\n    R:\n      ${d}ref: '#/definitions/Pet'\n"
        assertEquals(listOf("Change to '#/components/schemas/Pet'", everyRef), labels("a.yaml", text))
        assertEquals(text.replace("#/definitions/Pet", "#/components/schemas/Pet"), run("b.yaml", text, "Change to '#/components/schemas/Pet'"))
    }

    fun `test a Swagger 2 spec with an OpenAPI 3 path`() {
        val text = "{\"swagger\": \"2.0\", \"definitions\": {\"Pet\": {}, \"R\": {\"${d}ref\": \"#/components/schemas/Pet\"}}}"
        assertEquals(text.replace("#/components/schemas/Pet", "#/definitions/Pet"), run("a.json", text, "Change to '#/definitions/Pet'"))
    }

    fun `test the quotes, the escapes and the rest of the pointer stay as written`() {
        val schemas = "openapi: 3.0.3\ncomponents:\n  schemas:\n    'a b':\n      properties:\n        x: {}\n    R:\n      ${d}ref: "
        for (value in listOf("\"#/definitions/a%20b/properties/x\"", "'#/definitions/a%20b/properties/x'", "'#/definitions/a b/properties/x'")) {
            assertEquals(schemas + value.replace("definitions", "components/schemas") + "\n", run("a.yaml", "$schemas$value\n", "Change to '" + value.trim('\'', '"').replace("definitions", "components/schemas") + "'"))
        }
    }

    fun `test a JSON ref with escaped slashes keeps them`() {
        val text = "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"Pet\": {}, \"R\": {\"${d}ref\": \"#$b/definitions$b/Pet\"}}}}"
        assertEquals(text.replace("#$b/definitions$b/", "#$b/components$b/schemas$b/"), run("a.json", text, "Change to '#/components/schemas/Pet'"))
    }

    fun `test a ref into another file keeps the file`() {
        myFixture.addFileToProject("shared/models.yaml", "components:\n  schemas:\n    Pet: {}\n")
        val text = "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: './shared/models.yaml#/definitions/Pet'\n"
        assertEquals(text.replace("definitions", "components/schemas"), run("a.yaml", text, "Change to './shared/models.yaml#/components/schemas/Pet'"))
    }

    fun `test it isn't offered when the other path doesn't resolve either`() {
        assertEquals(emptyList<String>(), labels("a.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: '#/definitions/Missing'\n"))
        assertEquals(emptyList<String>(), labels("b.json", "{\"swagger\": \"2.0\", \"definitions\": {\"R\": {\"${d}ref\": \"#/components/schemas/Missing\"}}}"))
        assertEquals("a missing file", emptyList<String>(), labels("c.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    R:\n      ${d}ref: 'gone.yaml#/definitions/Pet'\n"))
    }

    fun `test every ref of the file at once, and only those that will resolve`() {
        val text = "openapi: 3.0.3\npaths:\n  /a:\n    ${d}ref: '#/definitions/Pet'\n  /b:\n    ${d}ref: \"#/definitions/Order\"\n  /c:\n    ${d}ref: '#/definitions/Gone'\n" +
            "  /d:\n    description: see '#/definitions/Pet'\ncomponents:\n  schemas:\n    Pet: {}\n    Order: {}\n"
        myFixture.configureByText("a.yaml", text)
        myFixture.launchAction(offered().first { it.text == everyRef })
        assertEquals(
            text.replace("'#/definitions/Pet'\n  /b", "'#/components/schemas/Pet'\n  /b").replace("\"#/definitions/Order\"", "\"#/components/schemas/Order\""),
            myFixture.file.text,
        )
        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).selectedEditor
        com.intellij.openapi.command.undo.UndoManager.getInstance(project).undo(editor)
        assertEquals("one undo step", text, myFixture.editor.document.text)
    }

    /** A spec in the middle of a migration can have both sections. */
    fun `test a ref that resolves as it is isn't changed`() {
        val text = "openapi: 3.0.3\npaths:\n  /a:\n    ${d}ref: '#/definitions/Own'\n  /b:\n    ${d}ref: '#/definitions/Pet'\n" +
            "definitions:\n  Own: {}\ncomponents:\n  schemas:\n    Own: {}\n    Pet: {}\n"
        assertEquals(text.replace("'#/definitions/Pet'", "'#/components/schemas/Pet'"), run("a.yaml", text, everyRef))
    }

    // ---------- the missing component ----------

    private fun yaml(section: String, name: String, rest: String) = "openapi: 3.0.3\npaths:\n  /p:\n    ${d}ref: '#/components/$section/$name'\n$rest"

    fun `test a schema goes after the last one`() {
        val text = yaml("schemas", "Pet", "components:\n  schemas:\n    Order:\n      type: object\n\ntags: []\n")
        assertEquals(listOf("Create 'Pet' in components/schemas"), labels("a.yaml", text))
        assertEquals(
            yaml("schemas", "Pet", "components:\n  schemas:\n    Order:\n      type: object\n    Pet:\n      type: object\n\ntags: []\n"),
            run("b.yaml", text, "Create 'Pet' in components/schemas"),
        )
        assertEquals("Pet:", myFixture.file.text.substring(myFixture.caretOffset).lineSequence().first())
    }

    fun `test a missing section and missing components are written too`() {
        val pet = "components:\n  schemas:\n    Pet:\n      type: object\n"
        assertEquals(yaml("schemas", "Pet", pet), run("a.yaml", yaml("schemas", "Pet", ""), "Create 'Pet' in components/schemas"))
        assertEquals("no line break at the end", yaml("schemas", "Pet", "tags: []\n" + pet.trimEnd()), run("b.yaml", yaml("schemas", "Pet", "tags: []"), "Create 'Pet' in components/schemas"))
        assertEquals("nothing after the key", yaml("schemas", "Pet", pet), run("c.yaml", yaml("schemas", "Pet", "components:\n"), "Create 'Pet' in components/schemas"))
        assertEquals("nothing after the section", yaml("schemas", "Pet", pet + "tags: []\n"), run("d.yaml", yaml("schemas", "Pet", "components:\n  schemas:\ntags: []\n"), "Create 'Pet' in components/schemas"))
        assertEquals("an empty object", yaml("schemas", "Pet", pet), run("e.yaml", yaml("schemas", "Pet", "components:\n  schemas: {}\n"), "Create 'Pet' in components/schemas"))
        assertEquals(
            "another section only",
            yaml("schemas", "Pet", "components:\n  responses:\n    R:\n      description: r\n  schemas:\n    Pet:\n      type: object\n"),
            run("f.yaml", yaml("schemas", "Pet", "components:\n  responses:\n    R:\n      description: r\n"), "Create 'Pet' in components/schemas"),
        )
    }

    /** What was undone by deleting the only component can be put back: `{}` becomes a block again, its comment kept. */
    fun `test an empty object with a comment`() {
        assertEquals(
            yaml("schemas", "Pet", "components:\n  schemas: # shared\n    Pet:\n      type: object\n"),
            run("a.yaml", yaml("schemas", "Pet", "components:\n  schemas: {} # shared\n"), "Create 'Pet' in components/schemas"),
        )
    }

    fun `test the indentation of the file is kept`() {
        val text = "openapi: 3.0.3\npaths:\n    /p:\n        ${d}ref: '#/components/schemas/Pet'\ncomponents:\n    schemas:\n        Order:\n            type: object\n"
        assertEquals(text + "        Pet:\n            type: object\n", run("a.yaml", text, "Create 'Pet' in components/schemas").trimEnd() + "\n")
    }

    fun `test each kind starts valid`() {
        fun created(section: String) = run("$section.yaml", yaml(section, "X", ""), "Create 'X' in components/$section").substringAfter("    X:").trimEnd()
        assertEquals("\n      type: object", created("schemas"))
        assertEquals("\n      description: TODO", created("responses"))
        assertEquals("\n      name: X\n      in: query\n      schema:\n        type: string", created("parameters"))
        assertEquals("\n      content:\n        application/json:\n          schema:\n            type: object", created("requestBodies"))
        assertEquals("\n      schema:\n        type: string", created("headers"))
        assertEquals(" {}", created("examples"))
        assertEquals(" {}", created("links"))
        assertEquals(" {}", created("callbacks"))
    }

    fun `test Swagger 2 sections`() {
        fun created(section: String) =
            run("$section.yaml", "swagger: '2.0'\npaths:\n  /p:\n    ${d}ref: '#/$section/X'\n", "Create 'X' in $section").substringAfter("  X:").trimEnd()
        assertEquals("\n    type: object", created("definitions"))
        assertEquals("\n    name: X\n    in: query\n    type: string", created("parameters"))
        assertEquals("\n    description: TODO", created("responses"))
        assertEquals("an OpenAPI 3 section", emptyList<String>(), labels("a.yaml", "swagger: '2.0'\npaths:\n  /p:\n    ${d}ref: '#/components/responses/X'\n"))
        assertEquals("a Swagger 2 section in OpenAPI 3", emptyList<String>(), labels("b.yaml", "openapi: 3.0.3\npaths:\n  /p:\n    ${d}ref: '#/responses/X'\n"))
    }

    fun `test a name is quoted when YAML would read something else`() {
        assertTrue(run("a.yaml", yaml("schemas", "404", ""), "Create '404' in components/schemas").endsWith("  schemas:\n    '404':\n      type: object\n"))
        assertTrue(run("b.yaml", yaml("schemas", "no", ""), "Create 'no' in components/schemas").endsWith("  schemas:\n    'no':\n      type: object\n"))
        val generic = "swagger: '2.0'\npaths:\n  /p:\n    ${d}ref: '#/definitions/List%C2%ABIt''s%20a%7E1b%C2%BB'\n"
        val name = "List" + 0xAB.toChar() + "It's a/b" + 0xBB.toChar()
        assertTrue(run("c.yaml", generic, "Create '$name' in definitions").endsWith("definitions:\n  \"$name\":\n    type: object\n"))
        assertEquals("one that needs an escape", emptyList<String>(), labels("d.yaml", generic.replace("%20", "%22")))
    }

    fun `test JSON, indented and on one line`() {
        fun spec(schemas: String) = "{\n  \"openapi\": \"3.0.3\",\n  \"paths\": {\"/p\": {\"${d}ref\": \"#/components/schemas/Pet\"}},\n  \"components\": {\n    \"schemas\": $schemas\n  }\n}\n"
        val label = "Create 'Pet' in components/schemas"
        val pet = "      \"Pet\": {\n        \"type\": \"object\"\n      }"
        assertEquals(spec("{\n      \"A\": {},\n$pet\n    }"), run("a.json", spec("{\n      \"A\": {}\n    }"), label))
        assertEquals("empty", spec("{\n$pet\n    }"), run("b.json", spec("{}"), label))
        assertEquals("on one line", spec("{\"A\": {}, \"Pet\": {\"type\": \"object\"}}"), run("c.json", spec("{\"A\": {}}"), label))
        val minified = "{\"openapi\":\"3.0.3\",\"paths\":{\"/p\":{\"${d}ref\":\"#/components/schemas/Pet\"}}}"
        assertEquals("no components", minified.dropLast(1) + ", \"components\": {\"schemas\": {\"Pet\": {\"type\": \"object\"}}}}", run("d.json", minified, label))
    }

    fun `test flow YAML`() {
        val text = "{openapi: 3.0.3, paths: {/p: {${d}ref: '#/components/schemas/Pet'}}, components: {schemas: {A: {type: object}}}}\n"
        assertEquals(text.replace("A: {type: object}", "A: {type: object}, \"Pet\": {\"type\": \"object\"}"), run("a.yaml", text, "Create 'Pet' in components/schemas"))
    }

    fun `test comments and block texts next to the new component stay as they are`() {
        val text = yaml("schemas", "Pet", "components:\n  schemas:\n    A:\n      description: |\n        One\n\n        Two\n      # more to come\n    # end of schemas\n  # end of components\ntags: []\n")
        assertEquals(
            text.replace("      # more to come\n", "      # more to come\n    Pet:\n      type: object\n"),
            run("a.yaml", text, "Create 'Pet' in components/schemas"),
        )
    }

    fun `test it isn't offered where the ref wouldn't find it`() {
        val none = emptyList<String>()
        myFixture.addFileToProject("schemas.yaml", "A: {}\n")
        assertEquals("a ref into another file", none, labels("a.yaml", yaml("x", "x", "").replace("#/components/x/x", "schemas.yaml#/components/schemas/Pet")))
        assertEquals("a section from another file", none, labels("b.yaml", yaml("schemas", "Pet", "components:\n  schemas:\n    ${d}ref: './schemas.yaml'\n")))
        assertEquals("the same in JSON", none, labels("b.json", "{\"openapi\": \"3.0.3\", \"paths\": {\"/p\": {\"${d}ref\": \"#/components/schemas/Pet\"}}, \"components\": {\"schemas\": {\"${d}ref\": \"./schemas.yaml\"}}}"))
        assertEquals("all the components from another file, in JSON", none, labels("c.json", "{\"openapi\": \"3.0.3\", \"paths\": {\"/p\": {\"${d}ref\": \"#/components/schemas/Pet\"}}, \"components\": {\"${d}ref\": \"./schemas.yaml\"}}"))
        assertEquals("a merged section", none, labels("c.yaml", yaml("schemas", "Pet", "x: &x\n  A: {}\ncomponents:\n  schemas:\n    <<: *x\n")))
        assertEquals("an aliased section", none, labels("d.yaml", yaml("schemas", "Pet", "x: &x\n  A: {}\ncomponents:\n  schemas: *x\n")))
        assertEquals("a section that is a list", none, labels("e.yaml", yaml("schemas", "Pet", "components:\n  schemas: []\n")))
        assertEquals("a section that is a text", none, labels("f.yaml", yaml("schemas", "Pet", "components:\n  schemas: none\n")))
        assertEquals("deeper than a component", none, labels("g.yaml", yaml("schemas", "Pet/properties/id", "")))
        assertEquals("a section alone", none, labels("h.yaml", "openapi: 3.0.3\npaths:\n  /p:\n    ${d}ref: '#/components/schemas'\n"))
        assertEquals("an unknown section", none, labels("i.yaml", yaml("securitySchemes", "Pet", "")))
        assertEquals("a path", none, labels("j.yaml", "openapi: 3.0.3\npaths:\n  /p:\n    ${d}ref: '#/paths/~1q'\n"))
        assertEquals("an empty name", none, labels("k.yaml", yaml("schemas", "", "")))
        assertEquals("a name OpenAPI 3 doesn't allow", none, labels("l.yaml", yaml("schemas", "My%20Pet", "")))
        assertEquals("a malformed escape", none, labels("m.yaml", yaml("schemas", "%ZZ", "")))
        assertEquals("no pointer", none, labels("n.yaml", "openapi: 3.0.3\npaths:\n  /p:\n    ${d}ref: '#Pet'\n"))
        assertEquals("a line break in the name", none, labels("o.yaml", "swagger: '2.0'\npaths:\n  /p:\n    ${d}ref: '#/definitions/a%0Ab'\n"))
        assertEquals("a remote ref", none, labels("p.yaml", yaml("x", "x", "").replace("#/components/x/x", "https://example.com/a.yaml#/components/schemas/Pet")))
    }

    fun `test a fragment, which has no version, gets no fix`() {
        myFixture.addFileToProject("api.yaml", "openapi: 3.0.3\npaths:\n  /p:\n    ${d}ref: 'order.yaml#/Order'\n")
        myFixture.configureByText("order.yaml", "Order:\n  properties:\n    a:\n      ${d}ref: '#/components/schemas/Pet'\n    b:\n      ${d}ref: '#/definitions/Pet'\n")
        assertEquals("both are reported", 2, broken().size)
        assertEquals(emptyList<String>(), offered().map { it.text })
    }

    /** A spec written inside a text of another file, where the IDE injects JSON. */
    fun `test a ref in an injected fragment gets no fix`() {
        val manager = InjectedLanguageManager.getInstance(project)
        manager.registerMultiHostInjector(object : MultiHostInjector {
            override fun getLanguagesToInject(registrar: MultiHostRegistrar, context: PsiElement) {
                registrar.startInjecting(JsonLanguage.INSTANCE).addPlace(null, null, context as PsiLanguageInjectionHost, TextRange(1, context.textLength - 1)).doneInjecting()
            }

            override fun elementsToInjectIn() = listOf(YAMLQuotedText::class.java)
        }, testRootDisposable)
        val spec = "{\"openapi\": \"3.0.3\", \"paths\": {\"/p\": {\"${d}ref\": \"#/components/schemas/Pet\"}}}"
        myFixture.configureByText("a.yaml", "example: '$spec'\n")
        val ref = manager.findInjectedElementAt(myFixture.file, myFixture.file.text.indexOf("#/"))!!.parent
        assertEquals("#/components/schemas/Pet", (ref as JsonStringLiteral).value)
        assertEquals(emptyList<String>(), RefFixes.of(ref, ref.value).map { it.text })

        myFixture.configureByText("b.json", spec)
        val same = PsiTreeUtil.findChildrenOfType(myFixture.file, JsonStringLiteral::class.java).single { it.value == ref.value }
        assertEquals("in a file of its own", listOf("Create 'Pet' in components/schemas"), RefFixes.of(same, ref.value).map { it.text })
    }

    fun `test nothing is offered without a license`() {
        myFixture.configureByText("a.yaml", yaml("schemas", "Pet", ""))
        assertEquals(emptyList<String>(), offered(licensed = false).map { it.text })
    }

    // ---------- when nothing changes ----------

    fun `test a component added after the warning isn't added again`() {
        myFixture.configureByText("a.yaml", yaml("schemas", "Pet", "components:\n  schemas:\n    A: {}\n"))
        val fix = offered().single()
        WriteCommandAction.runWriteCommandAction(project) { myFixture.editor.document.let { it.insertString(it.textLength, "    Pet: {}\n") } }
        val before = myFixture.editor.document.text
        myFixture.launchAction(fix)
        assertEquals(before, myFixture.editor.document.text)
        assertEquals(1, said.size)
    }

    fun `test a ref that names something else by now isn't touched`() {
        val texts = mapOf(
            yaml("schemas", "Pet", "") to "Pet",
            "openapi: 3.0.3\npaths:\n  /p:\n    ${d}ref: '#/definitions/Pet'\ncomponents:\n  schemas:\n    Pet: {}\n    Dog: {}\n" to "Pet",
        )
        texts.forEach { (text, name) ->
            said.clear()
            myFixture.configureByText("a.yaml", text)
            val fix = offered().first()
            WriteCommandAction.runWriteCommandAction(project) {
                val at = myFixture.editor.document.text.indexOf("/$name'") + 1
                myFixture.editor.document.replaceString(at, at + name.length, "Dog")
            }
            val before = myFixture.editor.document.text
            myFixture.launchAction(fix)
            assertEquals(before, myFixture.editor.document.text)
            assertEquals(1, said.size)
        }
    }

    fun `test a comment inside an empty section is never lost`() {
        val specs = mapOf(
            "a.json" to "{\"openapi\": \"3.0.3\", \"paths\": {\"/p\": {\"${d}ref\": \"#/components/schemas/Pet\"}}, \"components\": {\"schemas\": { /* mine */ }}}",
            "b.yaml" to yaml("schemas", "Pet", "components:\n  schemas: { # mine\n    }\n"),
        )
        for ((name, text) in specs) {
            said.clear()
            myFixture.configureByText(name, text)
            myFixture.launchAction(offered().single())
            assertEquals(name, text, myFixture.file.text)
            assertEquals(name, 1, said.size)
        }
    }

    fun `test a spec with a syntax error isn't edited`() {
        val text = "{\"openapi\": \"3.0.3\", \"paths\": {\"/p\": {\"${d}ref\": \"#/components/schemas/Pet\"}}, \"tags\": }"
        myFixture.configureByText("a.json", text)
        myFixture.launchAction(offered().single())
        assertEquals(text, myFixture.file.text)
        assertEquals(1, said.size)
    }

    /** `|+` keeps the blank lines after a text as part of it, so a component right after it would shorten the text. */
    fun `test a block text that keeps its blank lines is never shortened`() {
        val text = yaml("schemas", "Pet", "components:\n  schemas:\n    A:\n      description: |+\n        One\n\n\n")
        myFixture.configureByText("a.yaml", text)
        myFixture.launchAction(offered().single())
        assertEquals(text, myFixture.file.text)
        assertEquals(1, said.size)
    }

    /** It took minutes when each ref was a change of its own. The limit is far above what it takes, for slow machines. */
    fun `test a large spec with thousands of refs`() {
        val schemas = (1..4_000).joinToString("") { "    S$it:\n      type: object\n      properties:\n        id:\n          type: string\n        next:\n          ${d}ref: '#/definitions/S${it % 4_000 + 1}'\n" }
        val text = "openapi: 3.0.3\npaths:\n  /p:\n    ${d}ref: '#/components/schemas/Pet'\ncomponents:\n  schemas:\n$schemas"
        myFixture.configureByText("a.yaml", text)
        val ref = myFixture.file.findElementAt(text.indexOf("#/components"))!!.parent
        val old = myFixture.file.findElementAt(text.indexOf("#/definitions"))!!.parent
        val caretAt = text.indexOf("S3999:")
        myFixture.editor.caretModel.moveToOffset(caretAt)
        fun timed(what: String, work: () -> Unit) {
            val start = System.nanoTime()
            work()
            val seconds = (System.nanoTime() - start) / 1_000_000_000
            assertTrue("$what took $seconds s", seconds < 30)
        }
        timed("changing every ref") { RefFixes.of(old, "#/definitions/S2").last().invoke(project, myFixture.editor, myFixture.file) }
        val changed = text.replace("#/definitions/", "#/components/schemas/")
        assertEquals(changed, myFixture.editor.document.text)
        assertEquals("the caret keeps its place", changed.indexOf("S3999:"), myFixture.editor.caretModel.offset)
        timed("creating a component") { RefFixes.of(ref, "#/components/schemas/Pet").single().invoke(project, myFixture.editor, myFixture.file) }
        assertEquals(changed + "    Pet:\n      type: object\n", myFixture.editor.document.text)
        timed("checking every ref") { assertEquals(emptyList<String>(), broken().map { it.message }) }
        timed("looking for unused components") { assertEquals(emptyList<String>(), UnusedComponents.of(myFixture.file).map { it.name }) }
    }

    fun `test the preview shows the new lines and changes nothing`() {
        myFixture.configureByText("a.yaml", yaml("schemas", "Pet", "components:\n  schemas:\n    A: {}\n"))
        val before = myFixture.file.text
        assertEquals("    A: {}\n    Pet:\n      type: object", myFixture.getIntentionPreviewText(offered().single()))
        assertEquals(before, myFixture.file.text)
    }
}
