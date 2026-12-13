package com.jotter.app

import android.annotation.SuppressLint
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.format.Formatter
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat

internal fun MainActivity.openEditor(noteId: String, focusText: Boolean = false) {
    flushAutosave()
    val note = db.getNote(noteId) ?: return
    if (noteId != editingId) {
        undoStack.clear()
        redoStack.clear()
        lastHistoryAt = 0L
        editingId = noteId
    }
    activeNote = note
    screen = Screen.EDITOR

    val title = EditText(this)
    title.hint = "Title"
    title.textSize = 22f
    title.typeface = font(R.font.ibm_plex_sans_semibold)
    title.background = null
    title.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
    title.setText(if (note.title == "Untitled") "" else note.title)

    val content = EditText(this)
    content.hint = "Start writing"
    content.textSize = 16f
    content.background = null
    content.gravity = Gravity.TOP
    content.minHeight = dp(160)
    content.setLineSpacing(dp(4).toFloat(), 1f)
    content.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    content.setText(note.content)
    decorateChecklist(content.text)

    fun snapshot() = title.text.toString() to content.text.toString()
    fun apply(state: Pair<String, String>) {
        suppressEditorHistory = true
        title.setText(state.first)
        content.setText(state.second)
        decorateChecklist(content.text)
        title.setSelection(title.text.length)
        content.setSelection(content.text.length)
        suppressEditorHistory = false
        scheduleAutosave(noteId, title, content)
    }

    val watcher = object : TextWatcher {
        private var previous = snapshot()
        private var at = 0
        private var removed = 0
        private var added = 0

        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            if (!suppressEditorHistory) previous = snapshot()
        }

        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            if (suppressEditorHistory) return
            at = start
            removed = before
            added = count
        }

        override fun afterTextChanged(s: Editable?) {
            if (suppressEditorHistory || s == null) return
            if (s === content.text) {
                suppressEditorHistory = true
                continueChecklist(s, previous.second, at, removed, added)
                decorateChecklist(s)
                suppressEditorHistory = false
            }
            if (undoStack.lastOrNull() != previous) {
                undoStack.add(previous)
                if (undoStack.size > 100) undoStack.removeAt(0)
            }
            redoStack.clear()
            scheduleAutosave(noteId, title, content)
        }
    }
    title.addTextChangedListener(watcher)
    content.addTextChangedListener(watcher)
    enableCheckboxTaps(content)

    val page = vertical()
    page.setPadding(dp(16), 0, dp(16), dp(16))
    page.addView(title, LinearLayout.LayoutParams(MATCH, WRAP))
    page.addView(content, LinearLayout.LayoutParams(MATCH, WRAP))
    noteDetails(page, note)
    val scroll = ScrollView(this)
    scroll.isFillViewport = true
    scroll.addView(page)

    val banner = horizontal()
    banner.setBackgroundColor(color(R.color.raised))
    banner.setPadding(dp(20), dp(8), dp(20), dp(8))
    banner.addView(icon(R.drawable.ic_lock, R.color.muted), LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(8) })
    banner.addView(text("Title and text encrypted on this device", 12f, R.color.muted))

    val toolbar = horizontal()
    toolbar.setBackgroundColor(color(R.color.card))
    toolbar.setPadding(dp(4), dp(6), dp(4), dp(6))
    fun tool(label: String, iconRes: Int, tint: Int = R.color.ink, action: (View) -> Unit) {
        val button = vertical()
        button.background = pressable(R.color.card, 10)
        button.gravity = Gravity.CENTER
        button.minimumHeight = dp(56)
        button.addView(icon(iconRes, tint), LinearLayout.LayoutParams(dp(22), dp(22)))
        val name = text(label, 12f, bold = true)
        name.gravity = Gravity.CENTER
        name.setPadding(0, dp(4), 0, 0)
        button.addView(name)
        button.isFocusable = true
        button.setOnClickListener(action)
        toolbar.addView(button, LinearLayout.LayoutParams(0, WRAP, 1f))
    }
    tool("Checklist", R.drawable.ic_checklist) {
        val (next, cursor) = Checklist.addItem(content.text.toString(), content.selectionStart.coerceAtLeast(0))
        content.requestFocus()
        content.text.replace(0, content.text.length, next)
        content.setSelection(cursor.coerceAtMost(content.text.length))
    }
    tool("Add", R.drawable.ic_add, R.color.accent) { addSheet(noteId) }
    tool("Undo", R.drawable.ic_undo) {
        if (undoStack.isNotEmpty()) {
            redoStack.add(snapshot())
            apply(undoStack.removeAt(undoStack.lastIndex))
        }
    }
    tool("Redo", R.drawable.ic_redo) {
        if (redoStack.isNotEmpty()) {
            undoStack.add(snapshot())
            apply(redoStack.removeAt(redoStack.lastIndex))
        }
    }
    tool("More", R.drawable.ic_more) { editorMenu(it, noteId) }

    val root = vertical()
    root.addView(editorTopBar(note))
    root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
    root.addView(banner)
    root.addView(toolbar)
    setContentView(root)
    if (focusText) {
        content.setSelection(content.text.length)
        content.post { showKeyboard(content) }
    }
}

private fun MainActivity.editorTopBar(note: Note): View {
    val bar = horizontal()
    bar.setPadding(dp(8), dp(8), dp(8), dp(4))
    bar.addView(iconButton(R.drawable.ic_back, "Back") { leaveEditor(); showHome() })
    val notebook = db.listNotebooks().firstOrNull { it.id == note.notebookId }
    bar.addView(chip(notebook?.name ?: "Notebook", false, notebook?.let { notebookColor(it.id) }) {
        flushAutosave()
        moveNotebookDialog(note.id)
    })
    bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
    val pinTint = if (note.isPinned) R.color.accent else R.color.ink
    bar.addView(iconButton(R.drawable.ic_pin, if (note.isPinned) "Unpin" else "Pin", pinTint) {
        flushAutosave()
        db.pinNote(note.id, !note.isPinned)
        openEditor(note.id)
    })
    bar.addView(iconButton(R.drawable.ic_overflow, "Note actions") { editorMenu(it, note.id) })
    return bar
}

private fun MainActivity.editorMenu(anchor: View, noteId: String) {
    flushAutosave()
    val note = db.getNote(noteId) ?: return
    val popup = PopupMenu(this, anchor)
    popup.menu.add("AI").setOnMenuItemClickListener { aiDialog(noteId); true }
    popup.menu.add("Team").setOnMenuItemClickListener { collaborationDialog(noteId); true }
    popup.menu.add("Copy").setOnMenuItemClickListener {
        db.duplicateNote(noteId)?.let { openEditor(it.id) }
        true
    }
    popup.menu.add(if (note.isArchived) "Unarchive" else "Archive").setOnMenuItemClickListener {
        leaveEditor(); archiveWithUndo(note); true
    }
    popup.menu.add("Delete").setOnMenuItemClickListener {
        leaveEditor(); deleteWithUndo(noteId); true
    }
    popup.show()
}

/** Enter carries the list on; Backspace into a box removes the whole box. */
private fun continueChecklist(text: Editable, before: String, at: Int, removed: Int, added: Int) {
    if (added - removed == 1 && text.getOrNull(at + added - 1) == '\n') {
        val now = text.toString()
        val cursor = at + added
        val (next, moved) = Checklist.afterNewline(now, cursor) ?: return
        if (next.length > now.length) text.insert(cursor, next.substring(cursor, moved))
        else text.delete(moved, cursor)
    } else if (removed == 1 && added == 0) {
        val line = Checklist.lines(before).firstOrNull { at >= it.start && at < it.prefixEnd } ?: return
        text.delete(line.start, line.prefixEnd - 1)
    }
}

@SuppressLint("ClickableViewAccessibility")
private fun MainActivity.enableCheckboxTaps(content: EditText) {
    fun toggle(line: Checklist.Line) {
        content.text.replace(line.start + 3, line.start + 4, if (line.checked) " " else "x")
    }
    fun boxAt(event: MotionEvent): Checklist.Line? {
        val layout = content.layout ?: return null
        if (event.x - content.totalPaddingLeft > checkboxWidth() + dp(8)) return null
        val row = layout.getLineForVertical((event.y - content.totalPaddingTop + content.scrollY).toInt())
        val start = layout.getLineStart(row)
        return Checklist.lines(content.text.toString()).firstOrNull { it.start == start }
    }
    var pressed: Checklist.Line? = null
    content.setOnTouchListener { _, event ->
        if (event.actionMasked == MotionEvent.ACTION_DOWN) pressed = boxAt(event)
        val consumed = pressed != null
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            pressed?.let { if (boxAt(event) == it) toggle(it) }
            pressed = null
        }
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) pressed = null
        consumed
    }
    // The boxes are drawn, not views, so screen readers get an action instead.
    ViewCompat.addAccessibilityAction(content, "Tick or untick this line") { _, _ ->
        val cursor = content.selectionStart
        val line = Checklist.lines(content.text.toString()).firstOrNull { cursor >= it.start && cursor <= it.end }
        line?.let { toggle(it) }
        line != null
    }
}

/** Everything attached to the note, one row each. */
private fun MainActivity.noteDetails(page: LinearLayout, note: Note) {
    fun heading(label: String) = page.addView(sectionLabel(label))
    fun row(iconRes: Int, title: String, detail: String) {
        val view = horizontal()
        view.background = box(R.color.card, 10)
        view.setPadding(dp(14), dp(10), dp(14), dp(10))
        view.addView(icon(iconRes, R.color.accent), LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(12) })
        val words = vertical()
        words.addView(text(title, 14f, bold = true))
        if (detail.isNotBlank()) words.addView(text(detail, 12f, R.color.muted))
        view.addView(words)
        page.addView(view, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(6) })
    }

    val tasks = db.listTasks(note.id)
    if (tasks.isNotEmpty()) {
        heading("Tasks")
        tasks.forEach { task -> page.addView(taskRow(task) { openEditor(note.id) }) }
    }
    val attachments = db.listAttachments(note.id)
    if (attachments.isNotEmpty()) {
        heading("Attachments")
        attachments.forEach {
            val size = Formatter.formatShortFileSize(this, it.fileSize)
            val detail = listOf("${it.mimeType}, $size", it.previewText).filter(String::isNotBlank).joinToString("\n")
            row(R.drawable.ic_file, it.fileName, detail)
        }
    }
    val events = db.listCalendarLinks(note.id)
    if (events.isNotEmpty()) {
        heading("Calendar")
        events.forEach { row(R.drawable.ic_calendar, it.title, formatDateTime(it.startsAt)) }
    }
    val shares = db.listShares(note.id)
    if (shares.isNotEmpty()) {
        heading("Shared with")
        shares.forEach { row(R.drawable.ic_share, it.recipient, it.permission) }
    }
    val comments = db.listComments(note.id)
    if (comments.isNotEmpty()) {
        heading("Comments")
        comments.forEach { row(R.drawable.ic_history, it.body, it.author) }
    }
    val tags = db.noteTags(note.id)
    if (tags.isNotEmpty()) {
        val line = text(tags.joinToString(" ") { "#${it.name}" }, 13f, R.color.accent)
        line.setPadding(dp(4), dp(10), 0, 0)
        page.addView(line)
    }
    note.sourceUrl?.let {
        val line = text("Source: $it", 12f, R.color.muted)
        line.setPadding(dp(4), dp(8), 0, 0)
        page.addView(line)
    }
}
