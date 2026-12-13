package com.mylauncher.app

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.format.DateFormat
import android.view.DragEvent
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/** Where an item lives, for drag-and-drop and menus. */
data class Loc(val kind: String, val page: Int = -1, val slot: Int = -1,
               val folder: Item? = null)

/**
 * The home screen. A real HOME launcher: multiple pages, dock, folders,
 * widgets, gestures, D-pad navigation for keypad phones, and the Qin
 * clock page. All layout is built in code from settings, so every preset
 * and every customization applies immediately.
 */
class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var content: LinearLayout
    private lateinit var pageContainer: FrameLayout
    private lateinit var dragZones: LinearLayout
    private var pages: MutableList<MutableList<Item?>> = mutableListOf()
    private var dock: MutableList<Item> = mutableListOf()
    private var qinButtons: MutableList<Item> = mutableListOf()
    private var currentPage = 0 // display page (Qin clock page is 0 when on)
    private var dragLoc: Loc? = null
    private var dragItem: Item? = null
    private var dragActive = false
    private var secondaryLaunchedAt = 0L
    private var pendingIconPkg = ""
    private var pendingWidgetId = -1
    private var folderDialog: AlertDialog? = null
    private val widgetHost by lazy { AppWidgetHost(this, 1024) }
    private val widgetViews = HashMap<Int, AppWidgetHostView>()
    private var scaleDetector: ScaleGestureDetector? = null
    private var pinchHandled = false
    private var lastPrefsHash = 0
    private var qinClock: TextView? = null
    private var qinDate: TextView? = null
    private var qinHebrewDate: TextView? = null
    private var qinBattery: TextView? = null
    private var homeVisible = false

    companion object {
        private const val REQ_BIND_WIDGET = 1001
        private const val REQ_CONFIGURE_WIDGET = 1002
        private const val REQ_CUSTOM_ICON = 1003
        private const val REQ_WALLPAPER = 1004
    }

    // ----- lifecycle -----
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        if (!P.b(this, "qinOnly103")) {
            Presets.apply(this, Presets.ALL.first())
            P.sp(this).edit().putBoolean("qinOnly103", true)
                .putBoolean("hideStatusBar", false).putBoolean("fullscreen", false)
                .putBoolean("qinFilledV101", false).apply()
        }
        ensureDefaultLayout()
        buildRoot()
        registerReceivers()
        scaleDetector = ScaleGestureDetector(this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(d: ScaleGestureDetector): Boolean {
                    pinchHandled = false; return true
                }
                override fun onScale(d: ScaleGestureDetector): Boolean {
                    if (!pinchHandled && (d.scaleFactor < 0.82f || d.scaleFactor > 1.22f)) {
                        pinchHandled = true
                        doGestureAction(P.s(this@MainActivity, "gPinch"), "gPinch")
                    }
                    return true
                }
            })
        rebuild()
        if (!P.b(this, "firstRunDone")) {
            P.setB(this, "firstRunDone", true)
            Apps.requestDefaultLauncher(this)
        }
        if (!P.sp(this).contains("gDoubleTap")) P.setS(this, "gDoubleTap", "hidden"); Updater.check(this, manual = false)
    }

    override fun onResume() {
        super.onResume()
        homeVisible = true
        val prefsHash = P.sp(this).all.hashCode()
        if (prefsHash != lastPrefsHash) rebuild() else refreshQinClock()
    }

    override fun onPause() {
        homeVisible = false
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        rebuild()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        folderDialog?.dismiss()
        goToPage(0)
    }

    @Deprecated("Back on the home screen goes to the first page")
    override fun onBackPressed() {
        if (currentPage != 0) goToPage(0)
        // On the first page, Back does nothing, like every launcher.
    }

    private fun registerReceivers() {
        val packageFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val timeFilter = IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(packageReceiver, packageFilter, Context.RECEIVER_NOT_EXPORTED)
            registerReceiver(timeReceiver, timeFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(packageReceiver, packageFilter)
            registerReceiver(timeReceiver, timeFilter)
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_PACKAGE_REMOVED &&
                intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            Apps.invalidate()
            Thread {
                Apps.load(this@MainActivity)
                runOnUiThread { if (!isFinishing && !isDestroyed) rebuild() }
            }.start()
        }
    }
    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            if (homeVisible) refreshQinClock()
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(packageReceiver) } catch (e: Exception) { /* ignore */ }
        try { unregisterReceiver(timeReceiver) } catch (e: Exception) { /* ignore */ }
        super.onDestroy()
    }

    // ----- layout data -----
    private fun qinOn(): Boolean = P.b(this, "qinHome")
    private fun totalPages(): Int = pages.size + if (qinOn()) 1 else 0
    private fun gridIndex(displayPage: Int): Int = displayPage - if (qinOn()) 1 else 0
    private fun isQinPage(displayPage: Int): Boolean = qinOn() && displayPage == 0

    private fun pageGrid(page: Int): Pair<Int, Int> {
        val override = P.map(this, "pageGrids")[page.toString()]
        if (!override.isNullOrEmpty()) {
            val parts = override.split("x")
            val cols = parts.getOrNull(0)?.toIntOrNull()
            val rows = parts.getOrNull(1)?.toIntOrNull()
            if (cols != null && rows != null) return cols.coerceIn(1, 8) to rows.coerceIn(1, 10)
        }
        return P.i(this, "cols").coerceIn(1, 8) to P.i(this, "rows").coerceIn(1, 10)
    }

    private fun fillQinPagesIfNeeded() { if (!P.b(this, "qinHome") || P.b(this, "qinFilledV101")) return; if (P.s(this, "bgStyle") == "gradient_blue") P.setS(this, "bgStyle", "wallpaper"); val hidden = P.hiddenFromLauncher(this); val placed = HashSet<String>(); for (page in pages) for (item in page) if (item != null) placed.add(item.pkg); for (item in qinButtons) placed.add(item.pkg); val existing = pages.flatMap { it }.filterNotNull().filter { it.pkg !in hidden }; val priority = listOf("Phone", "Messages", "Contacts", "Camera", "Photos", "Gallery", "Clock", "Calendar", "Settings", "Files", "Chrome", "Browser", "Maps", "Gmail", "Play Store", "WhatsApp"); val ordered = Apps.load(this).filter { it.pkg !in placed && it.pkg !in hidden && it.pkg != packageName }.sortedWith(compareBy<AppInfo> { app -> val idx = priority.indexOfFirst { word -> app.label.contains(word, ignoreCase = true) }; if (idx < 0) priority.size else idx }.thenBy { it.label.lowercase() }).map { it.toItem() }; val all = existing + ordered; if (all.isNotEmpty()) { pages = all.chunked(9).map { chunk -> val page = chunk.map { it as Item? }.toMutableList(); while (page.size < 9) page.add(null); page }.toMutableList(); if (currentPage >= pages.size) currentPage = 0; saveLayout() }; P.setB(this, "qinFilledV101", true) } private fun removeEmptyPages() { val kept = pages.filter { page -> page.any { it != null } }; if (kept.isNotEmpty() && kept.size != pages.size) { pages = kept.toMutableList(); if (currentPage >= pages.size) currentPage = pages.size - 1; saveLayout() } } private fun showEdgePill(left: Boolean, progress: Float, y: Float) { if (!::root.isInitialized) return; var pill = edgePill; if (pill == null) { pill = View(this); pill.background = Ui.rounded(Color.argb(220, 255, 255, 255), 14f, this); Ui.elevate(pill, this, 8f); root.addView(pill, FrameLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 64))); edgePill = pill }; val p = progress.coerceIn(0f, 1f); pill.alpha = 0.35f + 0.65f * p; pill.scaleX = 0.5f + 0.7f * p; pill.scaleY = 0.7f + 0.5f * p; pill.translationX = if (left) -Ui.dp(this, 14) + Ui.dp(this, 30) * p else root.width - Ui.dp(this, 14) - Ui.dp(this, 30) * p; pill.translationY = (y - Ui.dp(this, 32)).coerceIn(Ui.dp(this, 24).toFloat(), (root.height - Ui.dp(this, 96)).toFloat().coerceAtLeast(Ui.dp(this, 24).toFloat())) } private fun hideEdgePill() { edgePill?.animate()?.alpha(0f)?.scaleX(0.4f)?.setDuration(160)?.withEndAction { edgePill?.let { root.removeView(it) }; edgePill = null }?.start() } private fun normalizePages() { removeEmptyPages();
        if (pages.isEmpty()) pages.add(mutableListOf()) // Qin pages are full of real apps, never empty
        var index = 0
        while (index < pages.size) {
            val (cols, rows) = pageGrid(index)
            val capacity = cols * rows
            val page = pages[index]
            if (page.size > capacity) {
                val overflow = page.drop(capacity).filterNotNull()
                while (page.size > capacity) page.removeAt(page.size - 1)
                if (overflow.isNotEmpty()) {
                    val next = mutableListOf<Item?>()
                    next.addAll(overflow)
                    pages.add(index + 1, next)
                }
            }
            while (page.size < capacity) page.add(null)
            index++
            if (index > 30) break
        }
    }

    private fun loadLayout() {
        pages = P.loadPages(this)
        dock = P.loadDock(this)
        qinButtons = loadQinButtons()
        normalizePages()
        if (currentPage >= totalPages()) currentPage = totalPages() - 1
        if (currentPage < 0) currentPage = 0
    }

    private fun saveLayout() {
        P.savePages(this, pages)
        P.saveDock(this, dock)
        saveQinButtons()
    }

    private fun loadQinButtons(): MutableList<Item> {
        val raw = P.sp(this).getString("qinButtons", null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<Item>()
            for (i in 0 until arr.length())
                arr.optJSONObject(i)?.let { out.add(Item.fromJson(it)) }
            out
        } catch (e: Exception) { mutableListOf() }
    }

    private fun saveQinButtons() {
        val arr = JSONArray()
        for (item in qinButtons) arr.put(item.toJson())
        P.sp(this).edit().putString("qinButtons", arr.toString()).apply()
    }

    private fun ensureDefaultLayout() {
        loadLayout()
        val apps = Apps.load(this)
        if (pages.all { page -> page.all { it == null } }) {
            val first = mutableListOf<Item?>()
            val candidates = listOfNotNull(
                Apps.findClock(this), Apps.findCalendar(this), Apps.findContacts(this),
                Apps.findGallery(this), Apps.findSettings(this),
                Apps.findByLabel(this, "Maps"), Apps.findByLabel(this, "Gmail", "Mail"),
                Apps.findByLabel(this, "Play Store"), Apps.findCamera(this),
                Apps.findMessages(this), Apps.findPhone(this), Apps.findBrowser(this)
            ).distinctBy { it.pkg }
            for (app in candidates.take(12)) first.add(app.toItem())
            pages = mutableListOf(first)
        }
        if (dock.isEmpty()) {
            dock = listOfNotNull(
                Apps.findPhone(this), Apps.findMessages(this),
                Apps.findBrowser(this), Apps.findCamera(this)
            ).distinctBy { it.pkg }.map { it.toItem() }.toMutableList()
        }
        if (qinButtons.isEmpty()) {
            qinButtons = mutableListOf()
            Apps.findMessages(this)?.let { qinButtons.add(it.toItem()) }
                ?: qinButtons.add(Item.app("special:messages", "", "Messages"))
            qinButtons.add(Item.app("special:calllog", "", "Call History"))
            Apps.findContacts(this)?.let { qinButtons.add(it.toItem()) }
                ?: qinButtons.add(Item.app("special:contacts", "", "Contacts"))
        }
        normalizePages()
        saveLayout()
    }

    // ----- building the screen -----
    private fun buildRoot() {
        root = FrameLayout(this)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        root.addView(content, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        dragZones = buildDragZones()
        dragZones.visibility = View.GONE
        val zoneParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 64))
        zoneParams.gravity = Gravity.TOP
        root.addView(dragZones, zoneParams)
        setContentView(root)
    }

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else Ui.dp(this, 24)
    }
    private fun navBarHeight(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun applyWindowAndBackground() {
        val hideStatus = P.b(this, "hideStatusBar") || P.b(this, "fullscreen")
        if (hideStatus) {
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (P.s(this, "bgStyle") == "color_white") {
            flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        if (P.b(this, "fullscreen")) {
            flags = flags or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
        window.decorView.systemUiVisibility = flags
        root.background = backgroundDrawable()
        val topPad = if (hideStatus) Ui.dp(this, 8) else statusBarHeight() + Ui.dp(this, 4)
        val bottomPad = if (P.b(this, "fullscreen")) Ui.dp(this, 8)
            else navBarHeight() + Ui.dp(this, 6)
        content.setPadding(Ui.dp(this, 10), topPad, Ui.dp(this, 10), bottomPad)
    }

    private fun backgroundDrawable(): GradientDrawable? {
        fun gradient(vararg colors: Int): GradientDrawable {
            val d = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors)
            d.shape = GradientDrawable.RECTANGLE
            return d
        }
        val dim = P.i(this, "bgDim").coerceIn(0, 80)
        fun dimmed(color: Int): Int {
            val f = 1f - dim / 100f
            return Color.rgb((Color.red(color) * f).toInt(),
                (Color.green(color) * f).toInt(), (Color.blue(color) * f).toInt())
        }
        return when (P.s(this, "bgStyle")) {
            "gradient_blue" -> gradient(dimmed(Color.rgb(4, 32, 84)),
                dimmed(Color.rgb(8, 74, 150)), dimmed(Color.rgb(14, 130, 190)))
            "gradient_dark" -> gradient(dimmed(Color.rgb(10, 12, 16)),
                dimmed(Color.rgb(32, 38, 48)))
            "gradient_purple" -> gradient(dimmed(Color.rgb(38, 16, 72)),
                dimmed(Color.rgb(96, 44, 140)), dimmed(Color.rgb(190, 80, 140)))
            "gradient_sunset" -> gradient(dimmed(Color.rgb(70, 30, 110)),
                dimmed(Color.rgb(210, 90, 80)), dimmed(Color.rgb(250, 180, 80)))
            "color_black" -> gradient(dimmed(Color.BLACK), dimmed(Color.BLACK))
            "color_white" -> gradient(Color.WHITE, Color.WHITE)
            "color_blue" -> gradient(dimmed(Color.rgb(11, 61, 145)),
                dimmed(Color.rgb(11, 61, 145)))
            else -> if (dim > 0) gradient(
                Color.argb(dim * 255 / 100, 0, 0, 0),
                Color.argb(dim * 255 / 100, 0, 0, 0)) else null
        }
    }

    private fun onDarkBackground(): Boolean =
        P.s(this, "bgStyle") != "color_white"

    private fun labelColor(): Int = when {
        P.b(this, "highContrast") -> if (onDarkBackground()) Color.WHITE else Color.BLACK
        else -> P.i(this, "labelColor").let { val lum = (0.299 * Color.red(it) + 0.587 * Color.green(it) + 0.114 * Color.blue(it)) / 255.0; if (it == 0 || (onDarkBackground() && lum < 0.35) || (!onDarkBackground() && lum > 0.85)) headerColor() else it }
    }
    private fun headerColor(): Int =
        if (onDarkBackground()) Color.WHITE else Color.rgb(18, 22, 28)

    fun rebuild(refreshWindow: Boolean = true) {
        if (!::content.isInitialized) return
        val focusedTag = currentFocus?.tag as? Loc; loadLayout(); fillQinPagesIfNeeded()
        qinClock = null
        qinDate = null
        qinHebrewDate = null
        qinBattery = null
        hiddenCache = null
        iconScalesCache = null
        if (refreshWindow) applyWindowAndBackground()
        content.removeAllViews()
        val qinPage = isQinPage(currentPage)
        if (false && P.s(this, "searchPos") == "top") {
            content.addView(buildSearchBar())
        }
        if (false && P.s(this, "clockStyle") != "none") {
            content.addView(buildHeader())
        }
        if (false) buildWidgetArea()?.let { content.addView(it) }
        pageContainer = FrameLayout(this)
        pageContainer.isLongClickable = true
        pageContainer.setOnLongClickListener { Extras.longPressEmpty(this) { showEmptyMenu() }; true }
        pageContainer.setOnDragListener { _, event -> onRootDrag(event) }
        val pageView = if (qinPage) buildQinPage() else buildGridPage(gridIndex(currentPage))
        pageContainer.addView(pageView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        content.addView(pageContainer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        content.addView(buildIndicator())
        if (false && P.s(this, "searchPos") == "bottom") {
            content.addView(buildSearchBar())
        }
        if (false) content.addView(buildDock())
        restoreFocus(focusedTag)
        lastPrefsHash = P.sp(this).all.hashCode()
    }

    private fun restoreFocus(tag: Loc?) {
        if (tag == null) return
        root.post {
            val target = findViewWithTag(root, tag) ?: findFirstFocusable(content)
            target?.requestFocus()
        }
    }

    private fun findFirstFocusable(view: View): View? {
        if (view.isFocusable && view.tag is Loc) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                findFirstFocusable(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun findViewWithTag(rootView: View, tag: Loc): View? {
        if (rootView.tag == tag) return rootView
        if (rootView is android.view.ViewGroup) {
            for (i in 0 until rootView.childCount) {
                findViewWithTag(rootView.getChildAt(i), tag)?.let { return it }
            }
        }
        return null
    }

    private fun goToPage(page: Int, animate: Boolean = true, fromOffsetPx: Float? = null) {
        val target = page.coerceIn(0, totalPages() - 1)
        if (target == currentPage) { rebuild(); return }
        val direction = if (target > currentPage) 1 else -1
        currentPage = target
        rebuild(refreshWindow = false)
        if (!animate || !::pageContainer.isInitialized) return
        // Slide the new page in from the swipe direction. When this follows a
        // drag, start where the finger left off so the motion is continuous.
        pageContainer.animate().cancel()
        val width = if (pageContainer.width > 0) pageContainer.width
            else resources.displayMetrics.widthPixels
        pageContainer.translationX = fromOffsetPx ?: (width * 0.45f * direction)
        pageContainer.alpha = 0.35f
        pageContainer.rotationY = 0f
        pageContainer.animate().translationX(0f).alpha(1f)
            .setDuration(200)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
    }

    // ----- header, search, indicator -----
    private fun timeText(big: Boolean): String {
        val pattern = when {
            DateFormat.is24HourFormat(this) -> "HH:mm"
            big -> "h:mm"
            else -> "h:mm"
        }
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Calendar.getInstance().time)
    }

    private fun dateText(): String {
        val pattern = P.s(this, "dateFormat")
        val gregorian = try {
            SimpleDateFormat(pattern, Locale.getDefault())
                .format(Calendar.getInstance().time)
        } catch (e: Exception) {
            SimpleDateFormat("EEE, MMM d", Locale.getDefault())
                .format(Calendar.getInstance().time)
        }
        return if (P.b(this, "hebrewDate")) {
            gregorian + "  -  " + HebrewDate.format(Calendar.getInstance())
        } else gregorian
    }

    private fun batteryPercent(): Int {
        return try {
            val intent = registerReceiver(null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) level * 100 / scale else -1
        } catch (e: Exception) { -1 }
    }

    private fun buildHeader(): View {
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        holder.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 2))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val textColumn = LinearLayout(this)
        textColumn.orientation = LinearLayout.VERTICAL
        when (P.s(this, "clockStyle")) {
            "analog" -> {
                val analog = AnalogClockView(this)
                analog.faceColor = headerColor()
                analog.handColor = headerColor()
                analog.accentColor = Ui.accent(this)
                analog.isFocusable = true
                analog.background = Ui.focusableBg(this)
                analog.contentDescription = "Clock"
                analog.setOnClickListener { openClockApp() }
                row.addView(analog, LinearLayout.LayoutParams(
                    Ui.dp(this, 76), Ui.dp(this, 76)))
            }
            "big" -> textColumn.addView(
                Ui.label(this, timeText(true), 54f, headerColor(), bold = true))
            "minimal" -> textColumn.addView(
                Ui.label(this, timeText(false), 28f, headerColor()))
            else -> textColumn.addView(
                Ui.label(this, timeText(true), 40f, headerColor(), bold = true))
        }
        val date = Ui.label(this, dateText(), 15f, headerColor())
        date.isFocusable = true
        date.background = Ui.focusableBg(this)
        date.setOnClickListener { openCalendarApp() }
        textColumn.addView(date)
        if (P.b(this, "batteryHeader")) {
            val pct = batteryPercent()
            if (pct >= 0) textColumn.addView(
                Ui.label(this, "Battery $pct%", 13f, headerColor()))
        }
        row.addView(textColumn, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (P.b(this, "quickButtons")) {
            row.addView(quickButton("Light") { Apps.toggleTorch(this) })
            row.addView(quickButton("Camera") { Apps.launchPkg(this, "special:camera") })
        }
        if (P.b(this, "lockShortcut")) {
            row.addView(quickButton("Lock") { lockScreen() })
        }
        holder.addView(row)
        return holder
    }

    private fun quickButton(text: String, onClick: () -> Unit): View {
        val button = Ui.label(this, text, 13f, headerColor(), bold = true)
        button.gravity = Gravity.CENTER
        button.isFocusable = true
        button.isClickable = true
        button.background = Ui.focusableBg(this,
            Color.argb(70, 30, 40, 55), 20f)
        button.setPadding(Ui.dp(this, 12), Ui.dp(this, 8),
            Ui.dp(this, 12), Ui.dp(this, 8))
        button.setOnClickListener { onClick() }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        params.setMargins(Ui.dp(this, 4), 0, 0, 0)
        button.layoutParams = params
        return button
    }

    private fun openClockApp() {
        val clock = Apps.findClock(this)
        if (clock != null) Apps.launch(this, clock.toItem())
        else Ui.toast(this, "No clock app found")
    }
    private fun openCalendarApp() {
        val calendar = Apps.findCalendar(this)
        if (calendar != null) Apps.launch(this, calendar.toItem())
        else Ui.toast(this, "No calendar app found")
    }

    private fun buildSearchBar(): View {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.isFocusable = true
        bar.isClickable = true
        bar.background = Ui.focusableBg(this,
            if (onDarkBackground()) Color.argb(210, 245, 248, 252)
            else Color.argb(40, 20, 30, 45), 28f)
        bar.setPadding(Ui.dp(this, 18), Ui.dp(this, 10),
            Ui.dp(this, 18), Ui.dp(this, 10))
        val text = Ui.label(this, "Search apps",
            16f, if (onDarkBackground()) Color.rgb(70, 80, 92) else headerColor())
        bar.addView(text, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val mic = Ui.label(this, "Voice", 13f, Ui.accent(this), bold = true)
        mic.isFocusable = true
        mic.isClickable = true
        mic.background = Ui.focusableBg(this)
        mic.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4))
        mic.setOnClickListener { voiceSearch() }
        bar.addView(mic)
        bar.setOnClickListener { openDrawer(focusSearch = true) }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        params.setMargins(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6))
        bar.layoutParams = params
        return bar
    }

    private fun voiceSearch() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_WEB_SEARCH)
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            startActivity(intent)
        } catch (e: Exception) {
            openDrawer(focusSearch = true)
        }
    }

    private fun buildIndicator(): View {
        if (qinOn() && P.s(this, "indicator") == "dots") return buildQinPageIndicator()
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.HORIZONTAL
        holder.gravity = Gravity.CENTER
        holder.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2))
        val style = P.s(this, "indicator")
        if (style != "none" && totalPages() > 1) {
            for (page in 0 until totalPages()) {
                val dot = TextView(this)
                val selected = page == currentPage
                when (style) {
                    "numbers" -> {
                        dot.text = (page + 1).toString()
                        dot.textSize = 13f * Ui.textScale(this)
                        dot.setTextColor(if (selected) Ui.accent(this) else headerColor())
                        dot.setPadding(Ui.dp(this, 8), Ui.dp(this, 2),
                            Ui.dp(this, 8), Ui.dp(this, 2))
                    }
                    "line" -> {
                        dot.background = Ui.rounded(
                            if (selected) Ui.accent(this)
                            else Color.argb(120, 200, 210, 220), 3f, this)
                        val params = LinearLayout.LayoutParams(
                            Ui.dp(this, if (selected) 28 else 14), Ui.dp(this, 4))
                        params.setMargins(Ui.dp(this, 3), Ui.dp(this, 6),
                            Ui.dp(this, 3), Ui.dp(this, 6))
                        dot.layoutParams = params
                    }
                    else -> {
                        dot.text = if (selected) "\u25CF" else "\u25CB"
                        dot.textSize = 11f
                        dot.setTextColor(if (selected) Ui.accent(this) else headerColor())
                        dot.setPadding(Ui.dp(this, 4), Ui.dp(this, 2),
                            Ui.dp(this, 4), Ui.dp(this, 2))
                    }
                }
                dot.isFocusable = true
                dot.isClickable = true
                dot.contentDescription = "Page ${page + 1}"
                val targetPage = page
                dot.setOnClickListener { goToPage(targetPage) }
                dot.setOnDragListener { _, event ->
                    if (event.action == DragEvent.ACTION_DROP) {
                        dropOnPage(targetPage); true
                    } else true
                }
                holder.addView(dot)
            }
        }
        if (P.b(this, "drawerButton")) {
            val appsButton = Ui.label(this, "All apps", 13f, headerColor(), bold = true)
            appsButton.isFocusable = true
            appsButton.isClickable = true
            appsButton.background = Ui.focusableBg(this,
                Color.argb(70, 30, 40, 55), 18f)
            appsButton.setPadding(Ui.dp(this, 12), Ui.dp(this, 5),
                Ui.dp(this, 12), Ui.dp(this, 5))
            appsButton.setOnClickListener { openDrawer(false) }
            appsButton.setOnDragListener { _, event ->
                if (event.action == DragEvent.ACTION_DROP) {
                    removeDraggedItem(); true
                } else true
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            params.setMargins(Ui.dp(this, 10), 0, 0, 0)
            appsButton.layoutParams = params
            holder.addView(appsButton)
        }
        return holder
    }

    /** Compact dot strip on Qin Home: the current page is an accent pill. */
    private fun buildQinPageIndicator(): View {
        val strip = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFocusable = false
            isFillViewport = true
        }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
        strip.addView(row, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        var selectedCell: View? = null
        for (page in 0 until totalPages()) {
            val selected = page == currentPage
            val cell = FrameLayout(this).apply {
                isClickable = true
                isFocusable = true
                isSelected = selected
                contentDescription = "Page ${page + 1} of ${totalPages()}"
                background = Ui.focusableBg(this@MainActivity, Color.TRANSPARENT, 6f)
                setOnClickListener { goToPage(page) }
                setOnDragListener { _, event ->
                    if (event.action == DragEvent.ACTION_DROP) dropOnPage(page)
                    true
                }
            }
            val marker = View(this).apply {
                background = Ui.rounded(
                    if (selected) Ui.accent(this@MainActivity) else Color.argb(145, 229, 239, 246),
                    4f, this@MainActivity)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            cell.addView(marker, FrameLayout.LayoutParams(
                Ui.dp(this, if (selected) 16 else 6), Ui.dp(this, 6), Gravity.CENTER))
            row.addView(cell, LinearLayout.LayoutParams(
                Ui.dp(this, if (selected) 21 else 10), Ui.dp(this, 22)))
            if (selected) selectedCell = cell
        }
        strip.post { selectedCell?.let { strip.scrollTo(it.left - (strip.width - it.width) / 2, 0) } }
        return strip
    }

    // ----- Qin clock page -----
    private fun buildQinPage(): View {
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        holder.gravity = Gravity.CENTER_HORIZONTAL
        holder.setPadding(Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 8))
        val smallScreen = resources.configuration.screenWidthDp in 1..340
        val clock = Ui.label(this, timeText(true),
            if (smallScreen) 68f else 96f, headerColor(), bold = true)
        clock.gravity = Gravity.CENTER
        clock.isFocusable = false
        clock.background = Ui.focusableBg(this)
        clock.typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.BOLD); clock.setShadowLayer(8f, 0f, 3f, Color.argb(130, 0, 0, 0)); clock.setOnClickListener { openClockApp() }
        holder.addView(clock)
        qinClock = clock
        qinDate = Ui.label(this, "", if (smallScreen) 19f else 23f, headerColor()).apply {
            gravity = Gravity.CENTER
            setShadowLayer(6f, 0f, 2f, Color.argb(120, 0, 0, 0))
            setPadding(0, Ui.dp(this@MainActivity, 6), 0, Ui.dp(this@MainActivity, 2))
            setOnClickListener { openCalendarApp() }
            holder.addView(this)
        }
        if (P.b(this, "hebrewDate")) {
            qinHebrewDate = Ui.label(this, "", if (smallScreen) 18f else 22f, headerColor()).apply {
                gravity = Gravity.CENTER
                setShadowLayer(6f, 0f, 2f, Color.argb(120, 0, 0, 0))
                holder.addView(this)
            }
        }
        if (P.b(this, "batteryHeader")) {
            qinBattery = Ui.label(this, "", 14f, headerColor()).apply {
                gravity = Gravity.CENTER
                holder.addView(this)
            }
        }
        refreshQinClock()
        val spacer = View(this)
        holder.addView(spacer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        val hidden = hiddenSet()
        for (index in 0 until 3) {
            val item = qinButtons.getOrNull(index)?.takeUnless { it.pkg in hidden }
                ?: Item.app("special:settings", "", "Settings")
            val cell = buildCell(item, Loc("qin", slot = index),
                iconDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density * 0.22f).toInt().coerceIn(48, 76),
                labelSize = if (smallScreen) 14f else 16f,
                showLabel = true, bigButton = true)
            val params = LinearLayout.LayoutParams(0,
                Ui.dp(this, if (smallScreen) 122 else 142), 1f)
            params.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0)
            buttons.addView(cell, params)
        }
        holder.addView(buttons, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT))
        return holder
    }

    private fun refreshQinClock() {
        val clock = qinClock ?: return
        val now = Calendar.getInstance()
        clock.text = timeText(true)
        qinDate?.text = try {
            SimpleDateFormat(P.s(this, "dateFormat"), Locale.getDefault()).format(now.time)
        } catch (e: IllegalArgumentException) {
            SimpleDateFormat("yyyy-MM-dd EEE", Locale.getDefault()).format(now.time)
        }
        qinHebrewDate?.text = HebrewDate.format(now)
        qinBattery?.let { view ->
            val percent = batteryPercent()
            view.visibility = if (percent < 0) View.GONE else View.VISIBLE
            view.text = "Battery $percent%"
        }
    }

    // ----- grid page, dock, cells -----
    private fun buildGridPage(pageIndex: Int): View {
        val (cols, rows) = pageGrid(pageIndex)
        val page = pages.getOrNull(pageIndex) ?: mutableListOf()
        val hidden = hiddenSet()
        val grid = LinearLayout(this); grid.setPadding(Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 12))
        grid.orientation = LinearLayout.VERTICAL
        for (row in 0 until rows) {
            val rowView = LinearLayout(this)
            rowView.orientation = LinearLayout.HORIZONTAL
            for (col in 0 until cols) {
                val slot = row * cols + col
                val item = page.getOrNull(slot)?.takeUnless { it.pkg in hidden }
                val cell = buildCell(item, Loc("home", pageIndex, slot),
                    iconDp = if (P.b(this, "qinHome")) (resources.displayMetrics.widthPixels / resources.displayMetrics.density * 0.22f).toInt().coerceIn(48, 76) else P.i(this, "iconSize"),
                    labelSize = P.i(this, "textSize").toFloat(),
                    showLabel = P.b(this, "showLabels"), bigButton = false)
                rowView.addView(cell, LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            }
            grid.addView(rowView, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        return grid
    }

    private fun buildDock(): View {
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.HORIZONTAL
        holder.gravity = Gravity.CENTER
        holder.background = Ui.rounded(Color.argb(90, 25, 35, 50), 26f, this)
        holder.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6))
        val count = P.i(this, "dockCount").coerceIn(1, 7)
        for (slot in 0 until count) {
            val item = dock.getOrNull(slot)
            val cell = buildCell(item, Loc("dock", slot = slot),
                iconDp = (P.i(this, "iconSize") * 0.92f).toInt(),
                labelSize = P.i(this, "textSize").toFloat(),
                showLabel = P.b(this, "dockLabels"), bigButton = false)
            holder.addView(cell, LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        params.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 2))
        holder.layoutParams = params
        return holder
    }

    private fun drawerDotsBitmap(sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        val radius = sizePx * 0.09f
        for (row in 0 until 3) for (col in 0 until 3) {
            canvas.drawCircle(sizePx * (0.25f + col * 0.25f),
                sizePx * (0.25f + row * 0.25f), radius, paint)
        }
        return bmp
    }

    private fun buildCell(item: Item?, loc: Loc, iconDp: Int, labelSize: Float,
                          showLabel: Boolean, bigButton: Boolean): View {
        val cell = FrameLayout(this)
        cell.tag = loc
        cell.setOnDragListener { _, event -> onCellDrag(event, loc) }
        if (item == null) {
            cell.isLongClickable = true
            cell.setOnLongClickListener { Extras.longPressEmpty(this) { showEmptyMenu() }; true }
            return cell
        }
        cell.isFocusable = true
        cell.isClickable = true
        cell.isLongClickable = true
        cell.background = if (bigButton) Ui.focusableBg(this,
            Color.TRANSPARENT, 20f) else Ui.focusableBg(this)
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.gravity = Gravity.CENTER
        column.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4))
        val scalePercent = iconScales()[item.pkg]?.toIntOrNull() ?: 100
        val widthDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt(); val heightDp = (resources.displayMetrics.heightPixels / resources.displayMetrics.density).toInt(); val rowCap = (heightDp * 0.46f / P.i(this, "rows").coerceAtLeast(1) - 18).toInt().coerceIn(34, 72); val capDp = if (bigButton) 84 else minOf((widthDp / P.i(this, "cols").coerceAtLeast(1) * 0.70f).toInt().coerceIn(36, 72), rowCap); val effectiveIconDp = (iconDp * scalePercent / 100).coerceIn(24, capDp)
        val iconView = IconView(this)
        val chosenShape = P.s(this, "iconShape")
        iconView.shape = if (qinOn() && chosenShape == "squircle") "qin" else chosenShape
        iconView.accentColor = Ui.accent(this)
        iconView.badgeStyle = P.s(this, "badgeStyle")
        iconView.folderCover = P.s(this, "folderCover")
        val iconPx = Ui.dp(this, effectiveIconDp)
        if (item.type == "folder") {
            val bitmaps = item.apps.filterNot { it.pkg in hiddenSet() }.take(4).mapNotNull {
                Apps.icon(this, it.pkg, it.cls, Ui.dp(this, 72))
            }
            iconView.setFolder(bitmaps)
            iconView.badgeCount = item.apps.sumOf { BadgeListenerService.counts[it.pkg] ?: 0 }
        } else if (item.pkg == "special:drawer") {
            iconView.setIcon(drawerDotsBitmap(iconPx))
        } else {
            iconView.setIcon(Apps.icon(this, item.pkg, item.cls, iconPx))
            iconView.badgeCount = BadgeListenerService.counts[item.pkg] ?: 0
        }
        column.addView(iconView, LinearLayout.LayoutParams(iconPx, iconPx))
        val labelText = if (item.type == "folder") {
            item.folderName.ifEmpty { "Folder" }
        } else Apps.displayLabel(this, item)
        iconView.fallbackLabel = labelText
        cell.contentDescription = labelText
        if (showLabel) {
            val label = Ui.label(this, labelText, labelSize, labelColor(),
                bold = bigButton)
            label.gravity = Gravity.CENTER
            label.maxLines = 1; label.includeFontPadding = false; label.setShadowLayer(8f, 0f, 2f, Color.BLACK); label.typeface = android.graphics.Typeface.DEFAULT_BOLD; label.setPadding(Ui.dp(this, 2), Ui.dp(this, 5), Ui.dp(this, 2), 0)
            label.ellipsize = android.text.TextUtils.TruncateAt.END
            if (onDarkBackground()) label.setShadowLayer(3f, 0f, 1f, Color.BLACK)
            column.addView(label, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        cell.addView(column, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        cell.setOnClickListener { if (System.currentTimeMillis() >= suppressClickUntil) onItemClick(item, loc) }
        cell.setOnLongClickListener { showItemMenu(item, loc); true }
        attachSecondarySwipe(cell, item)
        return cell
    }

    private fun onItemClick(item: Item, loc: Loc) {
        when {
            item.type == "folder" -> showFolder(item, loc)
            item.pkg == "special:drawer" -> openDrawer(false)
            item.pkg == "special:lock" -> lockScreen()
            else -> if (Extras.isDisguised(item) && P.s(this, "disguisedOpen") != "longpress") Extras.openDisguised(this, item) else Extras.checkAppLock(this, item.pkg) { Apps.launch(this, item) }
        }
    }

    /** Swipe up on an icon opens its secondary app, if one is set. */
    private fun attachSecondarySwipe(cell: View, item: Item) {
        if (item.type == "folder") return
        var downY = 0f
        var downX = 0f
        cell.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY; downX = event.rawX; cell.animate().scaleX(0.90f).scaleY(0.90f).setDuration(90).start(); false
                }
                MotionEvent.ACTION_UP -> {
                    cell.animate().scaleX(1f).scaleY(1f).setDuration(180).start(); val dy = downY - event.rawY
                    val dx = abs(event.rawX - downX)
                    val secondary = P.map(this, "secondaryApps")[item.pkg]
                    if (!secondary.isNullOrEmpty() && dy > Ui.dp(this, 42) &&
                        dy > dx * 1.5f) {
                        secondaryLaunchedAt = System.currentTimeMillis()
                        Apps.launchPkg(this, secondary)
                        true
                    } else false
                }
                else -> false
            }
        }
    }

    // ----- widgets -----
    private fun buildWidgetArea(): View? {
        val ids = P.widgetIds(this)
        if (ids.isEmpty()) return null
        val manager = AppWidgetManager.getInstance(this)
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        val validIds = mutableListOf<Int>()
        val stackIds = if (P.b(this, "widgetStack") && ids.size > 1) listOf(ids[((P.i(this, "widgetStackIndex") % ids.size) + ids.size) % ids.size]) else ids; for (id in stackIds) {
            val info = manager.getAppWidgetInfo(id)
            if (info == null) {
                try { widgetHost.deleteAppWidgetId(id) } catch (e: Exception) { /* ignore */ }
                widgetViews.remove(id)
                continue
            }
            validIds.add(id)
            val hostView = widgetViews.getOrPut(id) {
                widgetHost.createView(this, id, info)
            }
            (hostView.parent as? android.view.ViewGroup)?.removeView(hostView)
            hostView.setAppWidget(id, info)
            val heightDp = P.i(this, "widgetHeight").coerceIn(60, 420)
            val widthDp = resources.configuration.screenWidthDp.coerceAtLeast(200)
            try {
                hostView.updateAppWidgetSize(null, widthDp, heightDp, widthDp, heightDp)
            } catch (e: Exception) { /* older widgets */ }
            val stackDownX = floatArrayOf(0f); hostView.setOnTouchListener { _, event -> if (event.actionMasked == MotionEvent.ACTION_DOWN) stackDownX[0] = event.rawX; if (event.actionMasked == MotionEvent.ACTION_UP && P.b(this, "widgetStack")) { val dx = event.rawX - stackDownX[0]; if (kotlin.math.abs(dx) > Ui.dp(this, 56)) { P.setI(this, "widgetStackIndex", P.i(this, "widgetStackIndex") + if (dx < 0) 1 else -1); rebuild(); true } else false } else false }; hostView.isLongClickable = true
            hostView.setOnLongClickListener { showWidgetMenu(id); true }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, heightDp))
            params.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4))
            holder.addView(hostView, params)
        }
        if (validIds.size != ids.size) P.saveWidgetIds(this, validIds)
        return if (validIds.isEmpty()) null else holder
    }

    private fun showWidgetMenu(widgetId: Int) {
        Ui.choose(this, "Widget", listOf(
            "Resize widget", "Add another widget", "Remove widget")) { which ->
            when (which) {
                0 -> Ui.slider(this, "Widget height", 60, 420,
                    P.i(this, "widgetHeight"), "dp") { value ->
                    P.setI(this, "widgetHeight", value); rebuild()
                }
                1 -> pickWidget()
                2 -> {
                    val ids = P.widgetIds(this)
                    ids.remove(widgetId)
                    P.saveWidgetIds(this, ids)
                    widgetViews.remove(widgetId)
                    try { widgetHost.deleteAppWidgetId(widgetId) }
                    catch (e: Exception) { /* ignore */ }
                    rebuild()
                }
            }
        }
    }

    private fun pickWidget() {
        val manager = AppWidgetManager.getInstance(this)
        val providers = try { manager.installedProviders } catch (e: Exception) { emptyList() }
        if (providers.isEmpty()) {
            Ui.toast(this, "No widgets are available on this phone")
            return
        }
        val sorted = providers.sortedBy {
            it.loadLabel(packageManager).lowercase()
        }
        Ui.choose(this, "Add widget",
            sorted.map { it.loadLabel(packageManager) }) { which ->
            addWidget(sorted[which])
        }
    }

    private fun addWidget(info: AppWidgetProviderInfo) {
        val manager = AppWidgetManager.getInstance(this)
        val id = widgetHost.allocateAppWidgetId()
        pendingWidgetId = id
        val bound = try {
            manager.bindAppWidgetIdIfAllowed(id, info.provider)
        } catch (e: Exception) { false }
        if (bound) {
            configureOrFinishWidget(id, info)
        } else {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            try {
                startActivityForResult(intent, REQ_BIND_WIDGET)
            } catch (e: Exception) {
                Ui.toast(this, "Could not add this widget")
                try { widgetHost.deleteAppWidgetId(id) } catch (ignored: Exception) { }
            }
        }
    }

    private fun configureOrFinishWidget(id: Int, info: AppWidgetProviderInfo?) {
        val configure = info?.configure
        if (configure != null) {
            try {
                val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                    .setComponent(configure)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                startActivityForResult(intent, REQ_CONFIGURE_WIDGET)
                return
            } catch (e: Exception) { /* finish without configuring */ }
        }
        finishAddWidget(id)
    }

    private fun finishAddWidget(id: Int) {
        val ids = P.widgetIds(this)
        if (!ids.contains(id)) ids.add(id)
        P.saveWidgetIds(this, ids)
        pendingWidgetId = -1
        Ui.toast(this, "Widget added. Long-press it to resize or remove.")
        rebuild()
    }

    // ----- drag and drop -----
    private fun buildDragZones(): LinearLayout {
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.HORIZONTAL
        holder.setBackgroundColor(Color.argb(235, 16, 20, 24))
        holder.setPadding(Ui.dp(this, 6), statusBarHeight(), Ui.dp(this, 6), Ui.dp(this, 6))
        for ((label, zone) in listOf(
            "Edit" to "edit", "Remove" to "remove",
            "App info" to "info", "Uninstall" to "uninstall")) {
            val view = Ui.label(this, label, 15f, Color.WHITE, bold = true)
            view.gravity = Gravity.CENTER
            view.background = Ui.rounded(Color.argb(90, 60, 75, 95), 14f, this)
            view.setOnDragListener { v, event ->
                when (event.action) {
                    DragEvent.ACTION_DRAG_ENTERED ->
                        v.background = Ui.rounded(Ui.accent(this), 14f, this)
                    DragEvent.ACTION_DRAG_EXITED ->
                        v.background = Ui.rounded(Color.argb(90, 60, 75, 95), 14f, this)
                    DragEvent.ACTION_DROP -> handleZoneDrop(zone)
                }
                true
            }
            val params = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            params.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0)
            holder.addView(view, params)
        }
        return holder
    }

    private fun vibrate() {
        if (!P.b(this, "vibrate")) return
        try {
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(VibrationEffect.createOneShot(35,
                    VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION") vibrator.vibrate(35)
            }
        } catch (e: Exception) { /* ignore */ }
    }

    private fun startItemDrag(view: View, item: Item, loc: Loc) { if (Extras.isDisguised(item) && P.s(this, "disguisedOpen") == "longpress") { Extras.openDisguised(this, item); return }
        vibrate()
        dragLoc = loc
        dragItem = item
        dragActive = true
        dragZones.visibility = View.VISIBLE
        val clip = ClipData.newPlainText("launcher-item",
            if (item.type == "folder") item.folderName else item.pkg)
        val shadow = View.DragShadowBuilder(view)
        val started = if (Build.VERSION.SDK_INT >= 24) {
            view.startDragAndDrop(clip, shadow, item, 0)
        } else {
            @Suppress("DEPRECATION") view.startDrag(clip, shadow, item, 0)
        }
        if (!started) {
            dragActive = false
            dragZones.visibility = View.GONE
            showItemMenu(item, loc)
        }
    }

    private fun endDrag() { dragItem = null; dragLoc = null;
        dragActive = false
        dragZones.visibility = View.GONE
    }

    private fun onRootDrag(event: DragEvent): Boolean {
        if (event.action == DragEvent.ACTION_DRAG_ENDED) { val i = dragItem; val l = dragLoc; endDrag(); if (i != null && l != null) showItemMenu(i, l) }
        return true
    }

    private fun onCellDrag(event: DragEvent, target: Loc): Boolean {
        when (event.action) {
            DragEvent.ACTION_DROP -> handleCellDrop(target)
            DragEvent.ACTION_DRAG_ENDED -> { val i = dragItem; val l = dragLoc; endDrag(); if (i != null && l != null) showItemMenu(i, l) }
        }
        return true
    }

    private fun getItemAt(loc: Loc): Item? = when (loc.kind) {
        "home" -> pages.getOrNull(loc.page)?.getOrNull(loc.slot)
        "dock" -> dock.getOrNull(loc.slot)
        "qin" -> qinButtons.getOrNull(loc.slot)
        "folder" -> loc.folder?.apps?.getOrNull(loc.slot)
        else -> null
    }

    private fun setItemAt(loc: Loc, item: Item?) {
        when (loc.kind) {
            "home" -> {
                val page = pages.getOrNull(loc.page) ?: return
                while (page.size <= loc.slot) page.add(null)
                page[loc.slot] = item
            }
            "dock" -> {
                if (item == null) {
                    if (loc.slot in dock.indices) dock.removeAt(loc.slot)
                } else if (loc.slot in dock.indices) dock[loc.slot] = item
                else dock.add(item)
            }
            "qin" -> {
                if (item != null) {
                    while (qinButtons.size <= loc.slot)
                        qinButtons.add(Item.app("special:settings", "", "Settings"))
                    qinButtons[loc.slot] = item
                }
            }
            "folder" -> {
                val folder = loc.folder ?: return
                if (item == null) {
                    if (loc.slot in folder.apps.indices) folder.apps.removeAt(loc.slot)
                } else if (loc.slot in folder.apps.indices) folder.apps[loc.slot] = item
                else folder.apps.add(item)
            }
        }
    }

    private fun removeDraggedItem() {
        val loc = dragLoc ?: return
        val item = dragItem ?: return
        if (loc.kind == "qin") {
            Ui.toast(this, "Qin buttons cannot be empty. Drop another app on it, or long-press and choose Edit.")
            endDrag(); return
        }
        setItemAt(loc, null)
        cleanupEmptyFolders()
        saveLayout()
        endDrag()
        Ui.toast(this, "Removed from home screen")
        rebuild()
    }

    private fun cleanupEmptyFolders() {
        for (page in pages) {
            for (i in page.indices) {
                val item = page[i]
                if (item != null && item.type == "folder" && item.apps.isEmpty()) {
                    page[i] = null
                }
            }
        }
        dock.removeAll { it.type == "folder" && it.apps.isEmpty() }
    }

    private fun handleZoneDrop(zone: String) {
        val loc = dragLoc ?: return
        val item = dragItem ?: return
        endDrag()
        when (zone) {
            "remove" -> { dragLoc = loc; dragItem = item; removeDraggedItem() }
            "info" -> if (item.type == "app") Apps.openAppInfo(this, item.pkg)
            "uninstall" -> if (item.type == "app" &&
                !item.pkg.startsWith("special:")) Apps.uninstall(this, item.pkg)
            else -> showItemMenu(item, loc)
        }
    }

    private fun dropOnPage(displayPage: Int) {
        val loc = dragLoc ?: return
        val item = dragItem ?: return
        endDrag()
        if (isQinPage(displayPage)) {
            Ui.toast(this, "Drop the app on one of the three big buttons instead")
            return
        }
        val pageIndex = gridIndex(displayPage)
        val page = pages.getOrNull(pageIndex) ?: return
        val emptySlot = page.indexOfFirst { it == null }
        if (emptySlot < 0) {
            Ui.toast(this, "That page is full")
            return
        }
        setItemAt(loc, null)
        page[emptySlot] = item
        cleanupEmptyFolders()
        saveLayout()
        goToPage(displayPage)
    }

    private fun handleCellDrop(target: Loc) {
        val source = dragLoc ?: return
        val item = dragItem ?: return
        endDrag()
        if (source == target) { showItemMenu(item, source); return }
        val targetItem = getItemAt(target)
        when {
            target.kind == "qin" -> {
                if (item.type == "folder") {
                    Ui.toast(this, "Qin buttons hold one app, not a folder")
                    return
                }
                setItemAt(target, item)
                if (source.kind != "qin") setItemAt(source, null)
            }
            targetItem == null -> {
                setItemAt(source, null)
                setItemAt(target, item)
            }
            targetItem.type == "folder" && item.type == "app" &&
                source.folder !== targetItem -> {
                targetItem.apps.add(item)
                setItemAt(source, null)
                Ui.toast(this, "Added to ${targetItem.folderName.ifEmpty { "folder" }}")
            }
            targetItem.type == "app" && item.type == "app" &&
                target.kind == "home" && source.kind != "folder" -> {
                val folder = Item(type = "folder", folderName = "Folder",
                    apps = mutableListOf(targetItem, item))
                setItemAt(source, null)
                setItemAt(target, folder)
                Ui.toast(this, "Folder created. Open it and tap Rename to name it.")
            }
            else -> {
                // Swap the two items.
                setItemAt(source, targetItem)
                setItemAt(target, item)
            }
        }
        cleanupEmptyFolders()
        saveLayout()
        rebuild()
    }

    // ----- folders -----
    private fun showFolder(folder: Item, loc: Loc) {
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(this)
        val grid = GridLayout(this)
        val cols = if (resources.configuration.screenWidthDp in 1..340) 3 else 4
        grid.columnCount = cols
        grid.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12))
        val hidden = P.hiddenFromLauncher(this)
        folder.apps.forEachIndexed { index, app ->
            if (app.pkg in hidden) return@forEachIndexed
            val cell = buildCell(app, Loc("folder", slot = index, folder = folder),
                iconDp = 56, labelSize = 12f, showLabel = true, bigButton = false)
            // Tapping launches; the folder dialog closes first.
            cell.setOnClickListener {
                folderDialog?.dismiss()
                Extras.checkAppLock(this, app.pkg) { Apps.launch(this, app) }
            }
            cell.setOnLongClickListener {
                folderDialog?.dismiss()
                showItemMenu(app, Loc("folder", slot = index, folder = folder))
                true
            }
            val params = GridLayout.LayoutParams()
            params.width = Ui.dp(this, 84)
            params.height = Ui.dp(this, 104)
            cell.layoutParams = params
            grid.addView(cell)
        }
        if (grid.childCount == 0) {
            grid.addView(Ui.label(this, "This folder is empty.", 15f, Ui.text(this)))
        }
        scroll.addView(grid)
        holder.addView(scroll)
        folderDialog = AlertDialog.Builder(this)
            .setTitle(folder.folderName.ifEmpty { "Folder" })
            .setView(holder)
            .setPositiveButton("Add apps") { _, _ ->
                pickApps("Add to folder") { picked ->
                    folder.apps.addAll(picked)
                    saveLayout(); rebuild()
                }
            }
            .setNeutralButton("Rename") { _, _ ->
                Ui.input(this, "Folder name", "Folder name",
                    folder.folderName) { name ->
                    if (name.isNotEmpty()) folder.folderName = name
                    saveLayout(); rebuild()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    // ----- menus -----
    private fun showItemMenu(item: Item, loc: Loc) {
        val title = if (item.type == "folder") {
            item.folderName.ifEmpty { "Folder" }
        } else Apps.displayLabel(this, item)
        val options = mutableListOf<Pair<String, () -> Unit>>()
        if (item.type == "folder") {
            options.add("Open folder" to { showFolder(item, loc) })
            options.add("Rename folder" to {
                Ui.input(this, "Folder name", "Folder name", item.folderName) { name ->
                    if (name.isNotEmpty()) item.folderName = name
                    saveLayout(); rebuild()
                }
            })
            options.add("Add apps to folder" to {
                pickApps("Add to folder") { picked ->
                    item.apps.addAll(picked); saveLayout(); rebuild()
                }
            })
        } else {
            options.add("Open" to { onItemClick(item, loc) })
            if (!item.pkg.startsWith("special:")) {
                options.add("App info" to { Apps.openAppInfo(this, item.pkg) })
                options.add("Uninstall" to { Apps.uninstall(this, item.pkg) })
            }
            if (false) options.add("Rename" to {
                Ui.input(this, "Rename", "New name", title) { name ->
                    if (name.isEmpty()) P.mapPut(this, "renames", item.pkg, null)
                    else P.mapPut(this, "renames", item.pkg, name)
                    rebuild()
                }
            })
            if (false) options.add("Change icon from gallery" to {
                pendingIconPkg = item.pkg
                pickImage(REQ_CUSTOM_ICON)
            })
            if (P.map(this, "customIcons").containsKey(item.pkg)) {
                options.add("Reset icon" to {
                    P.mapPut(this, "customIcons", item.pkg, null)
                    Apps.invalidate(); rebuild()
                })
            }
            if (false) options.add("Icon size for this app" to {
                val current = P.map(this, "iconScales")[item.pkg]?.toIntOrNull() ?: 100
                Ui.slider(this, "Icon size", 50, 160, current, "%") { value ->
                    P.mapPut(this, "iconScales", item.pkg, value.toString())
                    rebuild()
                }
            })
            if (false) options.add("Swipe-up secondary app" to {
                pickApp("Secondary app for $title") { picked ->
                    P.mapPut(this, "secondaryApps", item.pkg, picked.pkg)
                    Ui.toast(this, "Swipe up on $title to open ${picked.label}")
                }
            })
            if (P.map(this, "secondaryApps").containsKey(item.pkg)) {
                options.add("Clear secondary app" to {
                    P.mapPut(this, "secondaryApps", item.pkg, null)
                })
            }
            if (false) options.add("Add to dock" to {
                addToDock(item)
            })
            if (false) options.add("Add to home screen" to {
                addToHome(item)
            })
            if (loc.kind == "qin") options.add("Change this button" to {
                pickApp("Choose button app") { picked ->
                    setItemAt(loc, picked.toItem()); saveLayout(); rebuild()
                }
            })
            if (!item.pkg.startsWith("special:")) {
                val hidden = P.hidden(this)
                if (hidden.contains(item.pkg)) {
                    options.add("Unhide app" to {
                        hidden.remove(item.pkg); P.saveHidden(this, hidden); rebuild()
                    })
                } else {
                    options.add("Hide app" to {
                        hidden.add(item.pkg); P.saveHidden(this, hidden)
                        Ui.toast(this, "$title is hidden from the app drawer")
                        rebuild()
                    })
                }
            }
        }
        if (loc.kind != "qin") {
            options.add("Remove from home screen" to {
                setItemAt(loc, null); cleanupEmptyFolders(); saveLayout(); rebuild()
            })
        }
        Ui.choose(this, title, options.map { it.first }) { which ->
            options[which].second()
        }
    }

    private fun showEmptyMenu() {
        val options = mutableListOf<Pair<String, () -> Unit>>()
        if (false) options.add("Add apps" to {
            pickApps("Add to home screen") { picked ->
                for (item in picked) addToHome(item, silent = true)
                rebuild()
            }
        })
        if (false) options.add("Add folder" to {
            pickApps("Apps for the new folder") { picked ->
                if (picked.isNotEmpty()) {
                    Ui.input(this, "Folder name", "Folder name", "Folder") { name ->
                        addToHome(Item(type = "folder",
                            folderName = name.ifEmpty { "Folder" },
                            apps = picked.toMutableList()))
                    }
                }
            }
        })
        if (false) options.add("Widgets" to { pickWidget() }); options.add("Hidden space" to { Extras.openHidden(this, "hidden") }); options.add("Extra apps panel" to { Extras.openHidden(this, "extra") }); if (false) options.add("Quick settings panel" to { Extras.openQuickPanel(this) }); if (false) options.add("Create disguised folder" to { Extras.createDisguisedFolder(this) { rebuild() } }); if (false) options.add("Smart folder" to { Extras.createSmartFolder(this) { rebuild() } }); if (false) options.add("Switch profile" to { Extras.switchProfile(this) { } })
        options.add("Wallpaper and background" to { showWallpaperMenu() })
        if (false) options.add("Layout presets" to { showPresetPicker() })
        options.add("Launcher settings" to { openSettings(null) })
        if (false) options.add("Add page" to {
            // Qin pages are full of real apps, never empty; normalizePages(); saveLayout()
            goToPage(totalPages() - 1)
        })
        if (false) {
            options.add("Remove this page" to {
                Ui.confirm(this, "Remove page",
                    "Remove this home screen page and its icons? Apps are not uninstalled.",
                    "Remove") {
                    pages.removeAt(gridIndex(currentPage))
                    if (currentPage >= totalPages()) currentPage = totalPages() - 1
                    saveLayout(); rebuild()
                }
            })
            options.add("Grid size for this page" to {
                val (cols, rows) = pageGrid(gridIndex(currentPage))
                Ui.slider(this, "Columns on this page", 1, 8, cols, "") { newCols ->
                    Ui.slider(this, "Rows on this page", 1, 10, rows, "") { newRows ->
                        P.mapPut(this, "pageGrids", gridIndex(currentPage).toString(),
                            "${newCols}x$newRows")
                        normalizePages(); saveLayout(); rebuild()
                    }
                }
            })
        }
        if (!Apps.isDefaultLauncher(this)) {
            options.add("Set as default launcher" to {
                Apps.requestDefaultLauncher(this)
            })
        }
        options.add("All apps" to { openDrawer(false) })
        options.add("Check for updates" to { Updater.check(this, manual = true) })
        Ui.choose(this, "Home screen", options.map { it.first }) { which ->
            options[which].second()
        }
    }

    private fun showWallpaperMenu() {
        val options = listOf(
            "Choose from gallery", "System wallpaper picker",
            "Dark blue gradient", "Dark gradient", "Purple gradient",
            "Sunset gradient", "Black", "White", "Blue",
            "Dim background")
        Ui.choose(this, "Wallpaper and background", options) { which ->
            when (which) {
                0 -> pickImage(REQ_WALLPAPER)
                1 -> {
                    try {
                        startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
                    } catch (e: Exception) {
                        Ui.toast(this, "No wallpaper picker on this phone")
                    }
                    P.setS(this, "bgStyle", "wallpaper")
                }
                2 -> setBackground("gradient_blue")
                3 -> setBackground("gradient_dark")
                4 -> setBackground("gradient_purple")
                5 -> setBackground("gradient_sunset")
                6 -> setBackground("color_black")
                7 -> setBackground("color_white")
                8 -> setBackground("color_blue")
                9 -> Ui.slider(this, "Dim background", 0, 80,
                    P.i(this, "bgDim"), "%") { value ->
                    P.setI(this, "bgDim", value); rebuild()
                }
            }
        }
    }

    private fun setBackground(style: String) {
        P.setS(this, "bgStyle", style)
        rebuild()
    }

    private fun showPresetPicker() {
        Ui.choose(this, "Layout presets",
            listOf("Qin")) { which ->
            applyPreset(Presets.ALL[which])
        }
    }

    private fun applyPreset(preset: Preset) {
        Presets.apply(this, preset)
        if (preset.name == "Qin") { P.setB(this, "qinFilledV101", false); loadLayout(); fillQinPagesIfNeeded()
            // Qin pages are full of real apps, never empty
        }
        normalizePages()
        saveLayout()
        currentPage = 0
        rebuild()
        Ui.toast(this, "${preset.name} layout applied. Everything can still be changed in settings.")
    }

    private fun pickImage(requestCode: Int) {
        try {
            val intent = Intent(Intent.ACTION_GET_CONTENT)
            intent.type = "image/*"
            startActivityForResult(intent, requestCode)
        } catch (e: Exception) {
            Ui.toast(this, "No gallery app found")
        }
    }

    // ----- pickers and adding -----
    private fun pickApp(title: String, onPick: (AppInfo) -> Unit) {
        val apps = Apps.load(this)
        Ui.choose(this, title, apps.map { it.label }) { which -> onPick(apps[which]) }
    }

    private fun pickApps(title: String, onPick: (List<Item>) -> Unit) {
        val apps = Apps.load(this)
        val checked = BooleanArray(apps.size)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMultiChoiceItems(apps.map { it.label }.toTypedArray(), checked) {
                _, which, isChecked -> checked[which] = isChecked
            }
            .setPositiveButton("Add") { _, _ ->
                onPick(apps.filterIndexed { index, _ -> checked[index] }
                    .map { it.toItem() })
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addToHome(item: Item, silent: Boolean = false) {
        normalizePages()
        for (page in pages) {
            val empty = page.indexOfFirst { it == null }
            if (empty >= 0) {
                page[empty] = item
                saveLayout()
                if (!silent) { Ui.toast(this, "Added to home screen"); rebuild() }
                return
            }
        }
        val newPage = mutableListOf<Item?>(item)
        pages.add(newPage)
        normalizePages()
        saveLayout()
        if (!silent) { Ui.toast(this, "Added on a new page"); rebuild() }
    }

    private fun addToDock(item: Item) {
        val count = P.i(this, "dockCount").coerceIn(1, 7)
        if (dock.size >= count) {
            Ui.toast(this, "The dock is full. Remove an app from it first, or make the dock bigger in settings.")
            return
        }
        dock.add(item)
        saveLayout()
        Ui.toast(this, "Added to dock")
        rebuild()
    }

    // ----- first run -----
    private fun showFirstRun() {
        AlertDialog.Builder(this)
            .setTitle("Welcome to My Launcher")
            .setMessage(
                "A fast, fully customizable home screen for touch phones and " +
                    "keypad phones. No ads, no tracking, no account.\n\n" +
                    "First, choose a layout. You can change everything later: " +
                    "long-press the home screen, or open Launcher Settings.")
            .setPositiveButton("Start") { _, _ ->
                Ui.choose(this, "Layout presets",
                    listOf("Qin")) { which ->
                    applyPreset(Presets.ALL[which])
                    promptDefaultLauncher()
                }
            }
            .setNegativeButton("Later") { _, _ -> promptDefaultLauncher() }
            .setCancelable(false)
            .show()
    }

    private fun promptDefaultLauncher() {
        if (Apps.isDefaultLauncher(this)) return
        AlertDialog.Builder(this)
            .setTitle("Make My Launcher your home screen")
            .setMessage(
                "Tap Set as default, then choose My Launcher. After that, " +
                    "pressing Home always brings you here. You can change it " +
                    "back any time in Android Settings > Apps > Default apps > Home app.")
            .setPositiveButton("Set as default") { _, _ ->
                Apps.requestDefaultLauncher(this)
            }
            .setNegativeButton("Later", null)
            .show()
    }

    // ----- gestures and keys -----
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var lastTapTime = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f; private var pageDragging = false; private var pageDragDx = 0f; private var edgePill: View? = null; private var suppressClickUntil = 0L

    // Per-rebuild caches so building a page does not re-read and re-parse the
    // same SharedPreferences values for every cell on slow hardware.
    private var hiddenCache: Set<String>? = null
    private var iconScalesCache: Map<String, String>? = null
    private fun hiddenSet(): Set<String> =
        hiddenCache ?: P.hiddenFromLauncher(this).also { hiddenCache = it }
    private fun iconScales(): Map<String, String> =
        iconScalesCache ?: P.map(this, "iconScales").also { iconScalesCache = it }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean { if (event.actionMasked == MotionEvent.ACTION_MOVE) { val mdx = event.rawX - downX; val mdy = event.rawY - downY; val sw = resources.displayMetrics.widthPixels; if (P.b(this, "edgeBack") && downX < Ui.dp(this, 36) && mdx > 0) showEdgePill(true, mdx / Ui.dp(this, 90).toFloat(), event.rawY); if (P.b(this, "edgeBack") && downX > sw - Ui.dp(this, 36) && mdx < 0) showEdgePill(false, -mdx / Ui.dp(this, 90).toFloat(), event.rawY); if (!dragActive && abs(mdx) > Ui.dp(this, 14) && abs(mdx) > abs(mdy) * 1.2f && ::pageContainer.isInitialized) { pageDragging = true; var resisted = mdx; if ((currentPage <= 0 && mdx > 0) || (currentPage >= totalPages() - 1 && mdx < 0)) resisted = mdx * 0.35f; pageDragDx = resisted; pageContainer.translationX = resisted; val progress = (abs(resisted) / pageContainer.width.coerceAtLeast(1)).coerceIn(0f, 1f); pageContainer.alpha = 1f } }; if (event.actionMasked == MotionEvent.ACTION_CANCEL) { hideEdgePill(); if (::pageContainer.isInitialized) pageContainer.animate().translationX(0f).alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start(); pageDragging = false; pageDragDx = 0f };
        if (Extras.onHomeTouch(this, event)) {
            resetPageDrag()
            return true
        }
        scaleDetector?.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX; downY = event.rawY
                downTime = System.currentTimeMillis()
            }
            MotionEvent.ACTION_UP -> {
                val now = System.currentTimeMillis()
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                val duration = now - downTime
                val threshold = Ui.dp(this, 48).toFloat()
                val screenWidth = resources.displayMetrics.widthPixels
                val screenHeight = resources.displayMetrics.heightPixels
                val fromBottomEdge = downY > screenHeight - Ui.dp(this, 36)
                val fromLeftEdge = downX < Ui.dp(this, 36)
                val fromRightEdge = downX > screenWidth - Ui.dp(this, 28)
                hideEdgePill(); if (pageDragging && abs(dx) < Ui.dp(this, 48) && ::pageContainer.isInitialized) { pageContainer.animate().translationX(0f).alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(android.view.animation.DecelerateInterpolator()).start(); pageDragging = false; pageDragDx = 0f }; if (pageDragging) suppressClickUntil = now + 350; val secondaryRecent = now - secondaryLaunchedAt < 400
                if (!dragActive && !secondaryRecent && duration < 1500) {
                    when {
                        // Edge swipe = Back, where the launcher controls it.
                        P.b(this, "edgeBack") && fromLeftEdge && dx > threshold &&
                            abs(dx) > abs(dy) * 1.4f -> goBack()
                        P.b(this, "edgeBack") && fromRightEdge && dx < -threshold &&
                            abs(dx) > abs(dy) * 1.4f -> goBack()
                        // Swipe up from the very bottom: home / drawer.
                        fromBottomEdge && dy < -threshold &&
                            abs(dy) > abs(dx) * 1.3f ->
                            doGestureAction(P.s(this, "gBottomUp"), "gBottomUp")
                        dy < -threshold && abs(dy) > abs(dx) * 1.3f ->
                            doGestureAction(P.s(this, "gSwipeUp"), "gSwipeUp")
                        dy > threshold && abs(dy) > abs(dx) * 1.3f ->
                            doGestureAction(P.s(this, "gSwipeDown"), "gSwipeDown")
                        dx < -threshold && abs(dx) > abs(dy) * 1.4f -> {
                            if (P.s(this, "gSwipeLeft") == "page") {
                                if (currentPage < totalPages() - 1) {
                                    val offset = if (pageDragging && ::pageContainer.isInitialized)
                                        pageContainer.width.toFloat() + pageDragDx else null
                                    pageDragging = false; pageDragDx = 0f
                                    goToPage(currentPage + 1, fromOffsetPx = offset)
                                }
                            } else doGestureAction(P.s(this, "gSwipeLeft"), "gSwipeLeft")
                        }
                        dx > threshold && abs(dx) > abs(dy) * 1.4f -> {
                            if (P.s(this, "gSwipeRight") == "page") {
                                if (currentPage > 0) {
                                    val offset = if (pageDragging && ::pageContainer.isInitialized)
                                        -pageContainer.width.toFloat() + pageDragDx else null
                                    pageDragging = false; pageDragDx = 0f
                                    goToPage(currentPage - 1, fromOffsetPx = offset)
                                }
                            } else doGestureAction(P.s(this, "gSwipeRight"), "gSwipeRight")
                        }
                        abs(dx) < Ui.dp(this, 24) && abs(dy) < Ui.dp(this, 24) -> {
                            // Double-tap on the home screen.
                            if (now - lastTapTime < 320 &&
                                abs(event.rawX - lastTapX) < Ui.dp(this, 60) &&
                                abs(event.rawY - lastTapY) < Ui.dp(this, 60)) {
                                lastTapTime = 0L
                                doGestureAction(P.s(this, "gDoubleTap"), "gDoubleTap")
                            } else {
                                lastTapTime = now
                                lastTapX = event.rawX
                                lastTapY = event.rawY
                            }
                        }
                    }
                }
                if (pageDragging) resetPageDrag()
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun resetPageDrag() {
        hideEdgePill()
        if (pageDragging && ::pageContainer.isInitialized) {
            pageContainer.animate().translationX(0f).alpha(1f).setDuration(180).start()
        }
        pageDragging = false
        pageDragDx = 0f
    }

    private fun goBack() {
        when {
            folderDialog?.isShowing == true -> folderDialog?.dismiss()
            currentPage != 0 -> goToPage(0)
            else -> Ui.toast(this, "You are already on the first page")
        }
    }

    fun doGestureAction(action: String, gestureKey: String) { if (Extras.handleGesture(this, action, gestureKey)) return
        when (action) {
            "none", "page" -> { }
            "drawer" -> openDrawer(false)
            "search" -> openDrawer(focusSearch = true)
            "notifications" -> expandNotifications()
            "lock" -> lockScreen()
            "flashlight" -> Apps.toggleTorch(this)
            "camera" -> Apps.launchPkg(this, "special:camera")
            "settings" -> openSettings(null)
            "home" -> goToPage(0)
            "recents" -> {
                val service = LockAccessibilityService.instance
                if (service != null) {
                    service.performGlobalAction(
                        android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS)
                } else {
                    Ui.toast(this, "Recents needs the My Launcher accessibility service. Turn it on in Launcher Settings > Gestures.")
                }
            }
            "app" -> {
                val pkg = P.map(this, "gestureApps")[gestureKey]
                if (pkg.isNullOrEmpty()) {
                    Ui.toast(this, "Choose an app for this gesture in Launcher Settings > Gestures")
                } else Apps.launchPkg(this, pkg)
            }
        }
    }

    private fun expandNotifications() {
        try {
            val statusBar = getSystemService("statusbar")
            val method = statusBar.javaClass.getMethod("expandNotificationsPanel")
            method.invoke(statusBar)
        } catch (e: Exception) {
            Ui.toast(this, "Swipe down from the very top of the screen for notifications")
        }
    }

    fun lockScreen() {
        if (LockAccessibilityService.lockNow()) return
        AlertDialog.Builder(this)
            .setTitle("Lock screen")
            .setMessage(
                "Android only lets an app lock the screen through an " +
                    "accessibility service that you turn on yourself. " +
                    "\"My Launcher lock screen\" reads nothing - it only locks " +
                    "when you use this gesture.\n\n" +
                    "Tap Open Settings, choose Installed apps, then " +
                    "My Launcher lock screen, and turn it on.")
            .setPositiveButton("Open Settings") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (e: Exception) { /* ignore */ }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun openDrawer(focusSearch: Boolean) {
        val intent = Intent(this, DrawerActivity::class.java)
        intent.putExtra("focusSearch", focusSearch)
        startActivity(intent)
        when (P.s(this, "drawerAnim")) {
            "fade" -> overridePendingTransition(
                android.R.anim.fade_in, android.R.anim.fade_out)
            "none" -> overridePendingTransition(0, 0)
            else -> overridePendingTransition(
                android.R.anim.slide_in_left, android.R.anim.fade_out)
        }
    }

    fun openSettings(section: String?) {
        val intent = Intent(this, SettingsActivity::class.java)
        if (section != null) intent.putExtra("section", section)
        startActivity(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val focused = currentFocus
            val loc = focused?.tag as? Loc
            when (event.keyCode) {
                KeyEvent.KEYCODE_MENU -> {
                    val item = loc?.let { getItemAt(it) }?.takeUnless { it.pkg in P.hiddenFromLauncher(this) }
                    if (item != null && loc != null) {
                        showItemMenu(item, loc); return true
                    }
                    showEmptyMenu(); return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (loc != null && loc.kind == "home" && currentPage > 0) {
                        val (cols, _) = pageGrid(loc.page)
                        val rowStart = loc.slot / cols * cols
                        val hidden = P.hiddenFromLauncher(this)
                        if ((rowStart until loc.slot).none { slot ->
                            pages.getOrNull(loc.page)?.getOrNull(slot)?.let { it.pkg !in hidden } == true
                        }) {
                            goToPage(currentPage - 1); return true
                        }
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val atPageEdge = when (loc?.kind) {
                        "qin" -> loc.slot == qinButtons.lastIndex
                        "home" -> {
                            val (cols, _) = pageGrid(loc.page)
                            val rowEnd = (loc.slot / cols + 1) * cols
                            val hidden = P.hiddenFromLauncher(this)
                            (loc.slot + 1 until rowEnd).none { slot ->
                                pages.getOrNull(loc.page)?.getOrNull(slot)?.let { it.pkg !in hidden } == true
                            }
                        }
                        else -> false
                    }
                    if (atPageEdge && currentPage < totalPages() - 1) {
                        goToPage(currentPage + 1); return true
                    }
                }
                in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> {
                    if (P.b(this, "numberKeys")) {
                        val number = event.keyCode - KeyEvent.KEYCODE_1
                        val qin = isQinPage(currentPage)
                        val page = gridIndex(currentPage)
                        val item = if (qin) qinButtons.getOrNull(number)
                            else pages.getOrNull(page)?.getOrNull(number)
                        if (item != null && item.pkg !in P.hiddenFromLauncher(this)) {
                            onItemClick(item, Loc(if (qin) "qin" else "home", page, number))
                            return true
                        }
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ----- activity results -----
    @Deprecated("Activity results for widgets and image picks")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_BIND_WIDGET -> {
                val id = pendingWidgetId
                if (resultCode == RESULT_OK && id >= 0) {
                    val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)
                    configureOrFinishWidget(id, info)
                } else if (id >= 0) {
                    try { widgetHost.deleteAppWidgetId(id) } catch (e: Exception) { }
                    pendingWidgetId = -1
                    Ui.toast(this, "Widget was not added")
                }
            }
            REQ_CONFIGURE_WIDGET -> {
                val id = pendingWidgetId
                if (resultCode == RESULT_OK && id >= 0) finishAddWidget(id)
                else if (id >= 0) {
                    try { widgetHost.deleteAppWidgetId(id) } catch (e: Exception) { }
                    pendingWidgetId = -1
                }
            }
            REQ_CUSTOM_ICON -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null && pendingIconPkg.isNotEmpty()) {
                    Thread {
                        val bmp = decodeImage(uri, 256)
                        runOnUiThread {
                            if (bmp != null) {
                                val path = Apps.saveCustomIcon(this, pendingIconPkg, bmp)
                                if (path != null) {
                                    P.mapPut(this, "customIcons", pendingIconPkg, path)
                                    Ui.toast(this, "Icon changed")
                                }
                            } else Ui.toast(this, "Could not read that image")
                            rebuild()
                        }
                    }.start()
                }
            }
            REQ_WALLPAPER -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) {
                    Thread {
                        var ok = false
                        try {
                            contentResolver.openInputStream(uri)?.use { input ->
                                WallpaperManager.getInstance(this).setStream(input)
                                ok = true
                            }
                        } catch (e: Exception) { ok = false }
                        runOnUiThread {
                            if (ok) {
                                P.setS(this, "bgStyle", "wallpaper")
                                Ui.toast(this, "Wallpaper set")
                            } else Ui.toast(this, "Could not set that wallpaper")
                            rebuild()
                        }
                    }.start()
                }
            }
        }
    }

    private fun decodeImage(uri: Uri, maxSize: Int): Bitmap? {
        return try {
            val raw = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            } ?: return null
            val scale = maxSize.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1)
            if (scale >= 1f) raw else Bitmap.createScaledBitmap(
                raw, (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1), true)
        } catch (e: Exception) { null }
    }
}
