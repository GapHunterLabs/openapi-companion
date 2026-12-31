package dev.gaphunter.openapicompanion.fixes

/** One replacement in a file's text, from [start] to [end] (excluded). When they are equal it inserts. */
data class TextEdit(val start: Int, val end: Int, val replacement: String) {
    val removesText: Boolean get() = end > start
}

object TextEdits {

    /** [text] with every edit made. The edits must not overlap; two at the same place keep the order of the list. */
    fun apply(text: String, edits: List<TextEdit>): String {
        val result = StringBuilder(text)
        for (edit in inApplyOrder(edits)) result.replace(edit.start, edit.end, edit.replacement)
        return result.toString()
    }

    /** Where [offset] is once every edit is made. Inside a replaced text, it stays as far from its start as it can. */
    fun moved(offset: Int, edits: List<TextEdit>): Int {
        val before = edits.filter { it.end <= offset }.sumOf { it.replacement.length - (it.end - it.start) }
        val around = edits.find { it.start < offset && offset < it.end } ?: return offset + before
        return around.start + before + minOf(offset - around.start, around.replacement.length)
    }

    /** Last one first, so an edit never moves the offsets of the ones still to make. */
    fun inApplyOrder(edits: List<TextEdit>): List<TextEdit> =
        edits.withIndex().sortedWith(compareByDescending<IndexedValue<TextEdit>> { it.value.start }.thenByDescending { it.index }).map { it.value }
}
