package com.jotter.app

import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.widget.PopupMenu
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.snackbar.Snackbar

internal fun MainActivity.showHome() {
    activeNote = null
    screen = Screen.HOME
    val root = vertical()
    root.addView(topRow(Screen.HOME))

    if (searchOpen) {
        val field = EditText(this)
        field.hint = "Search notes"
        field.setSingleLine(true)
        field.setText(searchQuery)
        field.setSelection(field.text.length)
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty()
                refreshList()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        root.addView(field, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(12), 0, dp(12), 0) })
        if (searchQuery.isEmpty()) field.post { showKeyboard(field) }
    }

    syncStatusRow()?.let {
        root.addView(it, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(16), dp(4), dp(16), 0) })
    }
    root.addView(notebookChips())
    activeFilterChips()?.let { root.addView(it) }

    list = vertical()
    list.setPadding(dp(12), dp(4), dp(12), dp(12))
    val scroll = ScrollView(this)
    scroll.addView(list)
    root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

    composer = composerBar()
    root.addView(composer, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(12), 0, dp(12), dp(12)) })
    setContentView(root)
    refreshList()
}

/** Shown only when there is something to say; it is also the sync button. */
private fun MainActivity.syncStatusRow(): View? {
    val pill = syncPill(
        syncClient.isSignedIn,
        db.queuedNoteIds("pending").size,
        db.queuedNoteIds("failed").size,
        syncRunning,
    ) ?: return null
    val row = horizontal()
    row.background = pressable(R.color.card, 8)
    row.minimumHeight = dp(48)
    row.setPadding(dp(14), 0, dp(14), 0)
    row.addView(icon(R.drawable.ic_cloud_off, R.color.accent), LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(10) })
    row.addView(text(pill.text, 14f, R.color.accent, bold = true))
    row.isFocusable = pill.action != PillAction.NONE
    row.setOnClickListener {
        when (pill.action) {
            PillAction.SIGN_IN -> syncSignInDialog()
            PillAction.SYNC -> syncAll()
            PillAction.NONE -> Unit
        }
    }
    return row
}

/** The Notes and Tasks switch, search and More. */
private fun MainActivity.topRow(current: Screen): View {
    val tabs = horizontal()
    tabs.background = box(R.color.card, 10)
    tabs.setPadding(dp(4), dp(4), dp(4), dp(4))
    listOf("Notes" to Screen.HOME, "Tasks" to Screen.TASKS).forEach { (label, target) ->
        val selected = target == current
        val tab = text(label, 15f, if (selected) R.color.ink else R.color.muted, bold = true)
        tab.gravity = Gravity.CENTER
        if (selected) tab.background = box(R.color.raised, 8)
        tab.isSelected = selected
        tab.isFocusable = true
        tab.setOnClickListener { if (target == Screen.HOME) showHome() else showTasks() }
        tabs.addView(tab, LinearLayout.LayoutParams(0, dp(48), 1f))
    }
    val row = horizontal()
    row.setPadding(dp(16), dp(10), dp(8), dp(4))
    row.addView(tabs, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(4) })
    row.addView(iconButton(R.drawable.ic_search, "Search") {
        searchOpen = !searchOpen || current != Screen.HOME
        if (!searchOpen) searchQuery = ""
        showHome()
    })
    row.addView(iconButton(R.drawable.ic_settings, "More") { showMore() })
    return row
}

private fun MainActivity.scrollingRow(row: LinearLayout): View {
    val scroll = HorizontalScrollView(this)
    scroll.isHorizontalScrollBarEnabled = false
    scroll.setPadding(dp(16), 0, dp(8), 0)
    scroll.addView(row)
    return scroll
}

private fun MainActivity.notebookChips(): View {
    val row = horizontal()
    row.addView(chip("All", selectedNotebookId == null, null) { selectedNotebookId = null; showHome() })
    db.listNotebooks().forEach { notebook ->
        row.addView(chip(notebook.name, selectedNotebookId == notebook.id, notebookColor(notebook.id)) {
            selectedNotebookId = notebook.id
            showHome()
        })
    }
    row.addView(chip("Filter", false, null) { filterSheet() })
    return scrollingRow(row)
}

private fun MainActivity.activeFilterChips(): View? {
    val active = mutableListOf<Pair<String, () -> Unit>>()
    selectedTagId?.let { id ->
        db.listTags().firstOrNull { it.id == id }?.let { tag -> active.add("#${tag.name}" to { selectedTagId = null }) }
    }
    if (filterChecklists) active.add("Checklists" to { filterChecklists = false })
    if (filterFiles) active.add("Files" to { filterFiles = false })
    if (includeArchived) active.add("Archived shown" to { includeArchived = false })
    if (active.isEmpty()) return null
    val row = horizontal()
    active.forEach { (label, clear) ->
        val chip = chip("$label  ✕", true, null) { clear(); showHome() }
        chip.contentDescription = "Remove filter $label"
        row.addView(chip)
    }
    return scrollingRow(row)
}

private fun MainActivity.filterSheet() {
    val sheet = BottomSheetDialog(this)
    val body = vertical()
    body.setPadding(dp(16), dp(20), dp(16), dp(24))
    body.addView(text("Filter", 18f, bold = true))
    fun toggle(label: String, checked: Boolean, set: (Boolean) -> Unit) {
        val check = CheckBox(this)
        check.text = label
        check.isChecked = checked
        check.minHeight = dp(48)
        check.setOnCheckedChangeListener { _, value -> set(value); showHome() }
        body.addView(check)
    }
    toggle("Only checklists", filterChecklists) { filterChecklists = it }
    toggle("Only notes with files", filterFiles) { filterFiles = it }
    toggle("Show archived", includeArchived) { includeArchived = it }
    val tags = db.listTags()
    if (tags.isNotEmpty()) {
        val row = horizontal()
        tags.forEach { tag ->
            row.addView(chip("#${tag.name}", selectedTagId == tag.id, null) {
                selectedTagId = if (selectedTagId == tag.id) null else tag.id
                sheet.dismiss()
                showHome()
            })
        }
        body.addView(HorizontalScrollView(this).apply { addView(row) })
    }
    body.addView(rowButton(R.drawable.ic_add, "New notebook") { sheet.dismiss(); addNotebookDialog() })
    sheet.setContentView(body)
    sheet.show()
}

internal fun MainActivity.refreshList() {
    list.removeAllViews()
    val waiting = (db.queuedNoteIds("pending") + db.queuedNoteIds("failed")).toSet()
    val notebooks = db.listNotebooks().associateBy { it.id }
    val notes = db.listNotes(searchQuery, selectedNotebookId, selectedTagId, includeArchived).filter { note ->
        (!filterChecklists || Checklist.lines(note.content).isNotEmpty()) &&
            (!filterFiles || db.listAttachments(note.id).isNotEmpty())
    }
    if (notes.isEmpty()) {
        val filtered = searchQuery.isNotBlank() || selectedNotebookId != null || selectedTagId != null ||
            filterChecklists || filterFiles
        val empty = text(if (filtered) "No notes match." else "No notes yet. Write one below.", 15f, R.color.muted)
        empty.gravity = Gravity.CENTER
        empty.setPadding(dp(16), dp(48), dp(16), 0)
        list.addView(empty)
        return
    }
    val (pinned, others) = notes.partition { it.isPinned }
    if (pinned.isNotEmpty()) {
        list.addView(sectionLabel("Pinned"))
        list.addView(columns(pinned, waiting, notebooks))
        if (others.isNotEmpty()) list.addView(sectionLabel("Notes"))
    }
    list.addView(columns(others, waiting, notebooks))
}

internal fun MainActivity.sectionLabel(label: String): View {
    val view = text(label, 13f, R.color.muted, bold = true)
    view.setPadding(dp(4), dp(10), dp(4), dp(6))
    return view
}

/** Two columns, each note going to the shorter one. One column when text is large. */
private fun MainActivity.columns(notes: List<Note>, waiting: Set<String>, notebooks: Map<String, Notebook>): View {
    val count = if (resources.configuration.fontScale >= 1.3f) 1 else 2
    val columns = List(count) { vertical() }
    val heights = IntArray(count)
    notes.forEach { note ->
        var target = 0
        heights.indices.forEach { if (heights[it] < heights[target]) target = it }
        columns[target].addView(noteCard(note, note.id in waiting, notebooks[note.notebookId]))
        heights[target] += 5 + note.title.length / 18 + minOf(5, note.content.length / 24 + note.content.count { it == '\n' })
    }
    val row = horizontal()
    row.gravity = Gravity.TOP
    columns.forEach {
        row.addView(it, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
    }
    return row
}

private fun MainActivity.noteCard(note: Note, waiting: Boolean, notebook: Notebook?): View {
    val card = vertical()
    card.background = pressable(R.color.card, 16)
    card.setPadding(dp(14), dp(14), dp(14), dp(12))
    card.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(8) }
    card.addView(text(note.title.ifBlank { "Untitled" }, 16f, bold = true))

    val preview = note.content.take(200).replace("- [ ] ", "☐ ").replace("- [x] ", "☑ ").trim()
    if (preview.isNotEmpty()) {
        val body = text(preview, 13f, R.color.muted)
        body.maxLines = 5
        body.ellipsize = TextUtils.TruncateAt.END
        body.setPadding(0, dp(6), 0, 0)
        card.addView(body)
    }
    if (notebook != null) {
        val row = horizontal()
        row.setPadding(0, dp(10), 0, 0)
        row.addView(dot(notebookColor(notebook.id)))
        row.addView(text(notebook.name, 12f, R.color.muted))
        card.addView(row)
    }
    if (note.isArchived) card.addView(text("Archived", 12f, R.color.muted))
    if (waiting && syncClient.isSignedIn) {
        val row = horizontal()
        row.setPadding(0, dp(8), 0, 0)
        row.addView(icon(R.drawable.ic_cloud_off, R.color.accent), LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(6) })
        row.addView(text("Waiting to sync", 12f, R.color.accent, bold = true))
        card.addView(row)
    }
    card.isFocusable = true
    card.setOnClickListener { openEditor(note.id) }
    card.setOnLongClickListener { cardMenu(card, note); true }
    return card
}

private fun MainActivity.cardMenu(anchor: View, note: Note) {
    val popup = PopupMenu(this, anchor)
    popup.menu.add(if (note.isPinned) "Unpin" else "Pin").setOnMenuItemClickListener {
        db.pinNote(note.id, !note.isPinned); showHome(); true
    }
    popup.menu.add(if (note.isArchived) "Unarchive" else "Archive").setOnMenuItemClickListener {
        archiveWithUndo(note); true
    }
    popup.menu.add("Copy").setOnMenuItemClickListener { db.duplicateNote(note.id); showHome(); true }
    popup.menu.add("Delete").setOnMenuItemClickListener { deleteWithUndo(note.id); true }
    popup.show()
}

internal fun MainActivity.archiveWithUndo(note: Note) {
    if (db.getNote(note.id) == null) return showHome()
    db.archiveNote(note.id, !note.isArchived)
    showHome()
    undoBar(if (note.isArchived) "Unarchived" else "Archived") { db.archiveNote(note.id, note.isArchived) }
}

internal fun MainActivity.deleteWithUndo(noteId: String) {
    // An untouched new note is already gone by the time this runs.
    if (db.getNote(noteId) == null) return showHome()
    db.deleteNote(noteId)
    showHome()
    undoBar("Moved to trash") { db.restoreNote(noteId) }
}

private fun MainActivity.undoBar(message: String, undo: () -> Unit) {
    Snackbar.make(composer, message, Snackbar.LENGTH_LONG)
        .setAnchorView(composer)
        .setBackgroundTint(color(R.color.raised))
        .setTextColor(color(R.color.ink))
        .setActionTextColor(color(R.color.accent))
        .setAction("Undo") { undo(); showHome() }
        .show()
}

private fun MainActivity.composerBar(): View {
    val bar = horizontal()
    bar.background = box(R.color.raised, 16, R.color.outline)
    bar.setPadding(dp(4), dp(4), dp(4), dp(4))
    val write = text("Write a note", 15f, R.color.muted)
    write.gravity = Gravity.CENTER_VERTICAL
    write.setPadding(dp(14), 0, 0, 0)
    write.isFocusable = true
    write.setOnClickListener { startNote("") }
    write.setOnLongClickListener { templatePickerDialog(); true }
    bar.addView(write, LinearLayout.LayoutParams(0, dp(48), 1f))
    bar.addView(iconButton(R.drawable.ic_checklist, "New checklist") { startNote("- [ ] ") })
    bar.addView(iconButton(R.drawable.ic_camera, "New photo note") { startPickerNote { capturePhoto.launch(null) } })
    bar.addView(iconButton(R.drawable.ic_mic, "New audio note") { startPickerNote { pickAttachment.launch("audio/*") } })
    return bar
}

/** A full-width tappable row, used by the sheets and the More screen. */
internal fun MainActivity.rowButton(iconRes: Int?, label: String, onClick: () -> Unit): View {
    val row = horizontal()
    row.background = pressable(R.color.card, 8)
    row.minimumHeight = dp(52)
    row.setPadding(dp(12), 0, dp(12), 0)
    if (iconRes != null) {
        row.addView(icon(iconRes, R.color.muted), LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(14) })
    }
    row.addView(text(label, 15f))
    row.isFocusable = true
    row.setOnClickListener { onClick() }
    row.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) }
    return row
}

internal fun MainActivity.showMore() {
    activeNote = null
    screen = Screen.MORE
    val body = vertical()
    body.setPadding(dp(16), dp(4), dp(16), dp(24))
    listOf<Pair<String, () -> Unit>>(
        "Sync now" to { syncAll() },
        "Sync queue" to { syncQueueDialog() },
        "Saved searches" to { savedSearchesDialog() },
        "Save current search" to { saveCurrentSearchDialog() },
        "New from template" to { templatePickerDialog() },
        "Templates" to { templatesDialog() },
        "Attachment text queue" to { attachmentQueueDialog() },
        "Agenda" to { calendarAgendaDialog() },
        "Shortcuts" to { shortcutsDialog() },
        "Export backup" to { exportBackup() },
        "Activity" to { activityDialog() },
        "Settings" to { settingsDialog() },
    ).forEach { (label, action) -> body.addView(rowButton(null, label, action)) }

    val header = horizontal()
    header.setPadding(dp(8), dp(10), dp(16), dp(4))
    header.addView(iconButton(R.drawable.ic_back, "Back") { showHome() })
    header.addView(text("More", 20f, bold = true))

    val root = vertical()
    root.addView(header)
    val scroll = ScrollView(this)
    scroll.addView(body)
    root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
    setContentView(root)
}

internal fun MainActivity.showTasks() {
    activeNote = null
    screen = Screen.TASKS
    val body = vertical()
    body.setPadding(dp(12), dp(8), dp(12), dp(24))
    val tasks = db.listTasks()
    if (tasks.isEmpty()) {
        val empty = text("No tasks yet. Add one from a note.", 15f, R.color.muted)
        empty.gravity = Gravity.CENTER
        empty.setPadding(dp(16), dp(48), dp(16), 0)
        body.addView(empty)
    }
    tasks.forEach { task -> body.addView(taskRow(task) { showTasks() }) }

    val root = vertical()
    root.addView(topRow(Screen.TASKS))
    val scroll = ScrollView(this)
    scroll.addView(body)
    root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
    setContentView(root)
}

internal fun MainActivity.taskRow(task: TaskItem, onChanged: () -> Unit): View {
    val row = horizontal()
    row.background = box(R.color.card, 10)
    row.setPadding(dp(4), dp(4), dp(4), dp(4))
    row.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(6) }

    val check = CheckBox(this)
    check.isChecked = task.done
    check.contentDescription = task.title
    check.setOnCheckedChangeListener { _, checked -> db.toggleTask(task.id, checked); onChanged() }
    row.addView(check, LinearLayout.LayoutParams(dp(48), dp(48)))

    val details = listOfNotNull(
        task.dueAt?.let { "Due ${formatDateTime(it)}" },
        listOf(null, "Medium priority", "High priority").getOrNull(task.priority),
    ).joinToString(", ")
    val label = vertical()
    label.addView(text(task.title, 15f, if (task.done) R.color.muted else R.color.ink))
    if (details.isNotEmpty()) label.addView(text(details, 12f, R.color.muted))
    if (screen == Screen.TASKS) label.setOnClickListener { task.noteId?.let { openEditor(it) } }
    row.addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
    row.addView(iconButton(R.drawable.ic_calendar, "Schedule ${task.title}", R.color.muted) { editTaskDialog(task) })
    return row
}
