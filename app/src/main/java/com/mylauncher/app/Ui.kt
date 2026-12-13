package com.mylauncher.app

import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The visual system for the whole launcher: one spacing grid, one color
 * family, rounded corners, soft shadows and beautiful bottom sheets.
 * Home, drawer, panels, menus and settings all draw from here so every
 * screen matches, from a tiny Qin to a large touch phone.
 */
object Ui {
    fun dp(c: Context, v: Int): Int =
        (v * c.resources.displayMetrics.density).toInt()
    fun dpF(c: Context, v: Float): Float = v * c.resources.displayMetrics.density

    fun textScale(c: Context): Float = if (P.b(c, "xlText")) 1.35f else 1f

    /** Deep navy family used across the Qin look and dark panels. */
    val NAVY_DEEP: Int = Color.rgb(3, 24, 64)
    val NAVY: Int = Color.rgb(6, 48, 110)
    val NAVY_GLOW: Int = Color.rgb(24, 104, 178)
    val NAVY_CARD: Int = Color.rgb(13, 42, 88)

    fun isNavyLook(c: Context): Boolean =
        P.s(c, "bgStyle") != "color_white"

    fun surface(c: Context): Int = when {
        P.b(c, "highContrast") -> if (P.isDark(c)) Color.BLACK else Color.WHITE
        isNavyLook(c) -> NAVY_DEEP
        P.isDark(c) -> Color.rgb(13, 18, 28)
        else -> Color.rgb(244, 247, 251)
    }
    fun card(c: Context): Int = when {
        P.b(c, "highContrast") -> if (P.isDark(c)) Color.rgb(28, 28, 28) else Color.rgb(232, 232, 232)
        isNavyLook(c) -> NAVY_CARD
        P.isDark(c) -> Color.rgb(27, 35, 50)
        else -> Color.WHITE
    }
    fun sheetColor(c: Context): Int = when {
        isNavyLook(c) -> Color.rgb(9, 34, 78)
        P.isDark(c) -> Color.rgb(18, 24, 38)
        else -> Color.WHITE
    }
    fun text(c: Context): Int =
        if (P.isDark(c) || isNavyLook(c)) Color.WHITE else Color.rgb(16, 22, 34)
    fun subText(c: Context): Int =
        if (P.isDark(c) || isNavyLook(c)) Color.rgb(178, 198, 226)
        else Color.rgb(92, 106, 124)
    fun accent(c: Context): Int = P.i(c, "accent")

    /**
     * The matching background for home, drawer and panels. The Qin look is
     * a dark navy gradient with a soft lighter-blue glow toward the
     * center-right, exactly like the owner's Qin. Over a system wallpaper
     * panels use a translucent navy wash so the wallpaper still shows.
     */
    fun panelBackground(c: Context): Drawable {
        fun linear(vararg colors: Int): GradientDrawable {
            val d = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors)
            d.shape = GradientDrawable.RECTANGLE
            return d
        }
        return when (P.s(c, "bgStyle")) {
            "gradient_blue" -> {
                val d = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(NAVY_GLOW, NAVY, NAVY_DEEP))
                d.shape = GradientDrawable.RECTANGLE
                d.gradientType = GradientDrawable.RADIAL_GRADIENT
                d.setGradientCenter(0.68f, 0.42f)
                val width = c.resources.displayMetrics.widthPixels.toFloat()
                val height = c.resources.displayMetrics.heightPixels.toFloat()
                d.gradientRadius = maxOf(width, height) * 0.95f
                d
            }
            "gradient_dark" -> linear(Color.rgb(18, 24, 38), Color.rgb(5, 8, 14))
            "gradient_purple" -> linear(Color.rgb(52, 24, 96),
                Color.rgb(110, 52, 150), Color.rgb(30, 14, 62))
            "gradient_sunset" -> linear(Color.rgb(84, 38, 120),
                Color.rgb(216, 98, 86), Color.rgb(250, 184, 84))
            "color_black" -> linear(Color.BLACK, Color.BLACK)
            "color_white" -> linear(Color.WHITE, Color.rgb(240, 244, 250))
            "color_blue" -> linear(NAVY, NAVY_DEEP)
            else -> linear(Color.argb(238, 12, 16, 24), Color.argb(238, 8, 10, 16))
        }
    }

    fun rounded(color: Int, radiusDp: Float, c: Context,
                strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.setColor(color)
        d.cornerRadius = dpF(c, radiusDp)
        if (strokeDp > 0) d.setStroke(dp(c, strokeDp), strokeColor)
        return d
    }

    fun roundedTop(color: Int, radiusDp: Float, c: Context): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.setColor(color)
        val r = dpF(c, radiusDp)
        d.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        return d
    }

    /** Background with a big visible D-pad focus highlight. */
    fun focusableBg(c: Context, baseColor: Int = Color.TRANSPARENT,
                    radiusDp: Float = 18f): StateListDrawable {
        val a = accent(c)
        val focused = rounded(
            Color.argb(84, Color.red(a), Color.green(a), Color.blue(a)),
            radiusDp, c, a, 3)
        val pressed = rounded(Color.argb(70, 255, 255, 255), radiusDp, c)
        val normal = rounded(baseColor, radiusDp, c)
        val states = StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_focused), focused)
        states.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        states.addState(intArrayOf(), normal)
        return states
    }

    /** Soft elevation shadow for cards and sheets. */
    fun elevate(view: View, c: Context, dpValue: Float = 6f) {
        view.elevation = dpF(c, dpValue)
        view.translationZ = dpF(c, dpValue / 2f)
    }

    /** Icon press feedback: gentle shrink while touched, spring back. */
    fun pressFeedback(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.90f).scaleY(0.90f)
                    .setDuration(90).setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180)
                        .setInterpolator(DecelerateInterpolator()).start()
            }
            false
        }
    }

    fun label(c: Context, text: String, sizeSp: Float, color: Int,
              bold: Boolean = false): TextView {
        val tv = TextView(c)
        tv.text = text
        tv.textSize = sizeSp * textScale(c)
        tv.setTextColor(color)
        tv.includeFontPadding = false
        if (bold) tv.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        return tv
    }

    fun toast(c: Context, msg: String) =
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show()

    // ----- beautiful bottom sheets (no plain gray dialogs anywhere) -----
    private fun sheetContainer(c: Context, title: String): LinearLayout {
        val holder = LinearLayout(c)
        holder.orientation = LinearLayout.VERTICAL
        holder.background = roundedTop(sheetColor(c), 28f, c)
        holder.setPadding(dp(c, 20), dp(c, 10), dp(c, 20), dp(c, 18))
        val handle = View(c)
        handle.background = rounded(Color.argb(110, 170, 190, 220), 3f, c)
        val handleParams = LinearLayout.LayoutParams(dp(c, 44), dp(c, 5))
        handleParams.gravity = Gravity.CENTER_HORIZONTAL
        handleParams.setMargins(0, 0, 0, dp(c, 14))
        holder.addView(handle, handleParams)
        if (title.isNotEmpty()) {
            val titleView = label(c, title, 20f, text(c), bold = true)
            titleView.setPadding(dp(c, 2), 0, dp(c, 2), dp(c, 12))
            holder.addView(titleView)
        }
        return holder
    }

    private fun showSheet(c: Context, content: View): AlertDialog {
        val dialog = AlertDialog.Builder(c).setView(content).create()
        dialog.show()
        dialog.window?.let { window ->
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.setGravity(Gravity.BOTTOM)
            val params = window.attributes
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            window.attributes = params
            window.setWindowAnimations(R.style.SheetAnimation)
        }
        return dialog
    }

    private fun sheetButton(c: Context, text: String, primary: Boolean,
                            onClick: () -> Unit): TextView {
        val button = label(c, text, 16f,
            if (primary) Color.WHITE else text(c), bold = true)
        button.gravity = Gravity.CENTER
        button.isFocusable = true
        button.isClickable = true
        button.background = focusableBg(c,
            if (primary) accent(c) else card(c), 24f)
        button.setPadding(dp(c, 18), dp(c, 13), dp(c, 18), dp(c, 13))
        button.setOnClickListener { onClick() }
        pressFeedback(button)
        return button
    }

    fun choose(c: Context, title: String, options: List<String>,
               selectedIndex: Int = -1, onPick: (Int) -> Unit) {
        val holder = sheetContainer(c, title)
        val scroll = ScrollView(c)
        val list = LinearLayout(c)
        list.orientation = LinearLayout.VERTICAL
        lateinit var dialog: AlertDialog
        options.forEachIndexed { index, option ->
            val row = LinearLayout(c)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.isFocusable = true
            row.isClickable = true
            val selected = index == selectedIndex
            row.background = focusableBg(c,
                if (selected) Color.argb(52, Color.red(accent(c)),
                    Color.green(accent(c)), Color.blue(accent(c)))
                else Color.TRANSPARENT, 16f)
            row.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14))
            val textView = label(c, option, 16f, text(c), bold = selected)
            row.addView(textView, LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (selected) {
                row.addView(label(c, "\u2713", 18f, accent(c), bold = true))
            }
            row.setOnClickListener {
                dialog.dismiss()
                onPick(index)
            }
            pressFeedback(row)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            params.setMargins(0, dp(c, 2), 0, dp(c, 2))
            list.addView(row, params)
        }
        scroll.addView(list)
        val maxHeight = (c.resources.displayMetrics.heightPixels * 0.62f).toInt()
        holder.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            if (options.size > 7) maxHeight
            else LinearLayout.LayoutParams.WRAP_CONTENT))
        val cancel = sheetButton(c, "Cancel", primary = false) { dialog.dismiss() }
        val cancelParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        cancelParams.setMargins(0, dp(c, 12), 0, 0)
        holder.addView(cancel, cancelParams)
        dialog = showSheet(c, holder)
    }

    fun input(c: Context, title: String, hint: String, initial: String,
              numeric: Boolean = false, onOk: (String) -> Unit) {
        val holder = sheetContainer(c, title)
        val edit = EditText(c)
        edit.hint = hint
        edit.setText(initial)
        edit.setSelection(edit.text.length)
        edit.textSize = 17f * textScale(c)
        edit.setTextColor(text(c))
        edit.setHintTextColor(subText(c))
        edit.background = rounded(card(c), 18f, c, accent(c), 1)
        edit.setPadding(dp(c, 16), dp(c, 13), dp(c, 16), dp(c, 13))
        if (numeric) edit.inputType =
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        holder.addView(edit)
        lateinit var dialog: AlertDialog
        val buttons = LinearLayout(c)
        buttons.orientation = LinearLayout.HORIZONTAL
        val cancel = sheetButton(c, "Cancel", primary = false) { dialog.dismiss() }
        val ok = sheetButton(c, "OK", primary = true) {
            dialog.dismiss()
            onOk(edit.text.toString().trim())
        }
        buttons.addView(cancel, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(0, dp(c, 14), dp(c, 6), 0) })
        buttons.addView(ok, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(dp(c, 6), dp(c, 14), 0, 0) })
        holder.addView(buttons)
        dialog = showSheet(c, holder)
        edit.requestFocus()
    }

    fun confirm(c: Context, title: String, message: String, okLabel: String,
                onOk: () -> Unit) {
        val holder = sheetContainer(c, title)
        val messageView = label(c, message, 16f, subText(c))
        messageView.setLineSpacing(dpF(c, 4f), 1f)
        holder.addView(messageView)
        lateinit var dialog: AlertDialog
        val buttons = LinearLayout(c)
        buttons.orientation = LinearLayout.HORIZONTAL
        val cancel = sheetButton(c, "Cancel", primary = false) { dialog.dismiss() }
        val ok = sheetButton(c, okLabel, primary = true) {
            dialog.dismiss()
            onOk()
        }
        buttons.addView(cancel, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(0, dp(c, 16), dp(c, 6), 0) })
        buttons.addView(ok, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(dp(c, 6), dp(c, 16), 0, 0) })
        holder.addView(buttons)
        dialog = showSheet(c, holder)
    }

    fun slider(c: Context, title: String, minV: Int, maxV: Int, value: Int,
               unit: String, onOk: (Int) -> Unit) {
        val holder = sheetContainer(c, title)
        val valueLabel = label(c, "$value $unit", 30f, text(c), bold = true)
        valueLabel.gravity = Gravity.CENTER
        valueLabel.setPadding(0, dp(c, 4), 0, dp(c, 10))
        val seek = SeekBar(c)
        seek.max = maxV - minV
        seek.progress = (value - minV).coerceIn(0, maxV - minV)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                valueLabel.text = "${minV + progress} $unit"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        holder.addView(valueLabel)
        holder.addView(seek)
        lateinit var dialog: AlertDialog
        val buttons = LinearLayout(c)
        buttons.orientation = LinearLayout.HORIZONTAL
        val cancel = sheetButton(c, "Cancel", primary = false) { dialog.dismiss() }
        val ok = sheetButton(c, "OK", primary = true) {
            dialog.dismiss()
            onOk(minV + seek.progress)
        }
        buttons.addView(cancel, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(0, dp(c, 16), dp(c, 6), 0) })
        buttons.addView(ok, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(dp(c, 6), dp(c, 16), 0, 0) })
        holder.addView(buttons)
        dialog = showSheet(c, holder)
    }

    val COLOR_CHOICES = listOf(
        "Blue" to Color.rgb(25, 167, 206),
        "Deep blue" to Color.rgb(11, 61, 145),
        "Teal" to Color.rgb(0, 150, 136),
        "Green" to Color.rgb(46, 160, 67),
        "Orange" to Color.rgb(240, 130, 30),
        "Red" to Color.rgb(220, 53, 69),
        "Pink" to Color.rgb(230, 80, 160),
        "Purple" to Color.rgb(130, 80, 220),
        "Gold" to Color.rgb(200, 160, 30),
        "Gray" to Color.rgb(120, 130, 140),
        "Black" to Color.BLACK,
        "White" to Color.WHITE
    )
}

/**
 * An app icon with the chosen shape, a soft shadow, an optional
 * notification badge, or a folder cover. Never a blank gray square:
 * missing icons get a colorful initial tile instead.
 */
class IconView(c: Context) : View(c) {
    private var bitmap: Bitmap? = null
    private var folderBitmaps: List<Bitmap> = emptyList()
    private var isFolder = false
    var shape: String = "squircle"
    var badgeCount: Int = 0
    var badgeStyle: String = "dot"
    var accentColor: Int = Color.rgb(25, 167, 206)
    var folderCover: String = "grid"
    var fallbackLabel: String = ""

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(70, 0, 10, 30)
    }

    fun setIcon(bmp: Bitmap?) {
        bitmap = bmp; isFolder = false; folderBitmaps = emptyList(); invalidate()
    }
    fun setFolder(bitmaps: List<Bitmap>) {
        folderBitmaps = bitmaps; isFolder = true; bitmap = null; invalidate()
    }

    private fun shapePath(rect: RectF): Path {
        val path = Path()
        val w = rect.width()
        when (shape) {
            "circle" -> path.addOval(rect, Path.Direction.CW)
            "qin" -> path.addRoundRect(rect, w * 0.09f, w * 0.09f, Path.Direction.CW)
            "square" -> path.addRoundRect(rect, w * 0.16f, w * 0.16f, Path.Direction.CW)
            "teardrop" -> {
                val r = w * 0.42f
                val radii = floatArrayOf(r, r, r, r, r, r, w * 0.06f, w * 0.06f)
                path.addRoundRect(rect, radii, Path.Direction.CW)
            }
            else -> path.addRoundRect(rect, w * 0.30f, w * 0.30f, Path.Direction.CW)
        }
        return path
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat() * 0.94f
        if (size <= 0) return
        val left = (width - size) / 2f
        val top = (height - size) / 2f
        val rect = RectF(left, top, left + size, top + size)
        // Soft shadow under the icon.
        val shadowRect = RectF(rect.left, rect.top + size * 0.045f,
            rect.right, rect.bottom + size * 0.045f)
        canvas.drawPath(shapePath(shadowRect), shadowPaint)
        if (isFolder) {
            drawFolder(canvas, rect, size)
        } else {
            val bmp = bitmap
            if (bmp != null) {
                canvas.save()
                canvas.clipPath(shapePath(rect))
                canvas.drawBitmap(bmp, null, rect, paint)
                canvas.restore()
            } else {
                // Colorful initial tile, never a blank gray square.
                val colors = intArrayOf(
                    Color.rgb(25, 167, 206), Color.rgb(46, 160, 67),
                    Color.rgb(240, 130, 30), Color.rgb(220, 53, 69),
                    Color.rgb(130, 80, 220), Color.rgb(0, 150, 136))
                val seed = fallbackLabel.hashCode()
                fillPaint.color = colors[((seed % colors.size) + colors.size) % colors.size]
                canvas.drawPath(shapePath(rect), fillPaint)
                val letter = fallbackLabel.firstOrNull()?.uppercase() ?: "?"
                textPaint.color = Color.WHITE
                textPaint.textSize = size * 0.46f
                textPaint.typeface = Typeface.DEFAULT_BOLD
                textPaint.textAlign = Paint.Align.CENTER
                val metrics = textPaint.fontMetrics
                canvas.drawText(letter, rect.centerX(),
                    rect.centerY() - (metrics.ascent + metrics.descent) / 2f, textPaint)
            }
        }
        drawBadge(canvas, rect, size)
    }

    private fun drawFolder(canvas: Canvas, rect: RectF, size: Float) {
        when (folderCover) {
            "first" -> {
                val bmp = folderBitmaps.firstOrNull()
                if (bmp != null) {
                    canvas.save()
                    canvas.clipPath(shapePath(rect))
                    canvas.drawBitmap(bmp, null, rect, paint)
                    canvas.restore()
                    return
                }
            }
            "folder" -> {
                fillPaint.color = accentColor
                val body = RectF(rect.left, rect.top + size * 0.18f, rect.right, rect.bottom)
                canvas.drawRoundRect(body, size * 0.14f, size * 0.14f, fillPaint)
                val tab = RectF(rect.left, rect.top + size * 0.08f,
                    rect.left + size * 0.48f, rect.top + size * 0.26f)
                canvas.drawRoundRect(tab, size * 0.08f, size * 0.08f, fillPaint)
                val bmp = folderBitmaps.firstOrNull()
                if (bmp != null) {
                    val inset = size * 0.26f
                    val inner = RectF(rect.left + inset, rect.top + inset,
                        rect.right - inset, rect.bottom - inset * 0.7f)
                    canvas.drawBitmap(bmp, null, inner, paint)
                }
                return
            }
        }
        fillPaint.color = Color.argb(120, 16, 44, 92)
        canvas.drawPath(shapePath(rect), fillPaint)
        val cell = size * 0.36f
        val gap = size * 0.08f
        val startX = rect.left + (size - cell * 2 - gap) / 2f
        val startY = rect.top + (size - cell * 2 - gap) / 2f
        for (index in 0 until min(4, folderBitmaps.size)) {
            val col = index % 2
            val row = index / 2
            val x = startX + col * (cell + gap)
            val y = startY + row * (cell + gap)
            canvas.drawBitmap(folderBitmaps[index], null,
                RectF(x, y, x + cell, y + cell), paint)
        }
    }

    private fun drawBadge(canvas: Canvas, rect: RectF, size: Float) {
        if (badgeCount <= 0 || badgeStyle == "none") return
        val cx = rect.right - size * 0.06f
        val cy = rect.top + size * 0.06f
        fillPaint.color = Color.rgb(230, 40, 60)
        if (badgeStyle == "count") {
            val text = if (badgeCount > 99) "99+" else badgeCount.toString()
            textPaint.color = Color.WHITE
            textPaint.textSize = size * 0.26f
            textPaint.typeface = Typeface.DEFAULT_BOLD
            textPaint.textAlign = Paint.Align.CENTER
            val tw = textPaint.measureText(text)
            val pill = RectF(cx - tw / 2f - size * 0.08f, cy - size * 0.17f,
                cx + tw / 2f + size * 0.08f, cy + size * 0.17f)
            canvas.drawRoundRect(pill, size * 0.17f, size * 0.17f, fillPaint)
            val metrics = textPaint.fontMetrics
            canvas.drawText(text, cx, cy - (metrics.ascent + metrics.descent) / 2f, textPaint)
        } else {
            canvas.drawCircle(cx, cy, size * 0.11f, fillPaint)
            canvas.drawCircle(cx, cy, size * 0.11f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = size * 0.03f
                    color = Color.WHITE
                })
        }
    }
}

/** A clean analog clock face for the clock header. */
class AnalogClockView(c: Context) : View(c) {
    var faceColor: Int = Color.WHITE
    var handColor: Int = Color.WHITE
    var accentColor: Int = Color.rgb(25, 167, 206)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postDelayed(tick, 1000)
    }
    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }
    private val tick = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 1000)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0) return
        val cx = width / 2f
        val cy = height / 2f
        val radius = size / 2f - 4f
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(46, 255, 255, 255)
        canvas.drawCircle(cx, cy, radius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.025f
        paint.color = faceColor
        canvas.drawCircle(cx, cy, radius, paint)
        paint.strokeWidth = size * 0.02f
        for (hour in 0 until 12) {
            val angle = Math.toRadians((hour * 30 - 90).toDouble())
            val inner = radius * 0.86f
            canvas.drawLine(
                cx + (inner * cos(angle)).toFloat(), cy + (inner * sin(angle)).toFloat(),
                cx + (radius * 0.96f * cos(angle)).toFloat(),
                cy + (radius * 0.96f * sin(angle)).toFloat(), paint)
        }
        val cal = Calendar.getInstance()
        val minute = cal.get(Calendar.MINUTE)
        val hour = cal.get(Calendar.HOUR) + minute / 60f
        drawHand(canvas, cx, cy, radius * 0.52f, hour * 30f, size * 0.05f, handColor)
        drawHand(canvas, cx, cy, radius * 0.78f, minute * 6f, size * 0.035f, handColor)
        paint.style = Paint.Style.FILL
        paint.color = accentColor
        canvas.drawCircle(cx, cy, size * 0.04f, paint)
    }

    private fun drawHand(canvas: Canvas, cx: Float, cy: Float, length: Float,
                         degrees: Float, widthPx: Float, color: Int) {
        val angle = Math.toRadians((degrees - 90).toDouble())
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = widthPx
        paint.color = color
        canvas.drawLine(cx, cy,
            cx + (length * cos(angle)).toFloat(),
            cy + (length * sin(angle)).toFloat(), paint)
    }
}
