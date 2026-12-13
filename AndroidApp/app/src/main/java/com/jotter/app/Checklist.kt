package com.jotter.app

/**
 * Checklist lines live inside the note's plain text as `- [ ] ` and `- [x] `.
 * Every edit here returns the whole string, so nothing else in it can change.
 */
object Checklist {
    private const val OPEN = "- [ ] "

    /** Offsets into the note text. [end] excludes the newline. */
    data class Line(val start: Int, val prefixEnd: Int, val end: Int, val checked: Boolean)

    fun lines(content: String): List<Line> {
        var start = 0
        return content.split('\n').mapNotNull { text ->
            val at = start
            start += text.length + 1
            val checked = text.startsWith("- [x]")
            val box = checked || text.startsWith("- [ ]")
            // "- [ ]" alone counts; "- [ ]x" is ordinary text.
            if (!box || (text.length > 5 && text[5] != ' ')) null
            else Line(at, at + minOf(text.length, OPEN.length), at + text.length, checked)
        }
    }

    fun toggle(content: String, line: Line): String =
        content.replaceRange(line.start + 3, line.start + 4, if (line.checked) " " else "x")

    /** Turns the cursor's line into an item, or starts a new item below one. Returns text and cursor. */
    fun addItem(content: String, cursor: Int): Pair<String, Int> {
        val at = cursor.coerceIn(0, content.length)
        val lineStart = content.lastIndexOf('\n', at - 1).let { if (at == 0) 0 else it + 1 }
        val item = lines(content).firstOrNull { it.start == lineStart }
        return if (item == null) {
            content.substring(0, lineStart) + OPEN + content.substring(lineStart) to at + OPEN.length
        } else {
            content.substring(0, item.end) + "\n" + OPEN + content.substring(item.end) to item.end + 1 + OPEN.length
        }
    }

    /** Call with the cursor just after a typed newline. Null means leave the text alone. */
    fun afterNewline(content: String, cursor: Int): Pair<String, Int>? {
        if (cursor < 1 || cursor > content.length || content[cursor - 1] != '\n') return null
        val previous = lines(content).firstOrNull { it.end == cursor - 1 } ?: return null
        return if (previous.prefixEnd == previous.end) {
            content.removeRange(previous.start, cursor) to previous.start
        } else {
            content.substring(0, cursor) + OPEN + content.substring(cursor) to cursor + OPEN.length
        }
    }
}
