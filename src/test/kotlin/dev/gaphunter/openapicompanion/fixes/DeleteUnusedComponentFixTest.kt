package dev.gaphunter.openapicompanion.fixes

import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.codeInspection.ex.QuickFixWrapper
import com.intellij.notification.Notification
import com.intellij.notification.Notifications
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManagerListener
import com.intellij.openapi.progress.Task
import com.intellij.testFramework.DumbModeTestUtils
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.gaphunter.openapicompanion.inspection.OpenApiJsonUnusedComponentInspection
import dev.gaphunter.openapicompanion.inspection.OpenApiYamlUnusedComponentInspection

/** Deleting an unused component from its warning: what goes, what stays, and when nothing is deleted. */
class DeleteUnusedComponentFixTest : BasePlatformTestCase() {

    private val d = "$"
    private val said = mutableListOf<String>()

    override fun setUp() {
        super.setUp()
        project.messageBus.connect(testRootDisposable).subscribe(Notifications.TOPIC, object : Notifications {
            override fun notify(notification: Notification) {
                said += notification.content
            }
        })
    }

    private fun open(name: String, text: String) {
        myFixture.enableInspections(OpenApiYamlUnusedComponentInspection { true }, OpenApiJsonUnusedComponentInspection { true })
        myFixture.configureByText(name, text)
    }

    private fun fixes(): List<IntentionAction> = myFixture.getAllQuickFixes().filter { it.text.startsWith("Delete unused component") }

    private fun fix(name: String): IntentionAction = fixes().single { it.text == "Delete unused component '$name'" }

    private fun delete(file: String, text: String, component: String): String {
        open(file, text)
        myFixture.launchAction(fix(component))
        return myFixture.file.text
    }

    private val head = "openapi: 3.0.3\npaths: {}\ncomponents:\n  schemas:\n"

    // ---------- YAML ----------

    fun `test the first, a middle and the last component of a section`() {
        val a = "    A:\n      type: object\n"
        val b = "    B:\n      type: object\n      properties:\n        id:\n          type: string\n"
        val c = "    C:\n      type: object\n"
        assertEquals(head + b + c, delete("a.yaml", head + a + b + c, "A"))
        assertEquals(head + a + c, delete("b.yaml", head + a + b + c, "B"))
        assertEquals(head + a + b, delete("c.yaml", head + a + b + c, "C"))
    }

    fun `test the only component of a section leaves an empty object`() {
        assertEquals("openapi: 3.0.3\npaths: {}\ncomponents:\n  schemas: {}\n", delete("a.yaml", head + "    A:\n      type: object\n", "A"))
        assertEquals(
            "a comment on the section and what follows it stay",
            "openapi: 3.0.3\ncomponents:\n  schemas: {} # shared\n  responses:\n    R:\n      description: r\npaths: {}\n",
            delete("b.yaml", "openapi: 3.0.3\ncomponents:\n  schemas: # shared\n    A:\n      type: object\n  responses:\n    R:\n      description: r\npaths: {}\n", "A"),
        )
    }

    fun `test a file that doesn't end in a line break`() {
        assertEquals(head + "    A:\n      type: object\n", delete("a.yaml", head + "    A:\n      type: object\n    B:\n      type: object", "B"))
        assertEquals(head.trimEnd() + " {}", delete("b.yaml", head + "    B:\n      type: object", "B"))
    }

    fun `test blank lines around the component don't pile up`() {
        val a = "    A:\n      type: object\n"
        assertEquals(head + a + "\n" + a.replace("A", "C"), delete("a.yaml", head + a + "\n" + a.replace("A", "B") + "\n" + a.replace("A", "C"), "B"))
    }

    fun `test comments inside go and comments around stay`() {
        val text = head + "    # about A\n    A:\n      # inside\n      type: object # note\n      # deeper than the key\n    # about B\n    B:\n      type: object\n"
        assertEquals(head + "    # about A\n    # about B\n    B:\n      type: object\n", delete("a.yaml", text, "A"))
    }

    fun `test a component that ends in a block text`() {
        val text = head + "    A:\n      description: |\n        One\n\n        # not a comment\n\n    B:\n      type: object\n"
        assertEquals(head + "\n    B:\n      type: object\n", delete("a.yaml", text, "A"))
    }

    fun `test flow style`() {
        assertEquals("{openapi: 3.0.3, components: {schemas: {B: {type: object}}}}\n", delete("a.yaml", "{openapi: 3.0.3, components: {schemas: {A: {type: object}, B: {type: object}}}}\n", "A"))
        assertEquals("{openapi: 3.0.3, components: {schemas: {A: {type: object}}}}\n", delete("b.yaml", "{openapi: 3.0.3, components: {schemas: {A: {type: object}, B: {type: object}}}}\n", "B"))
        assertEquals("{openapi: 3.0.3, components: {schemas: {}}}\n", delete("c.yaml", "{openapi: 3.0.3, components: {schemas: {A: {type: object}}}}\n", "A"))
    }

    fun `test a name with characters that need escapes in a pointer`() {
        assertEquals(head + "    B:\n      type: object\n", delete("a.yaml", head + "    'a/b ~c':\n      type: object\n    B:\n      type: object\n", "a/b ~c"))
    }

    fun `test Swagger 2 definitions and other sections`() {
        assertEquals("swagger: '2.0'\npaths: {}\ndefinitions: {}\n", delete("a.yaml", "swagger: '2.0'\npaths: {}\ndefinitions:\n  A:\n    type: object\n", "A"))
        assertEquals(
            "openapi: 3.0.3\ncomponents:\n  schemas:\n    Same:\n      type: object\n  responses: {}\n",
            delete("b.yaml", "openapi: 3.0.3\ncomponents:\n  schemas:\n    Same:\n      type: object\n  responses:\n    R:\n      description: r\n", "R"),
        )
    }

    /** They are between the braces but outside the component, so they aren't part of it. */
    fun `test a comment next to the component in the same braces is never lost`() {
        val specs = mapOf(
            "alone.json" to "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": { /* mine */ \"A\": {}}}}",
            "before the next.json" to "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"A\": {}, /* about B */ \"B\": {}}}}",
            "alone.yaml" to "openapi: 3.0.3\ncomponents:\n  schemas: {  # mine\n    A: {}}\n",
        )
        for ((name, text) in specs) {
            said.clear()
            assertEquals(name, text, delete(name, text, "A"))
            assertEquals(name, listOf("'A' wasn't deleted: it can't be taken out without changing something else in the spec."), said)
        }
    }

    // ---------- JSON ----------

    fun `test JSON keeps its commas right`() {
        val a = "      \"A\": {\"type\": \"object\"}"
        val b = "      \"B\": {\"type\": \"object\"}"
        fun spec(vararg entries: String) = "{\n  \"openapi\": \"3.0.3\",\n  \"components\": {\n    \"schemas\": {\n${entries.joinToString(",\n")}\n    }\n  }\n}\n"
        assertEquals(spec(b), delete("a.json", spec(a, b), "A"))
        assertEquals(spec(a), delete("b.json", spec(a, b), "B"))
        assertEquals("{\n  \"openapi\": \"3.0.3\",\n  \"components\": {\n    \"schemas\": {}\n  }\n}\n", delete("c.json", spec(a), "A"))
    }

    // ---------- when nothing is deleted ----------

    fun `test a component that got a use after the warning isn't deleted`() {
        open("a.yaml", head + "    A:\n      type: object\n")
        val fix = fix("A")
        myFixture.addFileToProject("other.yaml", "x:\n  ${d}ref: 'a.yaml#/components/schemas/A'\n")
        val before = myFixture.file.text
        myFixture.launchAction(fix)
        assertEquals(before, myFixture.file.text)
        assertEquals(listOf("'A' wasn't deleted: a file of the project uses it, or couldn't be read."), said)
    }

    /** The IDE doesn't index a YAML or JSON file this large, so the warning can't know about its refs. */
    fun `test a component used only from a very large file isn't deleted`() {
        val padding = "# padding padding padding padding padding padding\n".repeat(60_000)
        assertTrue("over the IDE's limit", padding.length > 2_600_000)
        val uses = mapOf(
            "plain.yaml" to "x:\n  ${d}ref: 'a.yaml#/components/schemas/A'\n$padding",
            "escaped.json" to "{\"${d}ref\": \"a.yaml#\\/components\\/schemas\\/A\", \"x\": \"${padding.replace("\n", " ")}\"}",
        )
        for ((name, text) in uses) {
            said.clear()
            val large = myFixture.addFileToProject(name, text)
            open("a.yaml", head + "    A:\n      type: object\n")
            val before = myFixture.file.text
            myFixture.launchAction(fix("A"))
            assertEquals(name, before, myFixture.file.text)
            assertEquals(1, said.size)
            com.intellij.openapi.application.WriteAction.runAndWait<Throwable> { large.virtualFile.delete(this) }
        }
        myFixture.launchAction(fix("A"))
        assertEquals("once they are gone", head.trimEnd() + " {}\n", myFixture.file.text)
    }

    /** A large file open in the editor counts as it is there, not as it was last saved. */
    fun `test a use not saved yet in a very large file counts`() {
        val padding = "# padding padding padding padding padding padding\n".repeat(60_000)
        val large = myFixture.addFileToProject("large.yaml", "x: 1\n$padding").virtualFile
        open("a.yaml", head + "    A:\n      type: object\n")
        val document = FileDocumentManager.getInstance().getDocument(large)!!
        WriteCommandAction.runWriteCommandAction(project) { document.insertString(0, "y:\n  ${d}ref: 'a.yaml#/components/schemas/A'\n") }
        assertTrue("not saved", FileDocumentManager.getInstance().isDocumentUnsaved(document))
        val before = myFixture.file.text
        myFixture.launchAction(fix("A"))
        assertEquals(before, myFixture.file.text)
        assertEquals(1, said.size)
    }

    fun `test nothing is deleted while the project is being indexed`() {
        open("a.yaml", head + "    A:\n      type: object\n")
        val fix = fix("A")
        val before = myFixture.file.text
        DumbModeTestUtils.runInDumbModeSynchronously(project) { fix.invoke(project, myFixture.editor, myFixture.file) }
        assertEquals(before, myFixture.file.text)
        assertEquals(listOf("'A' wasn't deleted: its uses can't be searched while the project is being indexed."), said)
    }

    fun `test nothing is deleted or said when the search is cancelled`() {
        open("a.yaml", head + "    A:\n      type: object\n")
        val fix = fix("A")
        val before = myFixture.file.text
        val titles = mutableListOf<String>()
        val connection = ApplicationManager.getApplication().messageBus.connect(testRootDisposable)
        connection.subscribe(ProgressManagerListener.TOPIC, object : ProgressManagerListener {
            override fun beforeTaskStart(task: Task, indicator: ProgressIndicator) {
                titles += task.title
                indicator.cancel()
            }
        })
        myFixture.launchAction(fix)
        connection.disconnect()
        assertEquals("the search was cancelled", listOf("Searching for Uses of 'A'"), titles)
        assertEquals(before, myFixture.file.text)
        assertEquals(emptyList<String>(), said)
    }

    /** A notification is HTML, and a component's name comes from the file. */
    fun `test a name with HTML in it is shown as text`() {
        open("a.yaml", head + "    '<img src=x>&amp;':\n      type: object\n")
        val fix = fix("<img src=x>&amp;")
        myFixture.addFileToProject("b.yaml", "x:\n  ${d}ref: 'a.yaml#/components/schemas/<img src=x>&amp;'\n")
        myFixture.launchAction(fix)
        assertEquals(listOf("'&lt;img src=x&gt;&amp;amp;' wasn't deleted: a file of the project uses it, or couldn't be read."), said)
    }

    fun `test a component renamed after the warning isn't deleted`() {
        open("a.yaml", head + "    A:\n      type: object\n    B:\n      type: object\n")
        val fix = fix("A")
        WriteCommandAction.runWriteCommandAction(project) {
            val at = myFixture.editor.document.text.indexOf("A:")
            myFixture.editor.document.replaceString(at, at + 1, "Renamed")
        }
        val before = myFixture.editor.document.text
        myFixture.launchAction(fix)
        assertEquals(before, myFixture.editor.document.text)
    }

    /** The same name twice: taking one out leaves the other, so the spec would still have the component. */
    fun `test a name declared twice isn't deleted`() {
        open("a.yaml", head + "    A:\n      type: object\n    A:\n      type: string\n")
        val before = myFixture.file.text
        myFixture.launchAction(fixes().first())
        assertEquals(before, myFixture.file.text)
        assertEquals(listOf("'A' wasn't deleted: it can't be taken out without changing something else in the spec."), said)
    }

    fun `test a spec with a syntax error isn't edited`() {
        open("a.json", "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"A\": {\"type\": }, \"B\": {}}}}")
        val before = myFixture.file.text
        myFixture.launchAction(fix("B"))
        assertEquals(before, myFixture.file.text)
    }

    fun `test it is one undo step`() {
        val text = head + "    A:\n      type: object\n"
        delete("a.yaml", text, "A")
        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).selectedEditor
        com.intellij.openapi.command.undo.UndoManager.getInstance(project).undo(editor)
        assertEquals(text, myFixture.editor.document.text)
    }

    /** A use from another repository can't be seen, so each component is a decision: there is no "fix all". */
    fun `test it is offered one component at a time`() {
        open("a.yaml", head + "    A:\n      type: object\n    B:\n      type: object\n")
        assertEquals(listOf("Delete unused component 'A'", "Delete unused component 'B'"), fixes().map { it.text }.sorted())
        assertEquals(emptyList<String>(), myFixture.getAllQuickFixes().map { it.text }.filter { it.startsWith("Fix all") })
        assertEquals("in the results of a whole project", listOf(false, false), fixes().map { QuickFixWrapper.unwrap(it)!!.availableInBatchMode() })
    }

    fun `test the preview shows the lines that go and changes nothing`() {
        open("a.yaml", head + "    A:\n      type: object\n    B:\n      type: object\n")
        val before = myFixture.file.text
        assertEquals("the line that moves up", "    B:", myFixture.getIntentionPreviewText(fix("A")))
        assertEquals(before, myFixture.file.text)
        assertEquals(emptyList<String>(), said)
    }
}
