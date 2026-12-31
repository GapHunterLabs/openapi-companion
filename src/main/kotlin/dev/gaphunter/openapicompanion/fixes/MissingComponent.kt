package dev.gaphunter.openapicompanion.fixes

import dev.gaphunter.openapicompanion.detection.OpenApiDetector.SpecVersion
import dev.gaphunter.openapicompanion.example.SpecPointer

/**
 * A component a same-file ref names and the spec doesn't have: where it goes, what it is called and what it starts
 * with. The content is the least that is valid for its kind, to be filled in: nothing is guessed from how the ref is
 * used.
 */
data class MissingComponent(val section: List<String>, val name: String, val content: Map<String, Any>) {

    val path: List<String> get() = section + name

    companion object {
        private val TYPE_OBJECT = mapOf("type" to "object")
        private val TYPE_STRING = mapOf("type" to "string")

        /** The kinds every OpenAPI 3.x version has. `pathItems` and `mediaTypes` exist only in some of them. */
        private val OPENAPI_3: Map<List<String>, (String) -> Map<String, Any>> = mapOf(
            listOf("components", "schemas") to { _ -> TYPE_OBJECT },
            listOf("components", "responses") to { _ -> mapOf("description" to "TODO") },
            listOf("components", "parameters") to { name -> mapOf("name" to name, "in" to "query", "schema" to TYPE_STRING) },
            listOf("components", "examples") to { _ -> emptyMap() },
            listOf("components", "requestBodies") to { _ -> mapOf("content" to mapOf("application/json" to mapOf("schema" to TYPE_OBJECT))) },
            listOf("components", "headers") to { _ -> mapOf("schema" to TYPE_STRING) },
            listOf("components", "links") to { _ -> emptyMap() },
            listOf("components", "callbacks") to { _ -> emptyMap() },
        )
        private val SWAGGER_2: Map<List<String>, (String) -> Map<String, Any>> = mapOf(
            listOf("definitions") to { _ -> TYPE_OBJECT },
            listOf("parameters") to { name -> mapOf("name" to name, "in" to "query", "type" to "string") },
            listOf("responses") to { _ -> mapOf("description" to "TODO") },
        )

        /** The names the OpenAPI 3.x specification allows for a component. Swagger 2.0 sets no rule. */
        private val OPENAPI_3_NAME = Regex("^[A-Za-z0-9._-]+$")
        private const val MAX_NAME_LENGTH = 200

        /**
         * Null when the ref doesn't name exactly one component of this file: a ref into another file, one that goes on
         * into the component (`#/components/schemas/Pet/properties/id`), a section that isn't one of the above, or a
         * name the spec doesn't allow.
         */
        fun of(refText: String, version: SpecVersion): MissingComponent? {
            if (!refText.startsWith("#/")) return null
            val pointer = SpecPointer.percentDecode(refText.substring(1)) ?: return null
            val segments = pointer.substring(1).split("/").map { it.replace("~1", "/").replace("~0", "~") }
            val section = segments.dropLast(1)
            val name = segments.last()
            val content = (if (version == SpecVersion.OPENAPI_3) OPENAPI_3 else SWAGGER_2)[section] ?: return null
            if (!isAllowed(name, version)) return null
            return MissingComponent(section, name, content(name))
        }

        private fun isAllowed(name: String, version: SpecVersion): Boolean = when {
            name.length > MAX_NAME_LENGTH || name.isBlank() || name != name.trim() -> false
            version == SpecVersion.OPENAPI_3 -> OPENAPI_3_NAME.matches(name)
            // A `$ref` key and a merge key mean something else. The rest can be written on one line, in quotes.
            name == "\$ref" || name == "<<" -> false
            else -> name.none { it.isISOControl() || it.isSurrogate() || it.category in UNWRITABLE }
        }

        private val UNWRITABLE = setOf(CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR, CharCategory.FORMAT, CharCategory.UNASSIGNED)
    }
}
