package dev.gaphunter.openapicompanion.example

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * How deep the example check reads a spec: a value 63 levels below the root is read, one 64 levels below is left as
 * unknown, and a far deeper document doesn't overflow the stack.
 */
class SpecNodeDepthTest : BasePlatformTestCase() {

    /** [levels] nested objects under key "a"; the number 1 sits [levels] levels below the root. */
    private fun json(levels: Int) = "{\"a\": ".repeat(levels) + "1" + "}".repeat(levels)

    private fun yaml(levels: Int) = "{a: ".repeat(levels) + "1" + "}".repeat(levels) + "\n"

    private fun nodeAt(root: SpecNode<*>, depth: Int): SpecNode<*> {
        var node = root
        repeat(depth) { node = (node as SpecNode.Obj<*>)["a"]!! }
        return node
    }

    private fun root(name: String, text: String) = PsiSpecNodes.of(myFixture.configureByText(name, text))!!

    fun `test a value 63 levels deep is read`() {
        assertTrue("json", nodeAt(root("deep.json", json(63)), 63) is SpecNode.Num)
        assertTrue("yaml", nodeAt(root("deep.yaml", yaml(63)), 63) is SpecNode.Num)
    }

    fun `test a value 64 levels deep is left as unknown`() {
        for ((name, text) in listOf("deep.json" to json(64), "deep.yaml" to yaml(64))) {
            val root = root(name, text)
            assertTrue("$name, level 63", nodeAt(root, 63) is SpecNode.Obj<*>)
            assertTrue("$name, level 64", nodeAt(root, 64) is SpecNode.Unknown)
        }
    }

    fun `test a far deeper document doesn't overflow the stack`() {
        val root = root("deeper.json", json(3000))
        assertTrue(nodeAt(root, 64) is SpecNode.Unknown)
    }
}
