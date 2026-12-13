package com.jotter.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Editable
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan

/*
 * Checklist lines are only drawn differently: the text keeps its "- [ ] "
 * prefix, so autosave, undo, history and sync see exactly what was typed.
 */

internal fun Context.checkboxWidth() = dp(32)

private class BoxSpan(private val context: Context, private val checked: Boolean) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        return context.checkboxWidth()
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val side = context.dp(18).toFloat()
        val middle = y + (paint.ascent() + paint.descent()) / 2
        val left = x + context.dp(1)
        val box = RectF(left, middle - side / 2, left + side, middle + side / 2)
        val radius = context.dp(4).toFloat()
        val pen = Paint(Paint.ANTI_ALIAS_FLAG)
        pen.strokeWidth = context.dp(2).toFloat()
        if (checked) {
            pen.color = context.color(R.color.accent)
            canvas.drawRoundRect(box, radius, radius, pen)
            pen.color = context.color(R.color.on_accent)
            pen.style = Paint.Style.STROKE
            val tick = Path()
            tick.moveTo(box.left + side * 0.22f, box.top + side * 0.52f)
            tick.lineTo(box.left + side * 0.42f, box.top + side * 0.72f)
            tick.lineTo(box.left + side * 0.78f, box.top + side * 0.30f)
            canvas.drawPath(tick, pen)
        } else {
            pen.color = context.color(R.color.outline)
            pen.style = Paint.Style.STROKE
            canvas.drawRoundRect(box, radius, radius, pen)
        }
    }
}

private class DoneText(color: Int) : ForegroundColorSpan(color)
private class DoneStrike : StrikethroughSpan()

internal fun Context.decorateChecklist(text: Editable) {
    listOf(BoxSpan::class.java, DoneText::class.java, DoneStrike::class.java).forEach { kind ->
        text.getSpans(0, text.length, kind).forEach { text.removeSpan(it) }
    }
    Checklist.lines(text.toString()).forEach { line ->
        text.setSpan(BoxSpan(this, line.checked), line.start, line.prefixEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (line.checked && line.end > line.prefixEnd) {
            text.setSpan(DoneText(color(R.color.muted)), line.prefixEnd, line.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(DoneStrike(), line.prefixEnd, line.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
