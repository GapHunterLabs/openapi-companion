package dev.gaphunter.openapicompanion.pointer

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.PsiDocumentManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.jetbrains.yaml.psi.YAMLFile
import org.jetbrains.yaml.psi.YAMLMapping

/** The lookup by key gives what the platform's does, and never an answer from before the last edit. */
class YamlEntriesTest : BasePlatformTestCase() {

    private fun root(): YAMLMapping = (myFixture.file as YAMLFile).documents.first().topLevelValue as YAMLMapping

    fun `test it finds what the platform finds`() {
        myFixture.configureByText("a.yaml", "a: 1\n'b c': 2\n\"d\": 3\na: 4\n200: 5\nempty:\n? long\n: 6\n")
        for (key in listOf("a", "b c", "d", "200", "empty", "long", "missing", "", "A")) {
            assertSame(key, root().getKeyValueByKey(key), YamlEntries.find(root(), key))
        }
        assertEquals("the first of two", "1", YamlEntries.find(root(), "a")!!.valueText)
    }

    fun `test an empty mapping has nothing`() {
        myFixture.configureByText("a.yaml", "{}")
        assertNull(YamlEntries.find(root(), "a"))
    }

    fun `test an edit is seen`() {
        myFixture.configureByText("a.yaml", "a: 1\nb: 2\n")
        assertNotNull(YamlEntries.find(root(), "b"))
        WriteCommandAction.runWriteCommandAction(project) {
            val document = myFixture.editor.document
            document.setText("a: 1\nc: 3\n")
            PsiDocumentManager.getInstance(project).commitDocument(document)
        }
        assertNull("renamed", YamlEntries.find(root(), "b"))
        assertEquals("3", YamlEntries.find(root(), "c")!!.valueText)
    }
}
