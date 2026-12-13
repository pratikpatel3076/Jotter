package com.jotter.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat

internal const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
internal const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

internal fun Context.color(res: Int): Int = ContextCompat.getColor(this, res)

internal fun Context.font(res: Int) = ResourcesCompat.getFont(this, res)

internal fun Context.vertical() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun Context.horizontal() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

internal fun Context.box(fill: Int, radius: Int, stroke: Int? = null): GradientDrawable {
    val shape = GradientDrawable()
    shape.setColor(color(fill))
    shape.cornerRadius = dp(radius).toFloat()
    if (stroke != null) shape.setStroke(dp(1), color(stroke))
    return shape
}

/** A background that also shows the press. */
internal fun Context.pressable(fill: Int, radius: Int, stroke: Int? = null) =
    RippleDrawable(ColorStateList.valueOf(color(R.color.divider)), box(fill, radius, stroke), box(R.color.ink, radius))

internal fun Context.text(value: CharSequence, sp: Float, colorRes: Int = R.color.ink, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = sp
        setTextColor(context.color(colorRes))
        if (bold) typeface = context.font(R.font.ibm_plex_sans_medium)
    }

internal fun Context.icon(res: Int, tint: Int = R.color.ink) = ImageView(this).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(context.color(tint))
}

/** 48dp icon-only button. */
internal fun Context.iconButton(res: Int, description: String, tint: Int = R.color.ink, onClick: (View) -> Unit) =
    ImageButton(this).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(context.color(tint))
        contentDescription = description
        tooltipText = description
        val ripple = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
        setBackgroundResource(ripple.resourceId)
        layoutParams = LinearLayout.LayoutParams(context.dp(48), context.dp(48))
        setOnClickListener(onClick)
    }

internal fun Context.dot(colorRes: Int) = View(this).apply {
    background = context.box(colorRes, 3)
    layoutParams = LinearLayout.LayoutParams(context.dp(10), context.dp(10)).apply { marginEnd = context.dp(8) }
}

/** Filter or notebook chip: 36dp tall to look at, 48dp to touch. */
internal fun Context.chip(label: String, selected: Boolean, dotColor: Int?, onClick: () -> Unit): LinearLayout {
    val chip = horizontal()
    val fill = if (selected) R.color.raised else R.color.page
    val edge = if (selected) R.color.accent else R.color.outline
    chip.background = InsetDrawable(pressable(fill, 8, edge), 0, dp(6), 0, dp(6))
    chip.minimumHeight = dp(48)
    chip.gravity = Gravity.CENTER
    chip.setPadding(dp(14), 0, dp(14), 0)
    if (dotColor != null) chip.addView(dot(dotColor))
    chip.addView(text(label, 14f, bold = true))
    chip.isSelected = selected
    chip.isFocusable = true
    chip.setOnClickListener { onClick() }
    chip.layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(8) }
    return chip
}

private val notebookColors = intArrayOf(
    R.color.notebook_amber, R.color.notebook_blue, R.color.notebook_teal, R.color.notebook_rose,
)

/** Android notebooks store no colour, so it follows the id. The name is always shown with it. */
internal fun notebookColor(id: String): Int = notebookColors[Math.floorMod(id.hashCode(), notebookColors.size)]
