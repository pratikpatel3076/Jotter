package com.jotter.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

internal enum class Screen { HOME, TASKS, MORE, EDITOR }

class MainActivity : AppCompatActivity() {
    internal lateinit var db: JotterDb
    internal lateinit var attachmentStore: AttachmentStore
    internal lateinit var syncClient: SyncClient
    internal lateinit var list: LinearLayout
    internal lateinit var composer: View
    internal var screen = Screen.HOME
    internal var activeNote: Note? = null
    /** The note whose undo history is loaded. */
    internal var editingId: String? = null
    /** A note just created by the composer (id to initial text), discarded if left untouched. */
    private var freshNote: Pair<String, String>? = null
    private var waitingForPicker = false
    private val autosaveHandler = Handler(Looper.getMainLooper())
    private var autosaveTask: Runnable? = null
    internal var selectedNotebookId: String? = null
    internal var selectedTagId: String? = null
    internal var includeArchived = false
    internal var filterChecklists = false
    internal var filterFiles = false
    internal var searchQuery = ""
    internal var searchOpen = false
    internal var syncRunning = false
    internal val undoStack = mutableListOf<Pair<String, String>>()
    internal val redoStack = mutableListOf<Pair<String, String>>()
    internal var suppressEditorHistory = false
    internal var lastHistoryAt = 0L

    internal val pickAttachment = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val note = activeNote ?: return@registerForActivityResult
        if (uri != null) db.addAttachment(attachmentStore.importUri(note.id, uri))
        afterPicker(note.id, added = uri != null)
    }

    internal val capturePhoto = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        val note = activeNote ?: return@registerForActivityResult
        if (bitmap != null) db.addAttachment(attachmentStore.importBitmap(note.id, bitmap))
        afterPicker(note.id, added = bitmap != null)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // targetSdk 35+ draws edge-to-edge: keep every screen clear of the status and navigation bars.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        db = JotterDb(this, JotterDb.getOrCreateUserPassword(this))
        attachmentStore = AttachmentStore(this)
        syncClient = SyncClient(this)
        handleShareIntent(intent)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    screen == Screen.EDITOR -> { leaveEditor(); showHome() }
                    screen != Screen.HOME -> showHome()
                    searchOpen -> { searchOpen = false; searchQuery = ""; showHome() }
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })
        val open = savedInstanceState?.getString(OPEN_NOTE)
        if (open != null && db.getNote(open) != null) openEditor(open) else showHome()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // The camera or picker may destroy this activity; its result needs the note back.
        if (screen == Screen.EDITOR || waitingForPicker) outState.putString(OPEN_NOTE, activeNote?.id)
    }

    override fun onStop() {
        flushAutosave()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        flushAutosave()
        handleShareIntent(intent)
        showHome()
    }

    internal fun startNote(content: String) {
        val note = db.createNote("", content, notebookId = selectedNotebookId ?: JotterDb.DEFAULT_NOTEBOOK_ID)
        freshNote = note.id to content
        openEditor(note.id, focusText = true)
    }

    /** A note that exists only to hold what the camera or file picker returns. */
    internal fun startPickerNote(launch: () -> Unit) {
        val note = db.createNote("", "", notebookId = selectedNotebookId ?: JotterDb.DEFAULT_NOTEBOOK_ID)
        freshNote = note.id to ""
        activeNote = note
        waitingForPicker = true
        launch()
    }

    private fun afterPicker(noteId: String, added: Boolean) {
        val cancelledNewNote = waitingForPicker && !added
        waitingForPicker = false
        if (cancelledNewNote) {
            leaveEditor()
            showHome()
        } else {
            openEditor(noteId)
        }
    }

    internal fun leaveEditor() {
        flushAutosave()
        freshNote?.let { (id, initial) -> db.discardIfEmpty(id, "Untitled", initial) }
        freshNote = null
        activeNote = null
        editingId = null
    }

    internal fun showKeyboard(view: View) {
        view.requestFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(view, 0)
    }

    private fun handleShareIntent(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val title = intent.getStringExtra(Intent.EXTRA_TITLE) ?: "Web clip"
        val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (!text.isNullOrBlank()) {
            db.createNote(title, text, "webclip", text.takeIf { it.startsWith("http") })
        } else if (stream != null) {
            val note = db.createNote("Shared attachment", "", "file")
            db.addAttachment(attachmentStore.importUri(note.id, stream))
        }
    }

    internal fun scheduleAutosave(noteId: String, title: EditText, content: EditText) {
        autosaveTask?.let { autosaveHandler.removeCallbacks(it) }
        autosaveTask = Runnable {
            autosaveTask = null
            val current = db.getNote(noteId) ?: return@Runnable
            val newTitle = title.text.toString().ifBlank { "Untitled" }
            val newContent = content.text.toString()
            if (current.title == newTitle && current.content == newContent) return@Runnable
            val now = System.currentTimeMillis()
            if (now - lastHistoryAt > 30_000) {
                db.createHistory(current)
                lastHistoryAt = now
            }
            activeNote = db.saveNote(current.copy(title = newTitle, content = newContent, syncStatus = "pending_update"))
        }
        autosaveHandler.postDelayed(autosaveTask!!, 800)
    }

    internal fun flushAutosave() {
        autosaveTask?.let {
            autosaveHandler.removeCallbacks(it)
            it.run()
        }
    }

    internal fun addNotebookDialog() {
        val input = EditText(this).apply { hint = "Notebook name" }
        MaterialAlertDialogBuilder(this)
            .setTitle("New notebook")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val notebook = db.addNotebook(input.text.toString())
                selectedNotebookId = notebook.id
                showHome()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    internal fun moveNotebookDialog(noteId: String) {
        val notebooks = db.listNotebooks()
        MaterialAlertDialogBuilder(this)
            .setTitle("Move to notebook")
            .setItems(notebooks.map { it.name }.toTypedArray()) { _, which ->
                val note = db.getNote(noteId) ?: return@setItems
                db.saveNote(note.copy(notebookId = notebooks[which].id, syncStatus = "pending_update"))
                openEditor(noteId)
            }
            .show()
    }

    internal fun historyDialog(noteId: String) {
        flushAutosave()
        val history = db.listHistory(noteId)
        if (history.isEmpty()) {
            Toast.makeText(this, "No history yet", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = history.map {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(it.createdAt)
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Restore history")
            .setItems(labels) { _, which ->
                val current = db.getNote(noteId) ?: return@setItems
                db.createHistory(current)
                db.saveNote(current.copy(title = history[which].title, content = history[which].content, syncStatus = "pending_update"))
                openEditor(noteId)
            }
            .show()
    }

    internal fun openShortcut(shortcut: ShortcutItem) {
        when (shortcut.targetType) {
            "note" -> openEditor(shortcut.targetId)
            "notebook" -> {
                selectedNotebookId = shortcut.targetId
                showHome()
            }
            "tag" -> {
                selectedTagId = shortcut.targetId
                showHome()
            }
        }
    }

    internal fun templatePickerDialog() {
        val templates = db.listTemplates()
        val labels = arrayOf("Blank note") + templates.map { it.name }
        MaterialAlertDialogBuilder(this)
            .setTitle("New note")
            .setItems(labels) { _, which ->
                val note = if (which == 0) {
                    db.createNote("", "", notebookId = selectedNotebookId ?: JotterDb.DEFAULT_NOTEBOOK_ID)
                } else {
                    val template = templates[which - 1]
                    db.createNote(template.title, template.content, "template", notebookId = selectedNotebookId ?: JotterDb.DEFAULT_NOTEBOOK_ID)
                }
                openEditor(note.id)
            }
            .show()
    }

    private fun createTemplateFromNote(noteId: String) {
        val note = db.getNote(noteId) ?: return
        val input = EditText(this).apply {
            hint = "Template name"
            setText(note.title)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Create template")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                db.addTemplate(input.text.toString(), note.title, note.content)
                Toast.makeText(this, "Template created", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    internal fun collaborationDialog(noteId: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Team")
            .setItems(arrayOf("Share permission", "Add comment", "Activity", "Add shortcut", "Create template")) { _, which ->
                when (which) {
                    0 -> addShareDialog(noteId)
                    1 -> addCommentDialog(noteId)
                    2 -> activityDialog(noteId)
                    3 -> addShortcutDialog(noteId)
                    4 -> createTemplateFromNote(noteId)
                }
            }
            .show()
    }

    private fun addShareDialog(noteId: String) {
        val root = vertical().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val recipient = EditText(this).apply { hint = "Email or name" }
        val permission = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("view", "edit"))
        }
        root.addView(recipient)
        root.addView(permission)
        MaterialAlertDialogBuilder(this)
            .setTitle("Share note")
            .setView(root)
            .setPositiveButton("Share") { _, _ ->
                db.addShare(noteId, recipient.text.toString(), permission.selectedItem.toString())
                openEditor(noteId)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addCommentDialog(noteId: String) {
        val input = EditText(this).apply { hint = "Comment" }
        MaterialAlertDialogBuilder(this)
            .setTitle("Add comment")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                db.addComment(noteId, "Me", input.text.toString())
                openEditor(noteId)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addShortcutDialog(noteId: String) {
        val note = db.getNote(noteId) ?: return
        db.addShortcut(note.title, "note", note.id)
        Toast.makeText(this, "Shortcut added", Toast.LENGTH_SHORT).show()
    }

    internal fun activityDialog(noteId: String? = null) {
        val items = db.listActivity(noteId)
        val labels = items.map { "${formatDateTime(it.createdAt)} ${it.action}\n${it.detail}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Activity")
            .setItems(if (labels.isEmpty()) arrayOf("No activity") else labels, null)
            .show()
    }

    internal fun aiDialog(noteId: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle("AI assistant")
            .setItems(arrayOf("Summarize", "Extract action items", "Rewrite clearly", "Auto-tag", "Ask current note", "AI history")) { _, which ->
                when (which) {
                    0 -> showAiResult(noteId, "summary", summarizeNote(noteId), applyToNote = false)
                    1 -> showAiResult(noteId, "action_items", extractActionItems(noteId), applyToNote = true)
                    2 -> showAiResult(noteId, "rewrite", rewriteNote(noteId), applyToNote = true)
                    3 -> showAiResult(noteId, "auto_tag", autoTagNote(noteId), applyToNote = true)
                    4 -> askNoteDialog(noteId)
                    5 -> aiHistoryDialog(noteId)
                }
            }
            .show()
    }

    private fun showAiResult(noteId: String, action: String, result: String, applyToNote: Boolean) {
        db.addAiAction(noteId, action, result)
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(action.replace('_', ' '))
            .setMessage(result)
            .setNegativeButton("Close", null)
        if (applyToNote) {
            builder.setPositiveButton("Append") { _, _ ->
                val note = db.getNote(noteId) ?: return@setPositiveButton
                db.saveNote(note.copy(content = note.content.trimEnd() + "\n\n" + result, syncStatus = "pending_update"))
                openEditor(noteId)
            }
        }
        builder.show()
    }

    private fun summarizeNote(noteId: String): String {
        val note = db.getNote(noteId) ?: return "No note found."
        val sentences = note.content.split(Regex("""(?<=[.!?])\s+|\n+""")).map { it.trim() }.filter { it.isNotBlank() }
        return if (sentences.isEmpty()) "This note is empty." else sentences.take(3).joinToString("\n- ", prefix = "- ")
    }

    private fun extractActionItems(noteId: String): String {
        val note = db.getNote(noteId) ?: return "No note found."
        val lines = note.content.lines().map { it.trim() }.filter { it.isNotBlank() }
        val candidates = lines.filter {
            it.contains("todo", true) || it.contains("follow", true) || it.contains("call", true) || it.contains("send", true) || it.startsWith("- [ ]")
        }.ifEmpty { lines.take(3) }
        return candidates.joinToString("\n") { "- [ ] ${it.removePrefix("- [ ]").trim()}" }
    }

    private fun rewriteNote(noteId: String): String {
        val note = db.getNote(noteId) ?: return "No note found."
        return note.content.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n") { line -> line.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() } }
    }

    private fun autoTagNote(noteId: String): String {
        val note = db.getNote(noteId) ?: return ""
        val text = "${note.title} ${note.content}".lowercase()
        val tags = buildList {
            if ("meeting" in text || "agenda" in text) add("#meeting")
            if ("receipt" in text || "invoice" in text || "amount" in text) add("#finance")
            if ("todo" in text || "task" in text || "- [ ]" in text) add("#tasks")
            if ("project" in text || "milestone" in text) add("#project")
        }.ifEmpty { listOf("#note") }
        return tags.joinToString(" ")
    }

    private fun askNoteDialog(noteId: String) {
        val input = EditText(this).apply { hint = "Question" }
        MaterialAlertDialogBuilder(this)
            .setTitle("Ask current note")
            .setView(input)
            .setPositiveButton("Ask") { _, _ ->
                val note = db.getNote(noteId) ?: return@setPositiveButton
                val terms = input.text.toString().lowercase().split(Regex("""\s+""")).filter { it.length > 2 }
                val answer = note.content.lines().filter { line -> terms.any { line.contains(it, true) } }.take(6).joinToString("\n").ifBlank { "No direct match found in this note." }
                showAiResult(noteId, "ask", answer, applyToNote = false)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun aiHistoryDialog(noteId: String) {
        val items = db.listAiActions(noteId)
        val labels = items.map { "${formatDateTime(it.createdAt)} ${it.action}\n${it.result.take(160)}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("AI history")
            .setItems(if (labels.isEmpty()) arrayOf("No AI actions") else labels, null)
            .show()
    }

    internal fun addTaskDialog(noteId: String) {
        val input = EditText(this).apply { hint = "Task title" }
        MaterialAlertDialogBuilder(this)
            .setTitle("Add task")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val task = db.addTask(noteId, input.text.toString())
                editTaskDialog(task)
                openEditor(noteId)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    internal fun editTaskDialog(task: TaskItem) {
        val root = vertical().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val due = EditText(this).apply {
            hint = "Due: yyyy-MM-dd HH:mm"
            setText(task.dueAt?.let { formatInputDateTime(it) } ?: "")
        }
        val reminder = EditText(this).apply {
            hint = "Reminder: yyyy-MM-dd HH:mm"
            setText(task.reminderAt?.let { formatInputDateTime(it) } ?: "")
        }
        val priority = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Normal", "Medium", "High"))
            setSelection(task.priority.coerceIn(0, 2))
        }
        root.addView(due)
        root.addView(reminder)
        root.addView(priority)
        MaterialAlertDialogBuilder(this)
            .setTitle("Task schedule")
            .setView(root)
            .setPositiveButton("Save") { _, _ ->
                val dueAt = parseInputDateTime(due.text.toString())
                val reminderAt = parseInputDateTime(reminder.text.toString())
                db.updateTaskSchedule(task.id, dueAt, reminderAt, priority.selectedItemPosition)
                if (reminderAt != null) scheduleTaskReminder(task, reminderAt)
                task.noteId?.takeIf { screen != Screen.TASKS }?.let { openEditor(it) } ?: showTasks()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    internal fun addCalendarDialog(noteId: String) {
        val root = vertical().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val title = EditText(this).apply { hint = "Event title" }
        val startsAt = EditText(this).apply { hint = "Starts: yyyy-MM-dd HH:mm" }
        root.addView(title)
        root.addView(startsAt)
        MaterialAlertDialogBuilder(this)
            .setTitle("Link calendar event")
            .setView(root)
            .setPositiveButton("Add") { _, _ ->
                val start = parseInputDateTime(startsAt.text.toString()) ?: System.currentTimeMillis()
                db.addCalendarLink(noteId, title.text.toString().ifBlank { "Meeting note" }, start)
                val note = db.getNote(noteId)
                val calendarIntent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, title.text.toString().ifBlank { note?.title ?: "Jotter event" })
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                startActivity(calendarIntent)
                openEditor(noteId)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    internal fun savedSearchesDialog() {
        val searches = db.listSavedSearches()
        if (searches.isEmpty()) {
            Toast.makeText(this, "No saved searches", Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Saved searches")
            .setItems(searches.map { it.name }.toTypedArray()) { _, which ->
                searchQuery = searches[which].query
                searchOpen = true
                showHome()
            }
            .show()
    }

    internal fun saveCurrentSearchDialog() {
        val query = searchQuery
        if (query.isBlank()) {
            Toast.makeText(this, "Search text is empty", Toast.LENGTH_SHORT).show()
            return
        }
        val input = EditText(this).apply {
            hint = "Saved search name"
            setText(query)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Save search")
            .setView(input)
            .setPositiveButton("Save") { _, _ -> db.addSavedSearch(input.text.toString(), query) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    internal fun templatesDialog() {
        val templates = db.listTemplates()
        val labels = templates.map { "${it.name}\n${it.title}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Templates")
            .setItems(if (labels.isEmpty()) arrayOf("No templates") else labels) { _, which ->
                if (templates.isNotEmpty()) {
                    val template = templates[which]
                    openEditor(db.createNote(template.title, template.content, "template", notebookId = selectedNotebookId ?: JotterDb.DEFAULT_NOTEBOOK_ID).id)
                }
            }
            .setPositiveButton("New") { _, _ -> createBlankTemplateDialog() }
            .show()
    }

    private fun createBlankTemplateDialog() {
        val root = vertical().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val name = EditText(this).apply { hint = "Template name" }
        val title = EditText(this).apply { hint = "Default title" }
        val content = EditText(this).apply {
            hint = "Template content"
            minLines = 6
            gravity = android.view.Gravity.TOP
        }
        root.addView(name)
        root.addView(title)
        root.addView(content)
        MaterialAlertDialogBuilder(this)
            .setTitle("New template")
            .setView(root)
            .setPositiveButton("Create") { _, _ -> db.addTemplate(name.text.toString(), title.text.toString(), content.text.toString()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    internal fun settingsDialog() {
        val root = vertical().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val ai = CheckBox(this).apply {
            text = "Allow local AI helpers"
            isChecked = db.getPreference("local_ai", "true") == "true"
        }
        root.addView(ai)
        lateinit var dialog: AlertDialog
        val email = syncClient.signedInEmail
        root.addView(TextView(this).apply {
            text = if (email != null) "Sync account: $email" else "Sync account: not signed in"
            setPadding(0, dp(12), 0, 0)
        })
        root.addView(Button(this).apply {
            text = if (email != null) "Sign out of sync" else "Sign in to sync"
            setOnClickListener {
                dialog.dismiss()
                if (email != null) {
                    syncClient.signOut()
                    Toast.makeText(this@MainActivity, "Signed out of sync", Toast.LENGTH_SHORT).show()
                    showHome()
                } else {
                    syncSignInDialog()
                }
            }
        })
        dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Settings")
            .setView(root)
            .setPositiveButton("Save") { _, _ ->
                db.setPreference("local_ai", ai.isChecked.toString())
                db.addActivity(null, "settings_updated", "local_ai=${ai.isChecked}")
                showHome()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    internal fun syncSignInDialog() {
        val root = vertical().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val email = EditText(this).apply {
            hint = "Email"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val password = EditText(this).apply {
            hint = "Account password"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        root.addView(TextView(this).apply {
            text = "Use your Jotter web account. Your password unlocks your encryption key on this device; notes are encrypted before they are synced."
        })
        root.addView(email)
        root.addView(password)
        MaterialAlertDialogBuilder(this)
            .setTitle("Sign in to sync")
            .setView(root)
            .setPositiveButton("Sign in") { _, _ ->
                val e = email.text.toString().trim()
                val p = password.text.toString()
                Thread {
                    val result = syncClient.signIn(e, p)
                    runOnUiThread {
                        val msg = when (result) {
                            is SyncClient.SignInResult.Success -> "Signed in as $e"
                            is SyncClient.SignInResult.Failure -> result.message
                        }
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        if (screen == Screen.HOME) showHome()
                    }
                }.start()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    internal fun attachmentQueueDialog() {
        val items = db.listAllAttachments()
        val labels = items.map {
            "${it.fileName}\n${it.mimeType}, ${it.fileSize} bytes\n${it.extractedText.ifBlank { "Queued for future OCR/PDF extraction" }}"
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Attachment text queue")
            .setItems(if (labels.isEmpty()) arrayOf("No attachments") else labels, null)
            .show()
    }

    internal fun calendarAgendaDialog() {
        val links = db.listCalendarLinks()
        val labels = links.map { "${formatDateTime(it.startsAt)} - ${it.title}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Calendar agenda")
            .setItems(if (labels.isEmpty()) arrayOf("No linked events") else labels) { _, which ->
                if (links.isNotEmpty()) openEditor(links[which].noteId)
            }
            .show()
    }

    internal fun syncQueueDialog() {
        val ops = db.listSyncOperations()
        val labels = ops.map { "${it.status}: ${it.entityType}/${it.operation} ${formatDateTime(it.createdAt)}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Sync queue")
            .setItems(if (labels.isEmpty()) arrayOf("No sync operations") else labels, null)
            .show()
    }

    internal fun exportBackup() {
        val notes = db.listNotes(includeArchived = true)
        val json = JSONObject()
            .put("exported_at", System.currentTimeMillis())
            .put("templates", JSONArray(db.listTemplates().map {
                JSONObject().put("name", it.name).put("title", it.title).put("content", it.content)
            }))
            .put("activity", JSONArray(db.listActivity().map {
                JSONObject().put("note_id", it.noteId).put("action", it.action).put("detail", it.detail).put("created_at", it.createdAt)
            }))
            .put("notes", JSONArray(notes.map { note ->
                JSONObject()
                    .put("id", note.id)
                    .put("title", note.title)
                    .put("content", note.content)
                    .put("type", note.type)
                    .put("source_url", note.sourceUrl)
                    .put("notebook_id", note.notebookId)
                    .put("created_at", note.createdAt)
                    .put("updated_at", note.updatedAt)
                    .put("tags", JSONArray(db.noteTags(note.id).map { it.name }))
                    .put("tasks", JSONArray(db.listTasks(note.id).map { task ->
                        JSONObject()
                            .put("title", task.title)
                            .put("done", task.done)
                            .put("due_at", task.dueAt)
                            .put("reminder_at", task.reminderAt)
                            .put("priority", task.priority)
                    }))
                    .put("attachments", JSONArray(db.listAttachments(note.id).map { attachment ->
                        JSONObject()
                            .put("file_name", attachment.fileName)
                            .put("mime_type", attachment.mimeType)
                            .put("local_path", attachment.localPath)
                            .put("extracted_text", attachment.extractedText)
                    }))
                    .put("comments", JSONArray(db.listComments(note.id).map { comment ->
                        JSONObject()
                            .put("author", comment.author)
                            .put("body", comment.body)
                            .put("created_at", comment.createdAt)
                    }))
                    .put("shares", JSONArray(db.listShares(note.id).map { share ->
                        JSONObject()
                            .put("recipient", share.recipient)
                            .put("permission", share.permission)
                            .put("created_at", share.createdAt)
                    }))
                    .put("ai_actions", JSONArray(db.listAiActions(note.id).map { action ->
                        JSONObject()
                            .put("action", action.action)
                            .put("result", action.result)
                            .put("created_at", action.createdAt)
                    }))
            }))
        val file = File(filesDir, "jotter-backup-${System.currentTimeMillis()}.json")
        file.writeText(json.toString(2))
        Toast.makeText(this, "Backup exported: ${file.name}", Toast.LENGTH_LONG).show()
    }

    private fun scheduleTaskReminder(task: TaskItem, reminderAt: Long) {
        val noteTitle = task.noteId?.let { db.getNote(it)?.title } ?: "Jotter"
        val intent = Intent(this, ReminderReceiver::class.java)
            .putExtra("title", task.title)
            .putExtra("note_title", noteTitle)
        val pending = PendingIntent.getBroadcast(this, task.id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        (getSystemService(Context.ALARM_SERVICE) as AlarmManager).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminderAt, pending)
    }

    private fun parseInputDateTime(value: String): Long? {
        if (value.isBlank()) return null
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(value)?.time
        }.getOrNull()
    }

    private fun formatInputDateTime(value: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(value)

    internal fun formatDateTime(value: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(value)

    internal fun shareDialog(note: Note) {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, note.title)
            putExtra(Intent.EXTRA_TEXT, "${note.title}\n\n${note.content}")
        }
        startActivity(Intent.createChooser(share, "Share note"))
    }

    internal fun syncAll() {
        if (!syncClient.isSignedIn) {
            // Notes are only pushed encrypted with the account key; without it, send nothing.
            syncSignInDialog()
            return
        }
        if (syncRunning) return
        syncRunning = true
        if (screen == Screen.HOME) showHome()
        Thread {
            val startedAt = System.currentTimeMillis()
            // Failed notes are retried too.
            val ids = (db.queuedNoteIds("failed") + db.queuedNoteIds("pending")).distinct()
            var failures = 0
            ids.forEach { id ->
                val pushed = db.getNote(id)?.let { syncClient.pushNote(it) } ?: true
                if (!pushed) failures++
                db.markNoteOps(id, if (pushed) "synced" else "failed", if (pushed) null else "Push failed", startedAt)
            }
            runOnUiThread {
                syncRunning = false
                val message = if (failures == 0) "Synced" else "$failures didn’t sync"
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                if (screen == Screen.HOME) showHome()
            }
        }.start()
    }

    internal fun shortcutsDialog() {
        val shortcuts = db.listShortcuts()
        val labels = shortcuts.map { "${it.label} (${it.targetType})" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Shortcuts")
            .setItems(if (labels.isEmpty()) arrayOf("No shortcuts") else labels) { _, which ->
                shortcuts.getOrNull(which)?.let { openShortcut(it) }
            }
            .show()
    }

    private companion object {
        const val OPEN_NOTE = "open_note"
    }
}
