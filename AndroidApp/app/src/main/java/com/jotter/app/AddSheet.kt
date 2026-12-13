package com.jotter.app

import android.view.Gravity
import android.widget.LinearLayout
import com.google.android.material.bottomsheet.BottomSheetDialog

/** "Add to this note" (frame B2). */
internal fun MainActivity.addSheet(noteId: String) {
    flushAutosave()
    val sheet = BottomSheetDialog(this)
    val body = vertical()
    body.setPadding(dp(16), dp(20), dp(16), dp(24))
    val heading = text("Add to this note", 18f, bold = true)
    heading.setPadding(0, 0, 0, dp(12))
    body.addView(heading)

    val tiles = listOf<Triple<String, Int, () -> Unit>>(
        Triple("Photo", R.drawable.ic_camera) { capturePhoto.launch(null) },
        Triple("File", R.drawable.ic_file) { pickAttachment.launch("*/*") },
        Triple("Audio", R.drawable.ic_mic) { pickAttachment.launch("audio/*") },
        Triple("Task", R.drawable.ic_task) { addTaskDialog(noteId) },
        Triple("Event", R.drawable.ic_calendar) { addCalendarDialog(noteId) },
        Triple("Share", R.drawable.ic_share) { db.getNote(noteId)?.let { shareDialog(it) } },
    )
    tiles.chunked(3).forEach { group ->
        val row = horizontal()
        group.forEach { (label, iconRes, action) ->
            val tile = vertical()
            tile.background = pressable(R.color.raised, 10)
            tile.gravity = Gravity.CENTER
            tile.setPadding(0, dp(14), 0, dp(14))
            tile.addView(icon(iconRes, R.color.accent), LinearLayout.LayoutParams(dp(24), dp(24)))
            val name = text(label, 14f, bold = true)
            name.gravity = Gravity.CENTER
            name.setPadding(0, dp(8), 0, 0)
            tile.addView(name)
            tile.isFocusable = true
            tile.setOnClickListener { sheet.dismiss(); action() }
            row.addView(tile, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
        }
        body.addView(row)
    }
    body.addView(rowButton(R.drawable.ic_history, "Version history") { sheet.dismiss(); historyDialog(noteId) })
    sheet.setContentView(body)
    sheet.show()
}
