package com.mylauncher.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.math.abs

/** One drawer row: an app, a launcher setting, or a contact. */
sealed class DrawerRow {
    data class App(val info: AppInfo) : DrawerRow()
    data class Setting(val title: String, val section: String) : DrawerRow()
    data class Contact(val name: String, val number: String) : DrawerRow()
    data class FileRow(val name: String, val uri: String, val mime: String) : DrawerRow(); object AllowContacts : DrawerRow()
}

/**
 * The app drawer: all apps alphabetically, search (apps, contacts and
 * launcher settings), All / Frequent / New tabs, grid or list, letter
 * fast-scroll, recent and frequent rows, and full D-pad navigation.
 */
class DrawerActivity : Activity() {
    private lateinit var searchBox: EditText
    private lateinit var listHolder: FrameLayout
    private lateinit var rowsHolder: LinearLayout
    private var rows: List<DrawerRow> = emptyList()
    private var currentTab = "all"
    private var adapter: DrawerAdapter? = null
    private var listView: AbsListView? = null

    private val settingEntries = listOf(
        "Layout presets" to "presets", "Home screen grid" to "home",
        "Icon size" to "home", "Clock and date" to "home",
        "Hebrew date" to "home", "Dock" to "dock",
        "App drawer" to "drawer", "Hide apps" to "drawer",
        "Gestures" to "gestures", "Double-tap to lock" to "gestures",
        "Theme and colors" to "appearance", "Icon shape" to "appearance",
        "Icon packs" to "appearance", "Wallpaper" to "appearance",
        "Notification badges" to "badges", "Backup and restore" to "backup",
        "Check for updates" to "about", "Set as default launcher" to "about"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); window.statusBarColor = Ui.surface(this); window.navigationBarColor = Ui.surface(this)
        currentTab = "all"
        buildUi()
        Thread {
            Apps.load(this)
            runOnUiThread { if (!isFinishing) refresh() }
        }.start()
        refresh()
        if (intent.getBooleanExtra("focusSearch", false)) {
            searchBox.requestFocus()
            window.setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::searchBox.isInitialized) refresh()
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.background = Ui.panelBackground(this)
        val topPad = statusBarHeight() + Ui.dp(this, 10)
        root.setPadding(Ui.dp(this, 14), topPad, Ui.dp(this, 14), Ui.dp(this, 10))

        val titleRow = LinearLayout(this)
        titleRow.orientation = LinearLayout.HORIZONTAL
        titleRow.gravity = Gravity.CENTER_VERTICAL
        val title = Ui.label(this, "All apps", 24f, Ui.text(this), bold = true)
        titleRow.addView(title, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val settingsButton = Ui.label(this, "Settings", 14f, Ui.accent(this), bold = true)
        settingsButton.isFocusable = true
        settingsButton.isClickable = true
        settingsButton.background = Ui.focusableBg(this)
        settingsButton.setPadding(Ui.dp(this, 10), Ui.dp(this, 6),
            Ui.dp(this, 10), Ui.dp(this, 6))
        settingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        titleRow.addView(settingsButton)
        root.addView(titleRow)

        searchBox = EditText(this)
        searchBox.hint = "Search apps"
        searchBox.setSingleLine(true)
        searchBox.textSize = 17f * Ui.textScale(this)
        searchBox.setTextColor(Ui.text(this))
        searchBox.setHintTextColor(Ui.subText(this))
        searchBox.background = Ui.rounded(Ui.card(this), 24f, this)
        searchBox.setPadding(Ui.dp(this, 18), Ui.dp(this, 12),
            Ui.dp(this, 18), Ui.dp(this, 12))
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        val searchParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        searchParams.setMargins(0, Ui.dp(this, 10), 0, Ui.dp(this, 10))
        root.addView(searchBox, searchParams)

        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        for ((key, label) in listOf("all" to "All", "frequent" to "Frequent",
            "new" to "New")) {
            val tab = Ui.label(this, label, 15f,
                if (key == currentTab) Color.WHITE else Ui.text(this), bold = true)
            tab.gravity = Gravity.CENTER
            tab.isFocusable = true
            tab.isClickable = true
            tab.background = Ui.focusableBg(this,
                if (key == currentTab) Ui.accent(this) else Ui.card(this), 20f)
            tab.setPadding(Ui.dp(this, 16), Ui.dp(this, 8),
                Ui.dp(this, 16), Ui.dp(this, 8))
            tab.setOnClickListener {
                currentTab = key
                P.setS(this, "drawerTab", key)
                buildUi()
                refresh()
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            params.setMargins(0, 0, Ui.dp(this, 8), 0)
            tabs.addView(tab, params)
        }
        root.addView(tabs)

        rowsHolder = LinearLayout(this)
        rowsHolder.orientation = LinearLayout.VERTICAL
        root.addView(rowsHolder)

        val contentRow = LinearLayout(this)
        contentRow.orientation = LinearLayout.HORIZONTAL
        listHolder = FrameLayout(this)
        contentRow.addView(listHolder, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        contentRow.addView(buildLetterBar())
        root.addView(contentRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else Ui.dp(this, 24)
    }

    private fun buildLetterBar(): View {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.VERTICAL
        bar.gravity = Gravity.CENTER_HORIZONTAL
        for (letter in 'A'..'Z') {
            val view = Ui.label(this, letter.toString(), 11f, Ui.subText(this), bold = true)
            view.gravity = Gravity.CENTER
            view.isFocusable = true
            view.isClickable = true
            view.background = Ui.focusableBg(this, Color.TRANSPARENT, 8f)
            view.setPadding(Ui.dp(this, 6), Ui.dp(this, 1), Ui.dp(this, 6), Ui.dp(this, 1))
            view.setOnClickListener { scrollToLetter(letter) }
            bar.addView(view)
        }
        return bar
    }

    private fun scrollToLetter(letter: Char) {
        val index = rows.indexOfFirst { row ->
            row is DrawerRow.App &&
                row.info.label.firstOrNull()?.uppercaseChar() == letter
        }
        if (index >= 0) {
            listView?.setSelection(index)
            listView?.requestFocus()
        }
    }

    private fun visibleApps(): List<AppInfo> {
        val hidden = P.hidden(this)
        val all = Apps.load(this).filter { !hidden.contains(it.pkg) }
        return when (currentTab) {
            "frequent" -> {
                val counts = P.map(this, "launchCounts")
                all.sortedWith(compareByDescending<AppInfo> {
                    counts[it.pkg]?.toIntOrNull() ?: 0
                }.thenBy { it.label.lowercase() })
            }
            "new" -> all.sortedByDescending { it.firstInstall }
            else -> all
        }
    }

    private fun refresh() {
        if (!::searchBox.isInitialized) return
        val query = searchBox.text.toString().trim().lowercase()
        val newRows = mutableListOf<DrawerRow>()
        if (query.isEmpty()) {
            for (app in visibleApps()) newRows.add(DrawerRow.App(app))
        } else {
            if (P.b(this, "searchApps")) {
                for (app in visibleApps()) {
                    val renamed = P.map(this, "renames")[app.pkg] ?: ""
                    if (app.label.lowercase().contains(query) ||
                        app.pkg.lowercase().contains(query) ||
                        renamed.lowercase().contains(query)) {
                        newRows.add(DrawerRow.App(app))
                    }
                }
            }
            if (P.b(this, "searchSettings")) {
                for ((title, section) in settingEntries) {
                    if (title.lowercase().contains(query)) {
                        newRows.add(DrawerRow.Setting(title, section))
                    }
                }
            }
            if (P.b(this, "searchFiles")) { val hasFileAccess = checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED || (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED); if (!hasFileAccess) newRows.add(DrawerRow.FileRow("Allow file search", "", "")) else try { val filesUri = android.provider.MediaStore.Files.getContentUri("external"); val cursor = contentResolver.query(filesUri, arrayOf(android.provider.MediaStore.Files.FileColumns._ID, android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME, android.provider.MediaStore.Files.FileColumns.MIME_TYPE), android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME + " LIKE ?", arrayOf("%$query%"), android.provider.MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC"); cursor?.use { var count = 0; while (it.moveToNext() && count < 8) { val name = it.getString(1) ?: continue; val mime = it.getString(2) ?: "*/*"; newRows.add(DrawerRow.FileRow(name, Uri.withAppendedPath(filesUri, it.getLong(0).toString()).toString(), mime)); count++ } } } catch (e: Exception) { } }; if (P.b(this, "searchContacts")) {
                if (hasContactsPermission()) {
                    for ((name, number) in searchContacts(query)) {
                        newRows.add(DrawerRow.Contact(name, number))
                    }
                } else {
                    newRows.add(DrawerRow.AllowContacts)
                }
            }
        }
        rows = newRows
        buildRows()
        buildList()
    }

    private fun buildRows() {
        rowsHolder.removeAllViews()
        val query = searchBox.text.toString().trim()
        if (query.isNotEmpty()) return
        if (P.b(this, "recentRow")) {
            val recents = P.recents(this).mapNotNull { Apps.byPkg(this, it) }
            if (recents.isNotEmpty()) rowsHolder.addView(appRow("Recent", recents))
        }
        if (P.b(this, "frequentRow")) {
            val counts = P.map(this, "launchCounts")
            val frequent = Apps.load(this)
                .filter { (counts[it.pkg]?.toIntOrNull() ?: 0) > 0 }
                .sortedByDescending { counts[it.pkg]?.toIntOrNull() ?: 0 }
                .take(10)
            if (frequent.isNotEmpty()) rowsHolder.addView(appRow("Frequent", frequent))
        }
    }

    private fun appRow(title: String, apps: List<AppInfo>): View {
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        holder.setPadding(0, Ui.dp(this, 8), 0, 0)
        holder.addView(Ui.label(this, title, 14f, Ui.subText(this), bold = true))
        val scroll = HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for (app in apps) {
            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            cell.gravity = Gravity.CENTER
            cell.isFocusable = true
            cell.isClickable = true
            cell.background = Ui.focusableBg(this)
            cell.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6))
            val icon = IconView(this)
            icon.shape = P.s(this, "iconShape")
            icon.accentColor = Ui.accent(this)
            icon.badgeStyle = P.s(this, "badgeStyle")
            icon.setIcon(Apps.icon(this, app.pkg, app.cls, Ui.dp(this, 48)))
            icon.badgeCount = BadgeListenerService.counts[app.pkg] ?: 0
            cell.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)))
            val label = Ui.label(this, Apps.displayLabel(this, app.toItem()),
                11f, Ui.text(this))
            label.gravity = Gravity.CENTER
            label.maxLines = 1
            label.ellipsize = android.text.TextUtils.TruncateAt.END
            cell.addView(label, LinearLayout.LayoutParams(Ui.dp(this, 72),
                LinearLayout.LayoutParams.WRAP_CONTENT))
            cell.setOnClickListener { launchAndFinish(app) }
            cell.setOnLongClickListener { showAppMenu(app); true }
            row.addView(cell)
        }
        scroll.addView(row)
        holder.addView(scroll)
        return holder
    }

    private fun buildList() {
        listHolder.removeAllViews()
        val listStyle = P.s(this, "drawerStyle") == "list"
        val newAdapter = DrawerAdapter(listStyle)
        adapter = newAdapter
        val view: AbsListView = if (listStyle) {
            ListView(this).apply {
                divider = null
                dividerHeight = 0
            }
        } else {
            GridView(this).apply {
                numColumns = P.i(this@DrawerActivity, "drawerCols").coerceIn(1, 8)
                horizontalSpacing = Ui.dp(this@DrawerActivity, 4)
                verticalSpacing = Ui.dp(this@DrawerActivity, 8)
            }
        }
        view.adapter = newAdapter
        view.selector = Ui.focusableBg(this)
        view.isFastScrollEnabled = true
        view.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10))
        view.clipToPadding = false
        view.setOnItemClickListener { _, _, position, _ -> onRowClick(rows[position]) }
        view.setOnItemLongClickListener { _, _, position, _ ->
            val row = rows.getOrNull(position)
            if (row is DrawerRow.App) { showAppMenu(row.info); true } else false
        }
        listView = view
        listHolder.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        searchBox.nextFocusDownId = view.id
    }

    private inner class DrawerAdapter(private val listStyle: Boolean) : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = rows[position]
            return when (row) {
                is DrawerRow.App -> appCell(row.info)
                is DrawerRow.Setting -> textCell("Setting: ${row.title}", "Launcher Settings")
                is DrawerRow.Contact -> textCell(row.name, row.number)
                is DrawerRow.FileRow -> textCell(row.name, "File"); DrawerRow.AllowContacts -> textCell("Allow contacts search",
                    "Tap to allow My Launcher to search your contacts")
            }
        }

        private fun appCell(app: AppInfo): View {
            val iconDp = if (listStyle) 44 else P.i(this@DrawerActivity, "iconSize").coerceIn(36, 52)
            val cell = LinearLayout(this@DrawerActivity)
            cell.orientation = if (listStyle) LinearLayout.HORIZONTAL
                else LinearLayout.VERTICAL
            cell.gravity = Gravity.CENTER_VERTICAL
            if (!listStyle) cell.gravity = Gravity.CENTER
            cell.setPadding(Ui.dp(this@DrawerActivity, 8), Ui.dp(this@DrawerActivity, 8),
                Ui.dp(this@DrawerActivity, 8), Ui.dp(this@DrawerActivity, 8))
            val icon = IconView(this@DrawerActivity)
            icon.shape = P.s(this@DrawerActivity, "iconShape")
            icon.accentColor = Ui.accent(this@DrawerActivity)
            icon.badgeStyle = P.s(this@DrawerActivity, "badgeStyle")
            icon.setIcon(Apps.icon(this@DrawerActivity, app.pkg, app.cls,
                Ui.dp(this@DrawerActivity, iconDp)))
            icon.badgeCount = BadgeListenerService.counts[app.pkg] ?: 0
            cell.addView(icon, LinearLayout.LayoutParams(
                Ui.dp(this@DrawerActivity, iconDp), Ui.dp(this@DrawerActivity, iconDp)))
            val label = Ui.label(this@DrawerActivity,
                Apps.displayLabel(this@DrawerActivity, app.toItem()),
                if (listStyle) 16f else P.i(this@DrawerActivity, "drawerTextSize").toFloat(),
                Ui.text(this@DrawerActivity))
            label.maxLines = 1
            label.ellipsize = android.text.TextUtils.TruncateAt.END
            if (!listStyle) label.gravity = Gravity.CENTER
            val params = if (listStyle) LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            else LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
            if (listStyle) params.setMargins(Ui.dp(this@DrawerActivity, 14), 0, 0, 0)
            cell.addView(label, params)
            cell.contentDescription = app.label
            return cell
        }

        private fun textCell(title: String, subtitle: String): View {
            val cell = LinearLayout(this@DrawerActivity)
            cell.orientation = LinearLayout.VERTICAL
            cell.setPadding(Ui.dp(this@DrawerActivity, 14), Ui.dp(this@DrawerActivity, 12),
                Ui.dp(this@DrawerActivity, 14), Ui.dp(this@DrawerActivity, 12))
            cell.background = Ui.rounded(Ui.card(this@DrawerActivity), 16f, this@DrawerActivity)
            cell.addView(Ui.label(this@DrawerActivity, title, 16f,
                Ui.text(this@DrawerActivity), bold = true))
            cell.addView(Ui.label(this@DrawerActivity, subtitle, 13f,
                Ui.subText(this@DrawerActivity)))
            return cell
        }
    }

    private fun onRowClick(row: DrawerRow) {
        when (row) {
            is DrawerRow.App -> launchAndFinish(row.info)
            is DrawerRow.Setting -> {
                val intent = Intent(this, SettingsActivity::class.java)
                intent.putExtra("section", row.section)
                startActivity(intent)
            }
            is DrawerRow.Contact -> {
                try {
                    startActivity(Intent(Intent.ACTION_DIAL,
                        Uri.parse("tel:${row.number}")))
                } catch (e: Exception) { /* ignore */ }
            }
            is DrawerRow.FileRow -> { if (row.uri.isEmpty()) { if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO), 2003) else requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 2003) } else try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(row.uri), row.mime.ifEmpty { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (e: Exception) { Ui.toast(this, "No app can open this file") } }; DrawerRow.AllowContacts -> requestContactsPermission()
        }
    }

    private fun launchAndFinish(app: AppInfo) { Extras.checkAppLock(this, app.pkg) { Apps.launch(this, app.toItem()); finish() } } private fun unusedLaunch(app: AppInfo) {
        Apps.launch(this, app.toItem())
        finish()
    }

    private fun showAppMenu(app: AppInfo) {
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options.add("Open" to { launchAndFinish(app) })
        options.add("Add to home screen" to { addToHome(app.toItem()) })
        options.add("Add to dock" to { addToDock(app.toItem()) })
        options.add("App info" to { Apps.openAppInfo(this, app.pkg) })
        options.add("Uninstall" to { Apps.uninstall(this, app.pkg) })
        for (shortcut in Apps.shortcuts(this, app.pkg).take(4)) {
            val label = shortcut.shortLabel?.toString() ?: "Shortcut"
            options.add("Shortcut: $label" to {
                Apps.startShortcut(this, shortcut); finish()
            })
        }
        options.add("Rename" to {
            Ui.input(this, "Rename", "New name",
                Apps.displayLabel(this, app.toItem())) { name ->
                if (name.isEmpty()) P.mapPut(this, "renames", app.pkg, null)
                else P.mapPut(this, "renames", app.pkg, name)
                refresh()
            }
        })
        options.add("Hide app" to {
            val hidden = P.hidden(this)
            hidden.add(app.pkg)
            P.saveHidden(this, hidden)
            Ui.toast(this, "${app.label} is hidden. Unhide it in Launcher Settings > App drawer.")
            refresh()
        })
        Ui.choose(this, app.label, options.map { it.first }) { which ->
            options[which].second()
        }
    }

    private fun addToHome(item: Item) {
        val pages = P.loadPages(this)
        if (pages.isEmpty()) pages.add(mutableListOf())
        val capacity = P.i(this, "cols") * P.i(this, "rows")
        for (page in pages) {
            while (page.size < capacity) page.add(null)
            val empty = page.indexOfFirst { it == null }
            if (empty >= 0) {
                page[empty] = item
                P.savePages(this, pages)
                Ui.toast(this, "Added to home screen")
                return
            }
        }
        pages.add(mutableListOf<Item?>(item))
        P.savePages(this, pages)
        Ui.toast(this, "Added on a new home screen page")
    }

    private fun addToDock(item: Item) {
        val dock = P.loadDock(this)
        val count = P.i(this, "dockCount").coerceIn(1, 7)
        if (dock.size >= count) {
            Ui.toast(this, "The dock is full. Remove an app from it first, or make the dock bigger in settings.")
            return
        }
        dock.add(item)
        P.saveDock(this, dock)
        Ui.toast(this, "Added to dock")
    }

    // ----- contacts search -----
    private fun hasContactsPermission(): Boolean =
        checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestContactsPermission() {
        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 2001)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int,
                                            permissions: Array<out String>,
                                            grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2001) refresh()
    }

    private fun searchContacts(query: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        try {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER)
            val cursor = contentResolver.query(uri, projection,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$query%"),
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")
            cursor?.use {
                while (it.moveToNext() && out.size < 8) {
                    val name = it.getString(0) ?: continue
                    val number = it.getString(1) ?: continue
                    if (out.none { existing -> existing.second == number }) {
                        out.add(name to number)
                    }
                }
            }
        } catch (e: Exception) { /* no contacts access */ }
        return out
    }

    // ----- gestures and keys -----
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX; downY = event.rawY
                downTime = System.currentTimeMillis()
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                val threshold = Ui.dp(this, 48).toFloat()
                val screenWidth = resources.displayMetrics.widthPixels
                if (System.currentTimeMillis() - downTime < 600) {
                    val fromLeft = downX < Ui.dp(this, 36)
                    val fromRight = downX > screenWidth - Ui.dp(this, 36)
                    if (P.b(this, "edgeBack") &&
                        ((fromLeft && dx > threshold) || (fromRight && dx < -threshold)) &&
                        abs(dx) > abs(dy) * 1.4f) {
                        finishWithAnimation()
                        return true
                    }
                    // Swipe down at the top of the list closes the drawer.
                    if (dy > threshold && abs(dy) > abs(dx) * 1.4f &&
                        (listView?.firstVisiblePosition ?: 0) == 0 &&
                        downY < Ui.dp(this, 220)) {
                        finishWithAnimation()
                        return true
                    }
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun finishWithAnimation() {
        finish()
        when (P.s(this, "drawerAnim")) {
            "fade" -> overridePendingTransition(
                android.R.anim.fade_in, android.R.anim.fade_out)
            "none" -> overridePendingTransition(0, 0)
            else -> overridePendingTransition(
                R.anim.fade_scale_in, R.anim.panel_out)
        }
    }

    @Deprecated("Back closes the drawer")
    override fun onBackPressed() = finishWithAnimation()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN &&
            event.keyCode == KeyEvent.KEYCODE_MENU) {
            startActivity(Intent(this, SettingsActivity::class.java))
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
