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
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Shared drawing helpers, colors and dialogs. Everything is built in code
 *  so layouts adapt from a tiny Qin screen to a large touch phone. */
object Ui {
    fun dp(c: Context, v: Int): Int =
        (v * c.resources.displayMetrics.density).toInt()
    fun dpF(c: Context, v: Float): Float = v * c.resources.displayMetrics.density

    fun textScale(c: Context): Float = if (P.b(c, "xlText")) 1.35f else 1f

    fun surface(c: Context): Int = when {
        P.b(c, "highContrast") -> if (P.isDark(c)) Color.BLACK else Color.WHITE
        P.isDark(c) -> Color.rgb(16, 20, 24)
        else -> Color.rgb(246, 248, 250)
    }
    fun card(c: Context): Int = when {
        P.b(c, "highContrast") -> if (P.isDark(c)) Color.rgb(30, 30, 30) else Color.rgb(235, 235, 235)
        P.isDark(c) -> Color.rgb(28, 34, 42)
        else -> Color.WHITE
    }
    fun text(c: Context): Int =
        if (P.isDark(c) || P.b(c, "highContrast") && P.isDark(c)) Color.WHITE
        else Color.rgb(18, 22, 28)
    fun subText(c: Context): Int =
        if (P.isDark(c)) Color.rgb(176, 188, 200) else Color.rgb(92, 104, 116)
    fun accent(c: Context): Int = P.i(c, "accent")

    fun rounded(color: Int, radiusDp: Float, c: Context,
                strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.setColor(color)
        d.cornerRadius = dpF(c, radiusDp)
        if (strokeDp > 0) d.setStroke(dp(c, strokeDp), strokeColor)
        return d
    }

    /** Background with a big visible D-pad focus highlight. */
    fun focusableBg(c: Context, baseColor: Int = Color.TRANSPARENT,
                    radiusDp: Float = 16f): StateListDrawable {
        val focused = rounded(
            Color.argb(70, Color.red(accent(c)), Color.green(accent(c)), Color.blue(accent(c))),
            radiusDp, c, accent(c), 3)
        val pressed = rounded(Color.argb(60, 255, 255, 255), radiusDp, c)
        val normal = rounded(baseColor, radiusDp, c)
        val states = StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_focused), focused)
        states.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        states.addState(intArrayOf(), normal)
        return states
    }

    fun label(c: Context, text: String, sizeSp: Float, color: Int,
              bold: Boolean = false): TextView {
        val tv = TextView(c)
        tv.text = text
        tv.textSize = sizeSp * textScale(c)
        tv.setTextColor(color)
        if (bold) tv.typeface = Typeface.DEFAULT_BOLD
        return tv
    }

    fun toast(c: Context, msg: String) =
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show()

    private fun dialogTheme(c: Context): Int =
        if (P.isDark(c)) android.R.style.Theme_Material_Dialog_Alert
        else android.R.style.Theme_Material_Light_Dialog_Alert

    fun choose(c: Context, title: String, options: List<String>,
               selectedIndex: Int = -1, onPick: (Int) -> Unit) {
        val builder = AlertDialog.Builder(c, dialogTheme(c))
            .setTitle(title)
            .setNegativeButton("Cancel", null)
        if (selectedIndex >= 0) {
            builder.setSingleChoiceItems(options.toTypedArray(), selectedIndex) { dialog, which ->
                dialog.dismiss(); onPick(which)
            }
        } else {
            builder.setItems(options.toTypedArray()) { _, which -> onPick(which) }
        }
        builder.show()
    }

    fun input(c: Context, title: String, hint: String, initial: String,
              numeric: Boolean = false, onOk: (String) -> Unit) {
        val edit = EditText(c)
        edit.hint = hint
        edit.setText(initial)
        edit.setSelection(edit.text.length)
        if (numeric) edit.inputType =
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val pad = dp(c, 20)
        val holder = LinearLayout(c)
        holder.setPadding(pad, dp(c, 8), pad, 0)
        holder.addView(edit, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT))
        AlertDialog.Builder(c, dialogTheme(c))
            .setTitle(title)
            .setView(holder)
            .setPositiveButton("OK") { _, _ -> onOk(edit.text.toString().trim()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun confirm(c: Context, title: String, message: String, okLabel: String,
                onOk: () -> Unit) {
        AlertDialog.Builder(c, dialogTheme(c))
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(okLabel) { _, _ -> onOk() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun slider(c: Context, title: String, minV: Int, maxV: Int, value: Int,
               unit: String, onOk: (Int) -> Unit) {
        val holder = LinearLayout(c)
        holder.orientation = LinearLayout.VERTICAL
        val pad = dp(c, 20)
        holder.setPadding(pad, dp(c, 12), pad, 0)
        val valueLabel = label(c, "$value $unit", 18f, text(c), bold = true)
        valueLabel.gravity = Gravity.CENTER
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
        AlertDialog.Builder(c, dialogTheme(c))
            .setTitle(title)
            .setView(holder)
            .setPositiveButton("OK") { _, _ -> onOk(minV + seek.progress) }
            .setNegativeButton("Cancel", null)
            .show()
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
 * An app icon drawn with the chosen shape (circle / squircle / square /
 * teardrop / system), an optional notification badge, or a folder cover.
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

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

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
            "square" -> path.addRoundRect(rect, w * 0.10f, w * 0.10f, Path.Direction.CW)
            "teardrop" -> {
                val r = w * 0.42f
                val radii = floatArrayOf(r, r, r, r, r, r, w * 0.06f, w * 0.06f)
                path.addRoundRect(rect, radii, Path.Direction.CW)
            }
            else -> path.addRoundRect(rect, w * 0.28f, w * 0.28f, Path.Direction.CW)
        }
        return path
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0) return
        val left = (width - size) / 2f
        val top = (height - size) / 2f
        val rect = RectF(left, top, left + size, top + size)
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
                fillPaint.color = Color.argb(90, 140, 150, 160)
                canvas.drawPath(shapePath(rect), fillPaint)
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
                canvas.drawRoundRect(body, size * 0.12f, size * 0.12f, fillPaint)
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
        // Default: translucent cover with a 2x2 preview grid.
        fillPaint.color = Color.argb(110, 30, 40, 55)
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
        val cx = rect.right - size * 0.08f
        val cy = rect.top + size * 0.08f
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
            fillPaint.color = Color.WHITE
            canvas.drawCircle(cx, cy, size * 0.11f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = size * 0.03f
                    color = Color.WHITE
                })
        }
    }
}

/** A simple analog clock face for the clock header. */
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
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.03f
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
