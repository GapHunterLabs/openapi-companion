package dev.gaphunter.openapicompanion.usage

import com.intellij.openapi.application.WriteAction
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.gaphunter.openapicompanion.inspection.OpenApiJsonUnusedComponentInspection
import dev.gaphunter.openapicompanion.inspection.OpenApiYamlUnusedComponentInspection
import dev.gaphunter.openapicompanion.reference.OutsideProjectFiles

/**
 * Components that are used in a way a plain search for `#/components/schemas/Name` doesn't see. Calling one of them
 * unused invites deleting it, so each has to stay unmarked. Every spec here also has a `Lonely` nothing uses, which
 * shows the check did run.
 */
class UsesThatAreEasyToMissTest : BasePlatformTestCase() {

    private val d = "$"
    private val b = 92.toChar().toString() // a backslash

    private fun unused(name: String, text: String): List<String> {
        myFixture.enableInspections(OpenApiYamlUnusedComponentInspection { true }, OpenApiJsonUnusedComponentInspection { true })
        myFixture.configureByText(name, text)
        return myFixture.doHighlighting().mapNotNull { it.description }.filter { it.startsWith("Potentially unused component") }
            .map { it.substringAfter("'").substringBefore("'") }
    }

    private fun yamlSpec(use: String, schemas: String) =
        "openapi: 3.1.0\npaths:\n  /p:\n    get:\n      responses:\n        '200':\n          description: ok\n          content:\n" +
            "            application/json:\n              schema:\n                $use\ncomponents:\n  schemas:\n    Lonely:\n      type: object\n$schemas"

    /** PHP's json_encode writes every slash as `\/` unless told not to. */
    fun `test a JSON ref with escaped slashes is a use`() {
        val ref = "#$b/definitions$b/Pet"
        assertEquals(
            listOf("Lonely"),
            unused("api.json", "{\"swagger\": \"2.0\", \"paths\": {\"$b/p\": {\"$d" + "ref\": \"$ref\"}}, \"definitions\": {\"Pet\": {}, \"Lonely\": {}}}"),
        )
    }

    /** It also writes a letter outside ASCII by its code. */
    fun `test a JSON ref with a character written by its code is a use`() {
        val eAcute = 0xE9.toChar()
        val ref = "#/definitions/Caf${b}u00e9"
        assertEquals(
            listOf("Lonely"),
            unused("api.json", "{\"swagger\": \"2.0\", \"paths\": {\"/p\": {\"$d" + "ref\": \"$ref\"}}, \"definitions\": {\"Caf$eAcute\": {}, \"Lonely\": {}}}"),
        )
    }

    fun `test percent escapes in mixed case are a use`() {
        assertEquals(listOf("Lonely"), unused("api.yaml", yamlSpec("${d}ref: '#/components/schemas/%7bId%7D'", "    '{Id}':\n      type: object\n")))
    }

    fun `test percent escapes on some characters only are a use`() {
        assertEquals(listOf("Lonely"), unused("api.yaml", yamlSpec("${d}ref: '#/components/schemas/Order%20Item(new)'", "    'Order Item(new)':\n      type: object\n")))
        assertEquals("a letter that needs no escape", listOf("Lonely"), unused("api2.yaml", yamlSpec("${d}ref: '#/components/schemas/%50et'", "    Pet:\n      type: object\n")))
    }

    fun `test an escaped pointer into a component is a use of that component only`() {
        assertEquals(
            listOf("Lonely", "Id}"),
            unused("api.yaml", yamlSpec("${d}ref: '#/components/schemas/%7bId%7D/properties/a'", "    '{Id}':\n      type: object\n    'Id}':\n      type: object\n")),
        )
    }

    fun `test an escaped ref in another file is a use`() {
        myFixture.addFileToProject("fragments/a.json", "{\"$d" + "ref\": \"..$b/api.yaml#$b/components$b/schemas$b/Pet\"}")
        assertEquals(listOf("Lonely"), unused("api.yaml", yamlSpec("type: object", "    Pet:\n      type: object\n")))
    }

    /** With the slash as an escape, the index has no word `schemas` for that file: it has `2Fschemas`. */
    fun `test a ref in another file with its slashes as escapes is a use`() {
        val slashes = listOf("%2F", "%2f", "${b}u002F", "${b}u002f")
        for ((index, slash) in slashes.withIndex()) {
            for ((form, ref) in listOf(
                "all" to "#${slash}components${slash}schemas${slash}Pet",
                "the first" to "#${slash}components/schemas/Pet",
                "the middle one" to "#/components${slash}schemas/Pet",
                "the last" to "#/components/schemas${slash}Pet",
            )) {
                val other = myFixture.addFileToProject("other$index.json", "{\"${d}ref\": \"api.yaml$ref\"}")
                assertEquals("$form of $slash", listOf("Lonely"), unused("api.yaml", yamlSpec("type: object", "    Pet:\n      type: object\n")))
                WriteAction.runAndWait<Throwable> { other.virtualFile.delete(this) }
            }
        }
        assertEquals("with none of them", listOf("Lonely", "Pet"), unused("api.yaml", yamlSpec("type: object", "    Pet:\n      type: object\n")))
    }

    fun `test a Swagger 2 ref in another file with its slashes as escapes is a use`() {
        myFixture.addFileToProject("other.json", "{\"${d}ref\": \"api.yaml#%2Fdefinitions%2FPet\"}")
        assertEquals(listOf("Lonely"), unused("api.yaml", "swagger: '2.0'\npaths: {}\ndefinitions:\n  Pet:\n    type: object\n  Lonely:\n    type: object\n"))
    }

    /** In running text nothing marks where a name with spaces ends, so it is searched for by name. */
    fun `test a name with spaces in a comment is a use`() {
        val pet = "    'Pet Shop':\n      type: object\n    'Pet Sho':\n      type: object\n"
        assertEquals(listOf("Lonely", "Pet Sho"), unused("api.yaml", yamlSpec("type: object", pet) + "# see #/components/schemas/Pet Shop for the owner\n"))
    }

    fun `test a malformed escape is no use`() {
        assertEquals(listOf("Lonely", "Pet"), unused("api.yaml", yamlSpec("${d}ref: '#/components/schemas/%ZZPet'", "    Pet:\n      type: object\n")))
    }

    // ---------- YAML anchors and merges ----------

    fun `test a component another part of the file takes through an alias is used`() {
        assertEquals(listOf("Lonely"), unused("api.yaml", yamlSpec("type: object", "    Pet: &pet\n      type: object\n") + "x-pet: *pet\n"))
        assertEquals("by a merge", listOf("Lonely"), unused("b.yaml", yamlSpec("type: object", "    Pet: &pet\n      type: object\n") + "x-pet:\n  <<: *pet\n"))
    }

    fun `test a component inside something an alias takes is used`() {
        val spec = "openapi: 3.0.3\ncomponents: &all\n  schemas:\n    Pet:\n      type: object\npaths: {}\n"
        assertEquals(listOf("Pet"), unused("a.yaml", spec))
        assertEquals(emptyList<String>(), unused("b.yaml", spec + "x-all: *all\n"))
    }

    fun `test a component with an aliased part is used`() {
        val body = "    Pet:\n      type: object\n      properties:\n        name: &name\n          type: string\n"
        assertEquals(listOf("Lonely"), unused("api.yaml", yamlSpec("type: object", body) + "x-name: *name\n"))
    }

    fun `test an alias inside the component to its own anchor is no use`() {
        val body = "    Pet:\n      type: object\n      properties:\n        a: &a\n          type: string\n        b: *a\n"
        assertEquals(listOf("Lonely", "Pet"), unused("api.yaml", yamlSpec("type: object", body)))
    }

    fun `test a component that takes something from elsewhere isn't used by that`() {
        val body = "    Pet:\n      type: object\n      properties:\n        a: *shared\n"
        assertEquals(listOf("Lonely", "Pet"), unused("api.yaml", "x-shared: &shared\n  type: string\n" + yamlSpec("type: object", body)))
    }

    fun `test a merge key in a section isn't a component`() {
        assertEquals(listOf("Lonely"), unused("api.yaml", "x-common: &common\n  Error:\n    type: object\n" + yamlSpec("type: object", "    <<: *common\n")))
    }

    // ---------- a section that lives in another file ----------

    fun `test a section taken from another file isn't a component`() {
        myFixture.addFileToProject("schemas.yaml", "Pet:\n  type: object\n")
        assertEquals(emptyList<String>(), unused("api.yaml", "openapi: 3.0.3\npaths: {}\ncomponents:\n  schemas:\n    ${d}ref: './schemas.yaml'\n"))
        assertEquals(emptyList<String>(), unused("api.json", "{\"openapi\": \"3.0.3\", \"components\": {\"schemas\": {\"$d" + "ref\": \"./schemas.yaml\"}}}"))
    }

    // ---------- a spec outside the project ----------

    /** Only the project can be searched: the refs of this very spec wouldn't be found, so nothing is called unused. */
    fun `test a spec outside the project has no unused components`() {
        val outside = OutsideProjectFiles(myFixture, testRootDisposable)
        try {
            val spec = outside.inMemory("standalone", "spec.yaml", yamlSpec("${d}ref: '#/components/schemas/Pet'", "    Pet:\n      type: object\n"))
            myFixture.enableInspections(OpenApiYamlUnusedComponentInspection { true })
            myFixture.configureFromExistingVirtualFile(spec)
            assertEquals(emptyList<String>(), myFixture.doHighlighting().mapNotNull { it.description }.filter { it.startsWith("Potentially unused component") })
        } finally {
            outside.deleteAll()
        }
    }

    // ---------- schemas with a name of their own (JSON Schema 2020-12) ----------

    fun `test a schema with an anchor or an id of its own isn't called unused`() {
        assertEquals(listOf("Lonely"), unused("a.yaml", yamlSpec("${d}ref: '#pet'", "    Pet:\n      ${d}anchor: pet\n      type: object\n")))
        assertEquals(listOf("Lonely"), unused("b.yaml", yamlSpec("${d}ref: 'https://example.com/pet'", "    Pet:\n      ${d}id: https://example.com/pet\n      type: object\n")))
        assertEquals(
            "one deeper in it",
            listOf("Lonely"),
            unused("c.yaml", yamlSpec("${d}ref: '#name'", "    Pet:\n      type: object\n      properties:\n        name:\n          ${d}anchor: name\n          type: string\n")),
        )
        assertEquals(
            "in JSON",
            listOf("Lonely"),
            unused("d.json", "{\"openapi\": \"3.1.0\", \"components\": {\"schemas\": {\"Lonely\": {}, \"Pet\": {\"$d" + "anchor\": \"pet\"}}}}"),
        )
    }

    fun `test a property called id doesn't count as a name`() {
        assertEquals(listOf("Lonely", "Pet"), unused("api.yaml", yamlSpec("type: object", "    Pet:\n      type: object\n      properties:\n        id:\n          type: string\n")))
    }
}
