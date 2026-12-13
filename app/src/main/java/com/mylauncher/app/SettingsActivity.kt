package com.mylauncher.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.File
import java.util.Calendar

/**
 * Launcher Settings. Every layout preset and every customization lives
 * here, in English, in one scrollable D-pad-friendly list. Changes apply
 * to the home screen immediately.
 */
class SettingsActivity : PanelActivity() {
    private lateinit var scroll: ScrollView
    private lateinit var column: LinearLayout
    private val sectionViews = HashMap<String, View>()
    private var pendingSection: String? = null

    companion object {
        private const val REQ_EXPORT = 3001
        private const val REQ_IMPORT = 3002
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingSection = intent.getStringExtra("section")
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        if (::column.isInitialized) buildUi(keepScroll = true)
    }

    private fun buildUi(keepScroll: Boolean = false) {
        val scrollY = if (keepScroll && ::scroll.isInitialized) scroll.scrollY else 0
        sectionViews.clear()
        scroll = ScrollView(this)
        scroll.background = Ui.panelBackground(this)
        column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(Ui.dp(this, 16), Ui.dp(this, 14),
            Ui.dp(this, 16), Ui.dp(this, 32))
        scroll.addView(column)

        column.addView(Ui.label(this, "Launcher Settings", 28f, Ui.text(this), bold = true))
        column.addView(Ui.label(this,
            "Version ${Updater.currentVersionName(this)}",
            14f, Ui.subText(this)))

        /* Qin only */
        /* Qin only */
        
        buildQin()
        /* Qin only */
        /* Qin only */
        
        /* Qin only */
        //

        setContentView(scroll)
        scroll.post {
            val section = pendingSection
            if (section != null) {
                pendingSection = null
                sectionViews[section]?.let { view ->
                    scroll.smoothScrollTo(0, view.top)
                    view.requestFocus()
                }
            } else if (scrollY > 0) {
                scroll.scrollTo(0, scrollY)
            }
        }
    }

    // ----- row helpers -----
    private fun section(key: String, title: String) {
        val label = Ui.label(this, title, 20f, Ui.accent(this), bold = true)
        label.isFocusable = true
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        params.setMargins(0, Ui.dp(this, 26), 0, Ui.dp(this, 8))
        label.layoutParams = params
        column.addView(label)
        sectionViews[key] = label
    }

    private fun row(title: String, subtitle: String, onClick: () -> Unit) {
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        holder.isFocusable = true
        holder.isClickable = true
        holder.background = Ui.focusableBg(this, Ui.card(this), 16f)
        holder.setPadding(Ui.dp(this, 16), Ui.dp(this, 12),
            Ui.dp(this, 16), Ui.dp(this, 12))
        holder.addView(Ui.label(this, title, 16f, Ui.text(this), bold = true))
        if (subtitle.isNotEmpty()) {
            holder.addView(Ui.label(this, subtitle, 13f, Ui.subText(this)))
        }
        holder.setOnClickListener { onClick() }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        params.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 4))
        holder.layoutParams = params
        column.addView(holder)
    }

    private fun toggleRow(key: String, title: String, desc: String) {
        val on = P.b(this, key)
        row(title, (if (on) "On" else "Off") +
            if (desc.isNotEmpty()) " - $desc" else "") {
            P.setB(this, key, !on)
            buildUi(keepScroll = true)
        }
    }

    private fun choiceRow(key: String, title: String,
                          options: List<Pair<String, String>>) {
        val current = P.s(this, key)
        val currentLabel = options.firstOrNull { it.first == current }?.second ?: current
        row(title, currentLabel) {
            val selected = options.indexOfFirst { it.first == current }
            Ui.choose(this, title, options.map { it.second }, selected) { which ->
                P.setS(this, key, options[which].first)
                buildUi(keepScroll = true)
            }
        }
    }

    private fun sliderRow(key: String, title: String, minV: Int, maxV: Int, unit: String) {
        val current = P.i(this, key)
        row(title, "$current $unit") {
            Ui.slider(this, title, minV, maxV, current, unit) { value ->
                P.setI(this, key, value)
                buildUi(keepScroll = true)
            }
        }
    }

    private fun colorRow(key: String, title: String) {
        val current = P.i(this, key)
        val currentName = Ui.COLOR_CHOICES.firstOrNull { it.second == current }?.first
            ?: "Custom"
        row(title, currentName) {
            val selected = Ui.COLOR_CHOICES.indexOfFirst { it.second == current }
            Ui.choose(this, title, Ui.COLOR_CHOICES.map { it.first }, selected) { which ->
                P.setI(this, key, Ui.COLOR_CHOICES[which].second)
                buildUi(keepScroll = true)
            }
        }
    }

    // ----- sections -----
    private fun buildPresets() {
        section("presets", "Layout presets")
        column.addView(Ui.label(this,
            "One tap applies a whole layout. After that, change anything you like below.",
            13f, Ui.subText(this)))
        for (preset in Presets.ALL) {
            val isCurrent = P.s(this, "preset") == preset.name
            row((if (isCurrent) "\u2713 " else "") + preset.name, preset.desc) {
                Presets.apply(this, preset)
                Ui.toast(this, "${preset.name} layout applied")
                buildUi(keepScroll = true)
            }
        }
    }

    private fun buildHome() {        section("home", "Home screen")
        toggleRow("qinHome", "Qin clock page",
            "big clock, dates and 3 big buttons on the first page")
        sliderRow("cols", "Grid columns", 1, 8, "")
        sliderRow("rows", "Grid rows", 1, 10, "")
        sliderRow("iconSize", "Icon size", 32, 96, "dp")
        sliderRow("textSize", "Label text size", 8, 22, "sp")
        toggleRow("showLabels", "Show icon labels", "")
        colorRow("labelColor", "Label color")
        toggleRow("clockHeader", "Clock header", "clock and date at the top")
        choiceRow("clockStyle", "Clock style", listOf(
            "digital" to "Digital", "big" to "Big digital",
            "analog" to "Analog", "minimal" to "Minimal", "none" to "No clock"))
        choiceRow("dateFormat", "Date format", listOf(
            "EEE, MMM d" to "Thu, Dec 10",
            "yyyy-MM-dd EEE" to "2026-12-10 Thu",
            "EEEE, MMMM d, yyyy" to "Thursday, December 10, 2026",
            "MM/dd/yyyy" to "12/10/2026",
            "dd/MM/yyyy" to "10/12/2026"))
        toggleRow("hebrewDate", "Show Hebrew date",
            "today is " + HebrewDate.format(Calendar.getInstance()))
        toggleRow("batteryHeader", "Battery percent in header", "")
        toggleRow("quickButtons", "Flashlight and camera buttons", "in the header")
        toggleRow("lockShortcut", "Lock button in header", "")
        toggleRow("searchBar", "Search bar", "")
        choiceRow("searchPos", "Search bar position", listOf(
            "bottom" to "Bottom", "top" to "Top"))
        choiceRow("indicator", "Page indicator", listOf(
            "dots" to "Dots", "line" to "Line",
            "numbers" to "Numbers", "none" to "None"))
        choiceRow("pageTransition", "Page transition", listOf(
            "slide" to "Slide", "fade" to "Fade",
            "cube" to "Cube", "none" to "None"))
        sliderRow("widgetHeight", "Widget height", 60, 420, "dp")
        toggleRow("hideStatusBar", "Hide status bar", "")
        toggleRow("fullscreen", "Full-screen mode", "hides status and navigation bars")
    }

    private fun buildDock() {
        section("dock", "Dock")
        toggleRow("dock", "Show dock", "favorite apps at the bottom")
        sliderRow("dockCount", "Dock apps", 1, 7, "")
        toggleRow("dockLabels", "Dock labels", "")
        toggleRow("drawerButton", "All apps button", "useful on keypad phones")
    }

    private fun buildDrawer() {
        section("drawer", "App drawer")
        choiceRow("drawerStyle", "Drawer style", listOf(
            "grid" to "Grid", "list" to "List"))
        sliderRow("drawerCols", "Drawer columns", 1, 8, "")
        sliderRow("drawerTextSize", "Drawer text size", 8, 20, "sp")
        choiceRow("drawerTab", "Drawer opens on", listOf(
            "all" to "All apps", "frequent" to "Frequent", "new" to "New"))
        choiceRow("drawerAnim", "Drawer animation", listOf(
            "slide" to "Slide", "fade" to "Fade", "none" to "None"))
        toggleRow("recentRow", "Recent apps row", "at the top of the drawer")
        toggleRow("frequentRow", "Frequent apps row", "at the top of the drawer")
        toggleRow("searchApps", "Search apps", "")
        toggleRow("searchContacts", "Search contacts",
            "asks for contacts permission when you search")
        toggleRow("searchSettings", "Search launcher settings", "")
        val hiddenCount = P.hidden(this).size
        row("Hidden apps", if (hiddenCount == 0) "No apps hidden"
            else "$hiddenCount hidden") { manageHiddenApps() }
        val hasPin = P.s(this, "hidePinHash").isNotEmpty()
        row("Hidden apps PIN", if (hasPin) "PIN is set" else "No PIN") {
            if (hasPin) {
                Ui.choose(this, "Hidden apps PIN",
                    listOf("Change PIN", "Remove PIN")) { which ->
                    if (which == 0) setPin() else {
                        verifyPin { P.setS(this, "hidePinHash", ""); buildUi(true) }
                    }
                }
            } else setPin()
        }
    }

    private fun setPin() {
        Ui.input(this, "Set PIN", "4 or more digits", "", numeric = true) { pin ->
            if (pin.length >= 4) {
                P.setS(this, "hidePinHash", P.pinHash(pin))
                Ui.toast(this, "PIN set")
            } else Ui.toast(this, "PIN must be at least 4 digits")
            buildUi(keepScroll = true)
        }
    }

    private fun verifyPin(onOk: () -> Unit) {
        val hash = P.s(this, "hidePinHash")
        if (hash.isEmpty()) { onOk(); return }
        Ui.input(this, "Enter PIN", "PIN", "", numeric = true) { pin ->
            if (P.pinHash(pin) == hash) onOk()
            else Ui.toast(this, "Wrong PIN")
        }
    }

    private fun manageHiddenApps() {
        verifyPin {
            val hidden = P.hidden(this)
            val apps = Apps.load(this)
            val options = mutableListOf<Pair<String, () -> Unit>>()
            for (pkg in hidden.sorted()) {
                val app = apps.firstOrNull { it.pkg == pkg }
                options.add("Unhide ${app?.label ?: pkg}" to {
                    hidden.remove(pkg)
                    P.saveHidden(this, hidden)
                    buildUi(keepScroll = true)
                })
            }
            options.add("Hide more apps..." to {
                val visible = apps.filter { !hidden.contains(it.pkg) }
                val checked = BooleanArray(visible.size)
                android.app.AlertDialog.Builder(this)
                    .setTitle("Hide apps")
                    .setMultiChoiceItems(visible.map { it.label }.toTypedArray(),
                        checked) { _, which, isChecked -> checked[which] = isChecked }
                    .setPositiveButton("Hide") { _, _ ->
                        visible.forEachIndexed { index, app ->
                            if (checked[index]) hidden.add(app.pkg)
                        }
                        P.saveHidden(this, hidden)
                        buildUi(keepScroll = true)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            })
            Ui.choose(this, "Hidden apps", options.map { it.first }) { which ->
                options[which].second()
            }
        }
    }

    private val gestureActions = listOf(
        "none" to "Do nothing", "page" to "Change page",
        "drawer" to "Open app drawer", "search" to "Search apps",
        "extra" to "Open extra apps panel", "hidden" to "Open hidden space",
        "notifications" to "Notifications", "lock" to "Lock screen",
        "flashlight" to "Flashlight", "camera" to "Camera",
        "settings" to "Launcher settings", "home" to "Go to first page",
        "recents" to "Recent apps", "quick" to "Quick settings panel",
        "profile" to "Switch profile", "draw" to "Draw a letter",
        "screenshot" to "Screenshot", "agenda" to "Calendar agenda",
        "music" to "Music controls", "app" to "Open a chosen app..."
    )

    private fun gestureRow(key: String, title: String) {
        val current = P.s(this, key)
        val currentLabel = gestureActions.firstOrNull { it.first == current }?.second
            ?: current
        val chosenApp = P.map(this, "gestureApps")[key]
        val subtitle = if (current == "app" && !chosenApp.isNullOrEmpty()) {
            Apps.byPkg(this, chosenApp)?.label ?: chosenApp
        } else currentLabel
        row(title, subtitle) {
            val selected = gestureActions.indexOfFirst { it.first == current }
            Ui.choose(this, title, gestureActions.map { it.second }, selected) { which ->
                val action = gestureActions[which].first
                P.setS(this, key, action)
                if (action == "app") {
                    val apps = Apps.load(this)
                    Ui.choose(this, "Choose app", apps.map { it.label }) { appWhich ->
                        P.mapPut(this, "gestureApps", key, apps[appWhich].pkg)
                        buildUi(keepScroll = true)
                    }
                } else buildUi(keepScroll = true)
            }
        }
    }

    private fun buildGestures() {
        section("gestures", "Gestures and secret triggers")
        column.addView(Ui.label(this,
            "Touch gestures work on the home screen in every layout, including Qin. " +
                "D-pad and keypad navigation always work too.",
            13f, Ui.subText(this)))
        gestureRow("gSwipeUp", "Swipe up")
        gestureRow("gBottomUp", "Swipe up from bottom edge")
        gestureRow("gSwipeDown", "Swipe down")
        gestureRow("gSwipeLeft", "Swipe left")
        gestureRow("gSwipeRight", "Swipe right")
        gestureRow("gDoubleTap", "Double-tap")
        gestureRow("gPinch", "Pinch")
        gestureRow("gTwoFinger", "Two-finger swipe")
        gestureRow("gCorner", "Swipe from a corner")
        gestureRow("gLongPressEmpty", "Long-press empty space")
        toggleRow("edgeBack", "Edge swipe goes back",
            "inside the launcher: closes panels, returns to first page")
        toggleRow("numberKeys", "Number-key shortcuts",
            "keys 1-9 open dock and home apps on keypad phones")
        toggleRow("vibrate", "Vibrate on long-press", "")
        val lockEnabled = LockAccessibilityService.isEnabled(this)
        row("Lock screen service",
            if (lockEnabled) "On - double-tap lock and screenshot can work"
            else "Off - turn on \"My Launcher lock screen\" for lock and screenshot gestures") {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) { Ui.toast(this, "Could not open accessibility settings") }
        }
        buildHiddenAndExtra()
        buildProfilesAndLock()
    }

    private fun buildHiddenAndExtra() {
        section("hidden", "Hidden space and extra apps")
        row("Open hidden space", "apps that do not show anywhere else") {
            Extras.openHidden(this, "hidden")
        }
        row("Choose hidden space apps",
            "${Extras.spaceApps(this, "hidden").size} apps chosen") {
            Extras.chooseSpaceApps(this, "hidden") { buildUi(keepScroll = true) }
        }
        val hasHiddenPin = P.s(this, "hiddenPinHash").isNotEmpty()
        row("Hidden space PIN", if (hasHiddenPin) "PIN is set" else "No PIN") {
            Ui.choose(this, "Hidden space PIN",
                listOf("Set or change PIN", "Remove PIN")) { which ->
                if (which == 0) {
                    Ui.input(this, "Hidden space PIN", "4 or more digits", "",
                        numeric = true) { pin ->
                        if (pin.length >= 4) {
                            P.setS(this, "hiddenPinHash", P.pinHash(pin))
                            Ui.toast(this, "Hidden space PIN set")
                        } else Ui.toast(this, "PIN must be at least 4 digits")
                        buildUi(keepScroll = true)
                    }
                } else {
                    P.setS(this, "hiddenPinHash", "")
                    buildUi(keepScroll = true)
                }
            }
        }
        row("Open extra apps panel", "a second drawer for favorites") {
            Extras.openHidden(this, "extra")
        }
        row("Choose extra panel apps",
            "${Extras.spaceApps(this, "extra").size} apps chosen") {
            Extras.chooseSpaceApps(this, "extra") { buildUi(keepScroll = true) }
        }
        choiceRow("disguisedOpen", "Disguised folder opens on", listOf(
            "tap" to "Tap", "longpress" to "Long-press"))
        row("Create disguised folder",
            "a folder that looks like a normal app icon") {
            Extras.createDisguisedFolder(this) { buildUi(keepScroll = true) }
        }
        row("Draw a letter", "draw L, C, O, S, V, Z or I to trigger an action") {
            Extras.openDrawLetter(this)
        }
        row("Letter actions", "choose what each letter opens") {
            Extras.chooseLetterAction(this) { buildUi(keepScroll = true) }
        }
    }

    private fun buildProfilesAndLock() {
        section("profiles", "Profiles, app lock and quick panel")
        row("Switch profile",
            "current: ${P.s(this, "currentProfile").ifEmpty { "Home" }}") {
            Extras.switchProfile(this) { buildUi(keepScroll = true) }
        }
        row("Save current setup as profile", "Work, Home, Kids, or any name") {
            Extras.saveProfile(this) { buildUi(keepScroll = true) }
        }
        row("App lock", "PIN or fingerprint for chosen apps") {
            Extras.manageAppLock(this) { buildUi(keepScroll = true) }
        }
        row("Quick settings panel",
            "flashlight, brightness, Wi-Fi, Bluetooth, volume, music") {
            Extras.openQuickPanel(this)
        }
        row("Smart folders", "auto folders: Games, Social, Tools and more") {
            Extras.createSmartFolder(this) { buildUi(keepScroll = true) }
        }
        toggleRow("widgetStack", "Widget stack",
            "swipe sideways through widgets in one spot")
        toggleRow("searchFiles", "Search files in drawer search",
            "asks for file permission when you search")
    }

    private fun buildAppearance() {
        section("appearance", "Appearance")
        choiceRow("theme", "Theme", listOf(
            "system" to "Follow system", "light" to "Light", "dark" to "Dark"))
        colorRow("accent", "Accent color")
        choiceRow("bgStyle", "Background", listOf(
            "wallpaper" to "System wallpaper",
            "gradient_blue" to "Dark blue gradient",
            "gradient_dark" to "Dark gradient",
            "gradient_purple" to "Purple gradient",
            "gradient_sunset" to "Sunset gradient",
            "color_black" to "Black", "color_white" to "White",
            "color_blue" to "Blue"))
        sliderRow("bgDim", "Dim background", 0, 80, "%")
        choiceRow("iconShape", "Icon shape", listOf(
            "squircle" to "Squircle", "circle" to "Circle",
            "square" to "Square", "teardrop" to "Teardrop",
            "system" to "System"))
        val packPkg = P.s(this, "iconPack")
        val packLabel = if (packPkg.isEmpty()) "None (app icons)"
            else Apps.iconPacks(this).firstOrNull { it.first == packPkg }?.second
                ?: packPkg
        row("Icon pack", packLabel) {
            val packs = Apps.iconPacks(this)
            val labels = listOf("None (app icons)") + packs.map { it.second }
            Ui.choose(this, "Icon pack", labels) { which ->
                P.setS(this, "iconPack", if (which == 0) "" else packs[which - 1].first)
                Apps.invalidate()
                buildUi(keepScroll = true)
            }
        }
        choiceRow("folderCover", "Folder cover", listOf(
            "grid" to "Preview grid", "first" to "First app icon",
            "folder" to "Folder picture"))
        toggleRow("xlText", "Extra-large text", "accessibility")
        toggleRow("highContrast", "High contrast", "accessibility")
    }

    private fun buildBadges() {
        section("badges", "Notification badges")
        choiceRow("badgeStyle", "Badge style", listOf(
            "dot" to "Dot", "count" to "Count", "none" to "None"))
        val granted = try {
            val enabled = Settings.Secure.getString(contentResolver,
                "enabled_notification_listeners") ?: ""
            enabled.contains(packageName)
        } catch (e: Exception) { false }
        row("Notification access",
            if (granted) "On - badges can show"
            else "Off - tap to allow \"My Launcher badges\" for dots and counts") {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (e: Exception) {
                Ui.toast(this, "Could not open notification access settings")
            }
        }
        column.addView(Ui.label(this,
            "Badges only count notifications. Their contents are never read or sent anywhere.",
            13f, Ui.subText(this)))
    }

    private fun buildBackup() {
        section("backup", "Backup and restore")
        row("Export setup to a file", "layout, dock, folders and all settings") {
            try {
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                intent.addCategory(Intent.CATEGORY_OPENABLE)
                intent.type = "application/json"
                intent.putExtra(Intent.EXTRA_TITLE, "my-launcher-setup.json")
                startActivityForResult(intent, REQ_EXPORT)
            } catch (e: Exception) { Ui.toast(this, "No file picker on this phone") }
        }
        row("Import setup from a file", "replaces the current setup") {
            try {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                intent.addCategory(Intent.CATEGORY_OPENABLE)
                intent.type = "*/*"
                startActivityForResult(intent, REQ_IMPORT)
            } catch (e: Exception) { Ui.toast(this, "No file picker on this phone") }
        }
        row("Share setup file", "send your setup to another phone") {
            shareSetup()
        }
        toggleRow("autoBackup", "Auto-backup",
            "keeps my-launcher-backup.json updated in the app folder")
        row("Reset home screen layout", "apps are not uninstalled") {
            Ui.confirm(this, "Reset layout",
                "Clear home screen pages, dock and Qin buttons? Settings stay.",
                "Reset") {
                val editor = P.sp(this).edit()
                editor.remove("pages").remove("dockItems").remove("qinButtons")
                editor.apply()
                Ui.toast(this, "Layout reset. Go home to see the fresh layout.")
            }
        }
        row("Reset all settings", "back to Classic layout defaults") {
            Ui.confirm(this, "Reset all settings",
                "Reset every launcher setting and layout? Apps are not uninstalled.",
                "Reset all") {
                P.sp(this).edit().clear().apply()
                P.setB(this, "firstRunDone", true)
                Apps.invalidate()
                buildUi()
                Ui.toast(this, "All settings reset")
            }
        }
    }

    private fun shareSetup() {
        try {
            val dir = File(cacheDir, "updates")
            dir.mkdirs()
            val file = File(dir, "my-launcher-setup.json")
            file.writeText(P.exportJson(this))
            val uri = UpdateFileProvider.uriFor(this, file)
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "application/json"
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "Share setup file"))
        } catch (e: Exception) {
            Ui.toast(this, "Could not share the setup file")
        }
    }

    private fun buildQin() {
        section("qin", "Settings")
        if (!Apps.isDefaultLauncher(this)) {
            row("Set as default launcher", "Choose My Launcher as your Android home app") {
                Apps.requestDefaultLauncher(this)
            }
        }
        row("Wallpaper", "Choose your wallpaper") {
            try { startActivity(Intent(Intent.ACTION_SET_WALLPAPER)) }
            catch (e: Exception) { Ui.toast(this, "Wallpaper picker not available") }
        }
        row("Hidden apps", "${Extras.spaceApps(this, "hidden").size} apps - double-tap home to open") {
            Extras.chooseSpaceApps(this, "hidden") { buildUi(keepScroll = true) }
        }
        row("Extra panel apps", "${Extras.spaceApps(this, "extra").size} apps - swipe up to open") {
            Extras.chooseSpaceApps(this, "extra") { buildUi(keepScroll = true) }
        }
        row("Check for updates", "Version ${Updater.currentVersionName(this)}") { Updater.check(this, true) }
        column.addView(Ui.label(this, "My Launcher: no ads, no tracking, no account", 13f, Ui.subText(this)))
    }

    private fun buildAbout() {
        section("about", "About and updates")
        val isDefault = Apps.isDefaultLauncher(this)
        row("Default home app",
            if (isDefault) "My Launcher is your home screen"
            else "Tap to make My Launcher your home screen") {
            if (!isDefault) Apps.requestDefaultLauncher(this)
        }
        row("Check for updates", "version ${Updater.currentVersionName(this)}") {
            Updater.check(this, manual = true)
        }
        row("Today", HebrewDate.format(Calendar.getInstance()) +
            " - Hebrew date is computed on the phone, no internet needed") { }
        column.addView(Ui.label(this,
            "My Launcher has no ads, no tracking and no account. It works " +
                "offline; the only network use is checking GitHub for updates " +
                "when you ask, or once a day automatically.\n\n" +
                "Tips: long-press an icon and drag it to move it, drop it on " +
                "another app to make a folder, or drop it on Edit at the top " +
                "for rename, icon, hide and more. Long-press empty space for " +
                "widgets, wallpaper and presets. On a keypad phone, use the " +
                "D-pad to move and the center key to open; the Menu key opens " +
                "the same menus as long-press.",
            13f, Ui.subText(this)))
    }

    @Deprecated("Activity results for backup files")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQ_EXPORT -> Thread {
                var ok = false
                try {
                    contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(P.exportJson(this).toByteArray(Charsets.UTF_8))
                        ok = true
                    }
                } catch (e: Exception) { ok = false }
                runOnUiThread {
                    Ui.toast(this, if (ok) "Setup exported" else "Export failed")
                }
            }.start()
            REQ_IMPORT -> Thread {
                var ok = false
                try {
                    val text = contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    }
                    if (text != null) ok = P.importJson(this, text)
                } catch (e: Exception) { ok = false }
                runOnUiThread {
                    if (ok) {
                        Apps.invalidate()
                        buildUi()
                        Ui.toast(this, "Setup imported")
                    } else Ui.toast(this, "That file is not a My Launcher setup")
                }
            }.start()
        }
    }
}
