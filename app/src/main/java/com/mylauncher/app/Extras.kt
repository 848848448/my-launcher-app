package com.mylauncher.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Hidden space, extra apps panel, secret gestures, disguised folders,
 * profiles, app lock, smart folders, quick panel helpers and letter
 * gestures. Everything here is real framework behavior; where Android
 * requires a permission or a system screen, the UI says so plainly.
 */
object Extras {
    // ----- hidden space / extra panel -----
    private fun spaceKey(mode: String) =
        if (mode == "hidden") "hiddenSpaceApps" else "extraApps"

    fun spaceApps(c: Context, mode: String): List<String> {
        val raw = P.sp(c).getString(spaceKey(mode), null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotEmpty() }
        } catch (e: Exception) { emptyList() }
    }

    fun saveSpaceApps(c: Context, mode: String, pkgs: List<String>) {
        val arr = JSONArray()
        for (pkg in pkgs) arr.put(pkg)
        P.sp(c).edit().putString(spaceKey(mode), arr.toString()).apply()
        if (mode == "hidden") {
            // Hidden-space apps do not show anywhere else.
            val hidden = P.hidden(c)
            hidden.addAll(pkgs)
            P.saveHidden(c, hidden)
        }
    }

    fun chooseSpaceApps(activity: Activity, mode: String, done: () -> Unit) {
        val apps = Apps.load(activity)
        val current = spaceApps(activity, mode).toSet()
        val checked = BooleanArray(apps.size) { current.contains(apps[it].pkg) }
        AlertDialog.Builder(activity)
            .setTitle(if (mode == "hidden") "Hidden space apps" else "Extra panel apps")
            .setMultiChoiceItems(apps.map { it.label }.toTypedArray(), checked) {
                _, which, isChecked -> checked[which] = isChecked
            }
            .setPositiveButton("Save") { _, _ ->
                val picked = apps.filterIndexed { index, _ -> checked[index] }
                    .map { it.pkg }
                saveSpaceApps(activity, mode, picked)
                Ui.toast(activity, if (mode == "hidden")
                    "Hidden space updated. Those apps are hidden from the drawer too."
                    else "Extra panel updated")
                done()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun openHidden(activity: Activity, mode: String) {
        if (mode == "hidden") {
            val hash = P.s(activity, "hiddenPinHash")
            if (hash.isNotEmpty()) {
                Ui.input(activity, "Hidden space", "Enter PIN", "",
                    numeric = true) { pin ->
                    if (P.pinHash(pin) == hash) startHidden(activity, mode)
                    else Ui.toast(activity, "Wrong PIN")
                }
                return
            }
        }
        startHidden(activity, mode)
    }

    private fun startHidden(activity: Activity, mode: String) {
        val intent = Intent(activity, HiddenActivity::class.java)
        intent.putExtra("mode", mode)
        activity.startActivity(intent)
    }

    // ----- gesture handling -----
    fun defaultGestureAction(key: String): String = when (key) {
        "gTwoFinger" -> "extra"
        "gCorner" -> "hidden"
        "gLongPressEmpty" -> "menu"
        else -> "none"
    }

    /** Returns true when the action was handled here. */
    fun handleGesture(activity: Activity, action: String, key: String): Boolean {
        val effective = action.ifEmpty { defaultGestureAction(key) }
        when (effective) {
            "hidden" -> openHidden(activity, "hidden")
            "extra" -> openHidden(activity, "extra")
            "quick" -> openQuickPanel(activity)
            "profile" -> cycleProfile(activity)
            "draw" -> openDrawLetter(activity)
            "screenshot" -> takeScreenshot(activity)
            "agenda" -> showAgenda(activity)
            "music" -> showMusicControls(activity)
            else -> return false
        }
        return true
    }

    private var twoFingerStartX = 0f
    private var twoFingerStartY = 0f
    private var twoFingerActive = false
    private var cornerStartX = 0f
    private var cornerStartY = 0f
    private var cornerActive = false

    /** Two-finger swipe and corner swipe detection for the home screen.
     *  Returns true when a secret gesture fired. */
    fun onHomeTouch(main: MainActivity, event: MotionEvent): Boolean {
        val width = main.resources.displayMetrics.widthPixels
        val height = main.resources.displayMetrics.heightPixels
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val corner = Ui.dp(main, 72)
                cornerActive = (event.rawX < corner || event.rawX > width - corner) &&
                    (event.rawY < corner || event.rawY > height - corner)
                cornerStartX = event.rawX
                cornerStartY = event.rawY
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    twoFingerActive = true
                    twoFingerStartX = (event.getX(0) + event.getX(1)) / 2f
                    twoFingerStartY = (event.getY(0) + event.getY(1)) / 2f
                }
            }
            MotionEvent.ACTION_UP -> {
                if (twoFingerActive) {
                    twoFingerActive = false
                    val dx = event.rawX - twoFingerStartX
                    val dy = event.rawY - twoFingerStartY
                    if (hypot(dx, dy) > Ui.dp(main, 80)) {
                        main.doGestureAction(P.s(main, "gTwoFinger"), "gTwoFinger")
                        return true
                    }
                }
                if (cornerActive) {
                    cornerActive = false
                    val dx = event.rawX - cornerStartX
                    val dy = event.rawY - cornerStartY
                    val inwardX = if (cornerStartX < width / 2) dx else -dx
                    val inwardY = if (cornerStartY < height / 2) dy else -dy
                    if (inwardX > Ui.dp(main, 56) && inwardY > Ui.dp(main, 56)) {
                        main.doGestureAction(P.s(main, "gCorner"), "gCorner")
                        return true
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                twoFingerActive = false
                cornerActive = false
            }
        }
        return false
    }

    fun longPressEmpty(main: MainActivity, showMenu: () -> Unit) {
        val action = P.s(main, "gLongPressEmpty").ifEmpty { "menu" }
        if (action == "menu" || action == "none") showMenu()
        else main.doGestureAction(action, "gLongPressEmpty")
    }

    fun takeScreenshot(activity: Activity) {
        val service = LockAccessibilityService.instance
        if (service != null && Build.VERSION.SDK_INT >= 28) {
            val ok = service.performGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
            if (!ok) Ui.toast(activity, "Screenshot did not work on this phone")
        } else {
            Ui.toast(activity,
                "Screenshot needs the My Launcher accessibility service. " +
                    "Turn it on in Launcher Settings > Gestures.")
        }
    }

    // ----- disguised folders -----
    fun isDisguised(item: Item): Boolean = item.cls.startsWith("disguised:")

    fun createDisguisedFolder(activity: Activity, done: () -> Unit) {
        val apps = Apps.load(activity)
        Ui.choose(activity, "Folder will look like...", apps.map { it.label }) { which ->
            val disguise = apps[which]
            val checked = BooleanArray(apps.size)
            AlertDialog.Builder(activity)
                .setTitle("Apps inside the folder")
                .setMultiChoiceItems(apps.map { it.label }.toTypedArray(), checked) {
                    _, index, isChecked -> checked[index] = isChecked
                }
                .setPositiveButton("Next") { _, _ ->
                    val picked = apps.filterIndexed { index, _ -> checked[index] }
                    if (picked.isEmpty()) {
                        Ui.toast(activity, "Choose at least one app for the folder")
                        return@setPositiveButton
                    }
                    Ui.input(activity, "Folder name (only you see it)",
                        "Folder name", "Folder") { name ->
                        val folderName = name.ifEmpty { "Folder" }
                        val arr = JSONArray()
                        for (app in picked) arr.put(app.toItem().toJson())
                        P.mapPut(activity, "disguisedFolders", folderName, arr.toString())
                        addItemToHome(activity, Item.app(disguise.pkg,
                            "disguised:$folderName", disguise.label))
                        Ui.toast(activity,
                            "Disguised folder added. It looks like ${disguise.label}.")
                        done()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    fun openDisguised(activity: Activity, item: Item) {
        val folderName = item.cls.removePrefix("disguised:")
        val raw = P.map(activity, "disguisedFolders")[folderName]
        val apps = mutableListOf<Item>()
        if (!raw.isNullOrEmpty()) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length())
                    arr.optJSONObject(i)?.let { apps.add(Item.fromJson(it)) }
            } catch (e: Exception) { /* empty folder */ }
        }
        val labels = apps.map { Apps.displayLabel(activity, it) } +
            listOf("Open ${item.label} itself", "Add apps...", "Rename folder...")
        Ui.choose(activity, folderName, labels) { which ->
            when {
                which < apps.size -> checkAppLock(activity, apps[which].pkg) {
                    Apps.launch(activity, apps[which])
                }
                which == apps.size -> Apps.launchPkg(activity, item.pkg)
                which == apps.size + 1 -> {
                    val all = Apps.load(activity)
                    val checked = BooleanArray(all.size)
                    AlertDialog.Builder(activity)
                        .setTitle("Add apps")
                        .setMultiChoiceItems(all.map { it.label }.toTypedArray(),
                            checked) { _, index, isChecked -> checked[index] = isChecked }
                        .setPositiveButton("Add") { _, _ ->
                            val picked = all.filterIndexed { index, _ -> checked[index] }
                            apps.addAll(picked.map { it.toItem() })
                            val arr = JSONArray()
                            for (app in apps) arr.put(app.toJson())
                            P.mapPut(activity, "disguisedFolders", folderName,
                                arr.toString())
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
                else -> Ui.input(activity, "Folder name", "Folder name",
                    folderName) { name ->
                    Ui.toast(activity,
                        "Rename by removing this icon and creating the folder again, " +
                            "so the disguise stays correct.")
                }
            }
        }
    }

    fun addItemToHome(c: Context, item: Item) {
        val pages = P.loadPages(c)
        if (pages.isEmpty()) pages.add(mutableListOf())
        val capacity = P.i(c, "cols") * P.i(c, "rows")
        for (page in pages) {
            while (page.size < capacity) page.add(null)
            val empty = page.indexOfFirst { it == null }
            if (empty >= 0) {
                page[empty] = item
                P.savePages(c, pages)
                return
            }
        }
        pages.add(mutableListOf<Item?>(item))
        P.savePages(c, pages)
    }

    // ----- profiles -----
    fun profileNames(c: Context): List<String> =
        P.map(c, "profiles").keys.sorted()

    fun saveProfile(activity: Activity, done: () -> Unit) {
        Ui.input(activity, "Profile name", "Work, Home, Kids...",
            P.s(activity, "currentProfile").ifEmpty { "Home" }) { name ->
            if (name.isEmpty()) return@input
            P.mapPut(activity, "profiles", name, P.exportJson(activity))
            P.setS(activity, "currentProfile", name)
            Ui.toast(activity, "Profile \"$name\" saved")
            done()
        }
    }

    fun switchProfile(activity: Activity, done: () -> Unit) {
        val names = profileNames(activity)
        if (names.isEmpty()) {
            Ui.toast(activity, "Save a profile first, then you can switch between setups")
            return
        }
        Ui.choose(activity, "Switch profile", names) { which ->
            applyProfile(activity, names[which])
            done()
        }
    }

    fun cycleProfile(activity: Activity) {
        val names = profileNames(activity)
        if (names.isEmpty()) {
            Ui.toast(activity, "Save profiles in Launcher Settings first")
            return
        }
        val current = P.s(activity, "currentProfile")
        val index = names.indexOf(current)
        val next = names[(index + 1) % names.size]
        applyProfile(activity, next)
    }

    private fun applyProfile(activity: Activity, name: String) {
        // Keep the current setup saved under its own profile name first.
        val current = P.s(activity, "currentProfile")
        if (current.isNotEmpty() && current != name) {
            P.mapPut(activity, "profiles", current, P.exportJson(activity))
        }
        val snapshot = P.map(activity, "profiles")[name] ?: return
        if (P.importJson(activity, snapshot)) {
            // Importing restored the snapshot's profile map too; keep all profiles.
            P.setS(activity, "currentProfile", name)
            Apps.invalidate()
            Ui.toast(activity, "Profile: $name")
            activity.recreate()
        } else {
            Ui.toast(activity, "Could not load that profile")
        }
    }

    // ----- app lock -----
    fun lockedApps(c: Context): MutableSet<String> =
        (P.sp(c).getStringSet("lockedApps", emptySet()) ?: emptySet()).toMutableSet()

    fun manageAppLock(activity: Activity, done: () -> Unit) {
        val hasPin = P.s(activity, "appLockPinHash").isNotEmpty()
        val options = listOf(
            if (hasPin) "Change app lock PIN" else "Set app lock PIN",
            "Choose locked apps (${lockedApps(activity).size} locked)",
            "Fingerprint unlock: " +
                if (P.b(activity, "appLockFingerprint")) "On" else "Off"
        )
        Ui.choose(activity, "App lock", options) { which ->
            when (which) {
                0 -> Ui.input(activity, "App lock PIN", "4 or more digits", "",
                    numeric = true) { pin ->
                    if (pin.length >= 4) {
                        P.setS(activity, "appLockPinHash", P.pinHash(pin))
                        Ui.toast(activity, "App lock PIN set")
                    } else Ui.toast(activity, "PIN must be at least 4 digits")
                    done()
                }
                1 -> {
                    if (!hasPin) {
                        Ui.toast(activity, "Set an app lock PIN first")
                        return@choose
                    }
                    val apps = Apps.load(activity)
                    val locked = lockedApps(activity)
                    val checked = BooleanArray(apps.size) { locked.contains(apps[it].pkg) }
                    AlertDialog.Builder(activity)
                        .setTitle("Locked apps")
                        .setMultiChoiceItems(apps.map { it.label }.toTypedArray(),
                            checked) { _, index, isChecked -> checked[index] = isChecked }
                        .setPositiveButton("Save") { _, _ ->
                            val picked = apps.filterIndexed { index, _ -> checked[index] }
                                .map { it.pkg }.toSet()
                            P.sp(activity).edit().putStringSet("lockedApps", picked).apply()
                            Ui.toast(activity, "${picked.size} apps locked")
                            done()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
                2 -> {
                    P.setB(activity, "appLockFingerprint",
                        !P.b(activity, "appLockFingerprint"))
                    done()
                }
            }
        }
    }

    /** Runs onOk immediately when the app is not locked; otherwise asks
     *  for fingerprint (Android 9+) or the app lock PIN first. */
    fun checkAppLock(activity: Activity, pkg: String, onOk: () -> Unit) {
        if (pkg.startsWith("special:") || !lockedApps(activity).contains(pkg)) {
            onOk(); return
        }
        val pinHash = P.s(activity, "appLockPinHash")
        if (pinHash.isEmpty()) { onOk(); return }
        val appName = Apps.byPkg(activity, pkg)?.label ?: "This app"
        if (P.b(activity, "appLockFingerprint") && Build.VERSION.SDK_INT >= 28) {
            try {
                val prompt = android.hardware.biometrics.BiometricPrompt.Builder(activity)
                    .setTitle("Unlock $appName")
                    .setSubtitle("Use your fingerprint, or tap Use PIN")
                    .setNegativeButton("Use PIN", activity.mainExecutor) { _, _ ->
                        askAppLockPin(activity, appName, pinHash, onOk)
                    }
                    .build()
                prompt.authenticate(android.os.CancellationSignal(),
                    activity.mainExecutor,
                    object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(
                            result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) {
                            onOk()
                        }
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            if (errorCode != 13 &&
                                errorCode != 10 && errorCode != 5) {
                                askAppLockPin(activity, appName, pinHash, onOk)
                            }
                        }
                    })
                return
            } catch (e: Exception) { /* fall through to PIN */ }
        }
        askAppLockPin(activity, appName, pinHash, onOk)
    }

    private fun askAppLockPin(activity: Activity, appName: String,
                              pinHash: String, onOk: () -> Unit) {
        Ui.input(activity, "Unlock $appName", "Enter PIN", "",
            numeric = true) { pin ->
            if (P.pinHash(pin) == pinHash) onOk()
            else Ui.toast(activity, "Wrong PIN")
        }
    }

    // ----- smart folders -----
    fun createSmartFolder(activity: Activity, done: () -> Unit) {
        val categories = listOf(
            "Games" to 0, "Music and audio" to 1, "Video" to 2,
            "Photos and images" to 3, "Social" to 4, "News" to 5,
            "Maps and travel" to 6, "Productivity" to 7)
        Ui.choose(activity, "Smart folder", categories.map { it.first }) { which ->
            val (name, category) = categories[which]
            val apps = Apps.load(activity).filter { app ->
                if (Build.VERSION.SDK_INT < 26) false else try {
                    activity.packageManager.getApplicationInfo(app.pkg, 0)
                        .category == category
                } catch (e: Exception) { false }
            }
            if (apps.isEmpty()) {
                Ui.toast(activity,
                    "No $name apps found. Android only knows categories for some apps.")
                return@choose
            }
            addItemToHome(activity, Item(type = "folder", folderName = name,
                apps = apps.map { it.toItem() }.toMutableList()))
            Ui.toast(activity, "$name folder added with ${apps.size} apps")
            done()
        }
    }

    // ----- agenda, music, quick panel -----
    fun openQuickPanel(activity: Activity) {
        activity.startActivity(Intent(activity, QuickPanelActivity::class.java))
    }

    fun showAgenda(activity: Activity) {
        val granted = activity.checkSelfPermission(Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Ui.choose(activity, "Calendar agenda", listOf(
                "Allow calendar access", "Open calendar app")) { which ->
                if (which == 0) {
                    activity.requestPermissions(
                        arrayOf(Manifest.permission.READ_CALENDAR), 2002)
                } else {
                    Apps.findCalendar(activity)?.let { Apps.launch(activity, it.toItem()) }
                        ?: Ui.toast(activity, "No calendar app found")
                }
            }
            return
        }
        Thread {
            val lines = mutableListOf<String>()
            try {
                val now = System.currentTimeMillis()
                val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
                    .appendPath(now.toString())
                    .appendPath((now + 7L * 24 * 60 * 60 * 1000).toString())
                    .build()
                val projection = arrayOf(
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN)
                val cursor = activity.contentResolver.query(uri, projection,
                    null, null, CalendarContract.Instances.BEGIN + " ASC")
                val format = SimpleDateFormat("EEE MMM d, h:mm a", Locale.getDefault())
                cursor?.use {
                    while (it.moveToNext() && lines.size < 20) {
                        val title = it.getString(0) ?: "Event"
                        val begin = it.getLong(1)
                        lines.add(format.format(Calendar.getInstance()
                            .apply { timeInMillis = begin }.time) + " - " + title)
                    }
                }
            } catch (e: Exception) { /* no calendar data */ }
            activity.runOnUiThread {
                if (activity.isFinishing) return@runOnUiThread
                AlertDialog.Builder(activity)
                    .setTitle("Next 7 days")
                    .setMessage(if (lines.isEmpty())
                        "Nothing on the calendar in the next 7 days."
                        else lines.joinToString("\n"))
                    .setPositiveButton("Open calendar") { _, _ ->
                        Apps.findCalendar(activity)?.let {
                            Apps.launch(activity, it.toItem())
                        }
                    }
                    .setNegativeButton("Close", null)
                    .show()
            }
        }.start()
    }

    fun showMusicControls(activity: Activity) {
        val audio = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        fun mediaKey(code: Int) {
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        Ui.choose(activity, "Music", listOf(
            "Play / Pause", "Next track", "Previous track",
            "Volume up", "Volume down")) { which ->
            when (which) {
                0 -> mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                1 -> mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                2 -> mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                3 -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                4 -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            }
        }
    }

    // ----- draw a letter -----
    fun openDrawLetter(activity: Activity) {
        activity.startActivity(Intent(activity, DrawLetterActivity::class.java))
    }

    fun chooseLetterAction(activity: Activity, done: () -> Unit) {
        val letters = listOf("L", "C", "O", "S", "V", "Z", "I")
        Ui.choose(activity, "Letter", letters) { letterWhich ->
            val letter = letters[letterWhich]
            val actions = listOf(
                "hidden" to "Open hidden space", "extra" to "Open extra panel",
                "drawer" to "Open app drawer", "quick" to "Quick settings panel",
                "lock" to "Lock screen", "flashlight" to "Flashlight",
                "settings" to "Launcher settings", "app" to "Open a chosen app...",
                "none" to "Do nothing")
            Ui.choose(activity, "Drawing $letter opens", actions.map { it.second }) { which ->
                val action = actions[which].first
                if (action == "app") {
                    val apps = Apps.load(activity)
                    Ui.choose(activity, "Choose app", apps.map { it.label }) { appWhich ->
                        P.mapPut(activity, "letterActions", letter,
                            "app:" + apps[appWhich].pkg)
                        done()
                    }
                } else {
                    P.mapPut(activity, "letterActions", letter, action)
                    done()
                }
            }
        }
    }

    fun executeLetter(activity: Activity, letter: String) {
        val action = P.map(activity, "letterActions")[letter] ?: when (letter) {
            "H" -> "hidden"
            "L" -> "lock"
            "S" -> "settings"
            else -> "none"
        }
        executeSimpleAction(activity, action, letter)
    }

    fun executeSimpleAction(activity: Activity, action: String, label: String = "") {
        when {
            action.startsWith("app:") ->
                Apps.launchPkg(activity, action.removePrefix("app:"))
            action == "hidden" -> openHidden(activity, "hidden")
            action == "extra" -> openHidden(activity, "extra")
            action == "drawer" ->
                activity.startActivity(Intent(activity, DrawerActivity::class.java))
            action == "quick" -> openQuickPanel(activity)
            action == "flashlight" -> Apps.toggleTorch(activity)
            action == "settings" ->
                activity.startActivity(Intent(activity, SettingsActivity::class.java))
            action == "lock" -> {
                if (!LockAccessibilityService.lockNow()) {
                    Ui.toast(activity,
                        "Lock needs the My Launcher accessibility service. " +
                            "Turn it on in Launcher Settings > Gestures.")
                }
            }
            else -> Ui.toast(activity,
                if (label.isNotEmpty())
                    "Letter $label has no action yet. Set one in Launcher Settings."
                else "Nothing assigned")
        }
    }
}

/** Hidden space / extra apps panel. */
abstract class PanelActivity : Activity() { private var panelDownX = 0f; private var panelDownY = 0f; private var panelDownAt = 0L; override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); window.statusBarColor = Ui.surface(this); window.navigationBarColor = Ui.surface(this); overridePendingTransition(R.anim.panel_in, R.anim.fade_scale_out) } fun finishPanel() { finish(); overridePendingTransition(R.anim.fade_scale_in, R.anim.panel_out) } override fun onBackPressed() { finishPanel() } override fun dispatchTouchEvent(event: MotionEvent): Boolean { when (event.actionMasked) { MotionEvent.ACTION_DOWN -> { panelDownX = event.rawX; panelDownY = event.rawY; panelDownAt = System.currentTimeMillis() } MotionEvent.ACTION_UP -> { val dx = event.rawX - panelDownX; val dy = event.rawY - panelDownY; val threshold = Ui.dp(this, 48).toFloat(); val sw = resources.displayMetrics.widthPixels; val sh = resources.displayMetrics.heightPixels; val quick = System.currentTimeMillis() - panelDownAt < 1200; val edgeClose = (panelDownX < Ui.dp(this, 36) && dx > threshold) || (panelDownX > sw - Ui.dp(this, 36) && dx < -threshold); val bottomClose = panelDownY > sh - Ui.dp(this, 56) && dy < -threshold; val topClose = panelDownY < Ui.dp(this, 120) && dy > threshold && dy > abs(dx); if (quick && (edgeClose || bottomClose || topClose)) { finishPanel(); return true } } }; return super.dispatchTouchEvent(event) } } class HiddenActivity : PanelActivity() {
    private var mode = "hidden"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getStringExtra("mode") ?: "hidden"
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.background = Ui.panelBackground(this)
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val topPad = (if (id > 0) resources.getDimensionPixelSize(id)
            else Ui.dp(this, 24)) + Ui.dp(this, 14)
        root.setPadding(Ui.dp(this, 16), topPad, Ui.dp(this, 16), Ui.dp(this, 16))
        root.addView(Ui.label(this,
            if (mode == "hidden") "Hidden space" else "Extra apps",
            26f, Ui.text(this), bold = true))
        root.addView(Ui.label(this,
            if (mode == "hidden")
                "These apps do not show in the drawer or anywhere else. Long-press to remove."
            else "Your second drawer. Long-press an app to remove it from this panel.",
            13f, Ui.subText(this)))
        val chooseButton = Ui.label(this, "Choose apps", 15f, Color.WHITE, bold = true)
        chooseButton.gravity = Gravity.CENTER
        chooseButton.isFocusable = true
        chooseButton.isClickable = true
        chooseButton.background = Ui.focusableBg(this, Ui.accent(this), 20f)
        chooseButton.setPadding(Ui.dp(this, 16), Ui.dp(this, 10),
            Ui.dp(this, 16), Ui.dp(this, 10))
        chooseButton.setOnClickListener {
            Extras.chooseSpaceApps(this, mode) { buildUi() }
        }
        val buttonParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        buttonParams.setMargins(0, Ui.dp(this, 12), 0, Ui.dp(this, 12))
        root.addView(chooseButton, buttonParams)

        val pkgs = Extras.spaceApps(this, mode)
        val apps = pkgs.mapNotNull { Apps.byPkg(this, it) }
        if (apps.isEmpty()) {
            root.addView(Ui.label(this,
                "No apps here yet. Tap Choose apps to add some.",
                16f, Ui.subText(this)))
        } else {
            val scroll = ScrollView(this)
            val grid = GridLayout(this)
            grid.columnCount = if (resources.configuration.screenWidthDp in 1..340) 3 else 4
            for (app in apps) {
                val cell = LinearLayout(this)
                cell.orientation = LinearLayout.VERTICAL
                cell.gravity = Gravity.CENTER
                cell.isFocusable = true
                cell.isClickable = true
                cell.isLongClickable = true
                cell.background = Ui.focusableBg(this)
                cell.setPadding(Ui.dp(this, 6), Ui.dp(this, 10),
                    Ui.dp(this, 6), Ui.dp(this, 10))
                val icon = IconView(this)
                icon.shape = P.s(this, "iconShape")
                icon.accentColor = Ui.accent(this)
                icon.badgeStyle = P.s(this, "badgeStyle")
                icon.setIcon(Apps.icon(this, app.pkg, app.cls, Ui.dp(this, 56)))
                icon.badgeCount = BadgeListenerService.counts[app.pkg] ?: 0
                cell.addView(icon, LinearLayout.LayoutParams(
                    Ui.dp(this, 56), Ui.dp(this, 56)))
                val label = Ui.label(this, Apps.displayLabel(this, app.toItem()),
                    12f, Ui.text(this))
                label.gravity = Gravity.CENTER
                label.maxLines = 2
                label.ellipsize = android.text.TextUtils.TruncateAt.END
                cell.addView(label)
                cell.setOnClickListener {
                    Extras.checkAppLock(this, app.pkg) {
                        Apps.launch(this, app.toItem())
                        finish()
                    }
                }
                cell.setOnLongClickListener {
                    Ui.confirm(this, "Remove from panel",
                        "Remove ${app.label} from this panel?", "Remove") {
                        Extras.saveSpaceApps(this, mode, pkgs - app.pkg)
                        if (mode == "hidden") {
                            val hidden = P.hidden(this)
                            hidden.remove(app.pkg)
                            P.saveHidden(this, hidden)
                        }
                        buildUi()
                    }
                    true
                }
                val params = GridLayout.LayoutParams()
                params.width = Ui.dp(this, 88)
                params.height = Ui.dp(this, 112)
                cell.layoutParams = params
                grid.addView(cell)
            }
            scroll.addView(grid)
            root.addView(scroll, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(root)
    }
}

/** Quick settings panel: flashlight, brightness, Wi-Fi, Bluetooth, volume,
 *  music, timer, agenda, clipboard and shortcuts. Android does not let
 *  apps toggle Wi-Fi/Bluetooth directly anymore, so those open the system
 *  panels - the honest route. */
class QuickPanelActivity : PanelActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    private fun buildUi() {
        val scroll = ScrollView(this)
        scroll.background = Ui.panelBackground(this)
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val topPad = (if (id > 0) resources.getDimensionPixelSize(id)
            else Ui.dp(this, 24)) + Ui.dp(this, 14)
        column.setPadding(Ui.dp(this, 16), topPad, Ui.dp(this, 16), Ui.dp(this, 32))
        column.addView(Ui.label(this, "Quick settings", 26f, Ui.text(this), bold = true))

        fun row(title: String, subtitle: String, onClick: () -> Unit) {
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

        row("Flashlight", if (Apps.torchOn) "On" else "Off") {
            Apps.toggleTorch(this); buildUi()
        }
        // Brightness slider
        column.addView(Ui.label(this, "Brightness", 16f, Ui.text(this), bold = true))
        val canWrite = Settings.System.canWrite(this)
        val brightness = SeekBar(this)
        brightness.max = 255
        brightness.progress = try {
            Settings.System.getInt(contentResolver,
                Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (e: Exception) { 128 }
        brightness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val value = progress.coerceIn(10, 255)
                if (canWrite) {
                    try {
                        Settings.System.putInt(contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                        Settings.System.putInt(contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS, value)
                    } catch (e: Exception) { /* ignore */ }
                } else {
                    val params = window.attributes
                    params.screenBrightness = value / 255f
                    window.attributes = params
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        column.addView(brightness)
        if (!canWrite) {
            row("Allow brightness control",
                "without it, the slider only changes this panel") {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
                        .setData(Uri.parse("package:$packageName")))
                } catch (e: Exception) { /* ignore */ }
            }
        }
        row("Wi-Fi", "opens the system Wi-Fi panel") {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    startActivity(Intent(Settings.Panel.ACTION_WIFI))
                } else startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
        }
        row("Bluetooth", "opens system Bluetooth settings") {
            try { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            catch (e: Exception) { /* ignore */ }
        }
        row("Mobile data and internet", "opens the system internet panel") {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    startActivity(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                } else startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        // Volume slider
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        column.addView(Ui.label(this, "Media volume", 16f, Ui.text(this), bold = true))
        val volume = SeekBar(this)
        volume.max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        volume.progress = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        volume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) audio.setStreamVolume(
                    AudioManager.STREAM_MUSIC, progress, 0)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        column.addView(volume)
        row("Music controls", "play, pause, next, previous") {
            Extras.showMusicControls(this)
        }
        row("Notifications", "open the notification shade") {
            try {
                val statusBar = getSystemService("statusbar")
                statusBar.javaClass.getMethod("expandNotificationsPanel")
                    .invoke(statusBar)
                finish()
            } catch (e: Exception) {
                Ui.toast(this, "Swipe down from the very top of the screen")
            }
        }
        row("Recent apps", "") {
            val service = LockAccessibilityService.instance
            if (service != null) {
                service.performGlobalAction(
                    android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS)
                finish()
            } else Ui.toast(this,
                "Recents needs the My Launcher accessibility service (Settings > Gestures)")
        }
        row("Screenshot", "") { Extras.takeScreenshot(this) }
        row("Lock screen", "") {
            if (LockAccessibilityService.lockNow()) finish()
            else Ui.toast(this,
                "Lock needs the My Launcher accessibility service (Settings > Gestures)")
        }
        row("Timer", "open the clock timer") {
            try {
                startActivity(Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false))
            } catch (e: Exception) {
                Apps.findClock(this)?.let { Apps.launch(this, it.toItem()) }
            }
        }
        row("Stopwatch", "open the clock app") {
            try {
                startActivity(Intent("android.intent.action.SHOW_TIMERS"))
            } catch (e: Exception) {
                Apps.findClock(this)?.let { Apps.launch(this, it.toItem()) }
                    ?: Ui.toast(this, "No clock app found")
            }
        }
        row("Calendar agenda", "next 7 days") { Extras.showAgenda(this) }
        row("Clipboard", "see and copy the current clipboard text") {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE)
                as ClipboardManager
            val text = clipboard.primaryClip?.getItemAt(0)
                ?.coerceToText(this)?.toString() ?: ""
            AlertDialog.Builder(this)
                .setTitle("Clipboard")
                .setMessage(if (text.isEmpty()) "The clipboard is empty." else text)
                .setPositiveButton("Copy again") { _, _ ->
                    clipboard.setPrimaryClip(ClipData.newPlainText("text", text))
                    Ui.toast(this, "Copied")
                }
                .setNegativeButton("Close", null)
                .show()
        }
        scroll.addView(column)
        setContentView(scroll)
    }
}

/** Draw-a-letter secret gesture pad. Recognition compares the drawn stroke
 *  with letter templates (L, C, O, S, V, Z, I) by shape. */
class DrawLetterActivity : PanelActivity() {
    private lateinit var pad: LetterPadView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.background = Ui.panelBackground(this)
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val topPad = (if (id > 0) resources.getDimensionPixelSize(id)
            else Ui.dp(this, 24)) + Ui.dp(this, 14)
        root.setPadding(Ui.dp(this, 16), topPad, Ui.dp(this, 16), Ui.dp(this, 16))
        root.addView(Ui.label(this, "Draw a letter", 26f, Ui.text(this), bold = true))
        root.addView(Ui.label(this,
            "Draw L, C, O, S, V, Z or I with your finger, then tap Done. " +
                "Set what each letter opens in Launcher Settings.",
            14f, Ui.subText(this)))
        pad = LetterPadView(this)
        pad.background = Ui.rounded(Ui.card(this), 20f, this)
        val padParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        padParams.setMargins(0, Ui.dp(this, 14), 0, Ui.dp(this, 14))
        root.addView(pad, padParams)
        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        fun button(text: String, onClick: () -> Unit): View {
            val view = Ui.label(this, text, 16f, Color.WHITE, bold = true)
            view.gravity = Gravity.CENTER
            view.isFocusable = true
            view.isClickable = true
            view.background = Ui.focusableBg(this, Ui.accent(this), 20f)
            view.setPadding(Ui.dp(this, 20), Ui.dp(this, 12),
                Ui.dp(this, 20), Ui.dp(this, 12))
            view.setOnClickListener { onClick() }
            val params = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            params.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0)
            view.layoutParams = params
            return view
        }
        buttons.addView(button("Clear") { pad.clear() })
        buttons.addView(button("Done") {
            val letter = LetterRecognizer.recognize(pad.points)
            if (letter == null) {
                Ui.toast(this, "That letter was not recognized. Try again, bigger.")
                pad.clear()
            } else {
                Ui.toast(this, "Letter: $letter")
                finish()
                Extras.executeLetter(this, letter)
            }
        })
        root.addView(buttons)
        setContentView(root)
    }
}

class LetterPadView(c: Context) : View(c) {
    val points = mutableListOf<Pair<Float, Float>>()
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 14f
        color = Color.rgb(25, 167, 206)
    }

    fun clear() {
        points.clear()
        path.reset()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                points.clear()
                path.reset()
                path.moveTo(event.x, event.y)
                points.add(event.x to event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                path.lineTo(event.x, event.y)
                points.add(event.x to event.y)
            }
            MotionEvent.ACTION_UP -> {
                path.lineTo(event.x, event.y)
                points.add(event.x to event.y)
            }
        }
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawPath(path, paint)
    }
}

object LetterRecognizer {
    private fun template(points: List<Pair<Float, Float>>) = points

    private val TEMPLATES: Map<String, List<Pair<Float, Float>>> = mapOf(
        "L" to template(listOf(0.2f to 0f, 0.2f to 1f, 0.9f to 1f)),
        "I" to template(listOf(0.5f to 0f, 0.5f to 1f)),
        "V" to template(listOf(0f to 0f, 0.5f to 1f, 1f to 0f)),
        "Z" to template(listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f)),
        "C" to template((0..12).map { i ->
            val angle = Math.toRadians((60 + i * 20).toDouble())
            (0.5f + 0.5f * kotlin.math.cos(angle).toFloat()) to
                (0.5f - 0.5f * kotlin.math.sin(angle).toFloat())
        }),
        "O" to template((0..16).map { i ->
            val angle = Math.toRadians((90 + i * 22.5))
            (0.5f + 0.5f * kotlin.math.cos(angle).toFloat()) to
                (0.5f - 0.5f * kotlin.math.sin(angle).toFloat())
        }),
        "S" to template((0..16).map { i ->
            val t = i / 16f
            (0.5f + 0.38f * kotlin.math.sin(t * Math.PI * 2).toFloat()) to t
        })
    )

    private fun resample(points: List<Pair<Float, Float>>, count: Int):
        List<Pair<Float, Float>> {
        if (points.size < 2) return points
        val lengths = mutableListOf(0f)
        var total = 0f
        for (i in 1 until points.size) {
            total += hypot(points[i].first - points[i - 1].first,
                points[i].second - points[i - 1].second)
            lengths.add(total)
        }
        if (total == 0f) return points
        val out = mutableListOf<Pair<Float, Float>>()
        var segment = 1
        for (i in 0 until count) {
            val target = total * i / (count - 1)
            while (segment < lengths.size - 1 && lengths[segment] < target) segment++
            val segmentLength = lengths[segment] - lengths[segment - 1]
            val fraction = if (segmentLength == 0f) 0f
                else (target - lengths[segment - 1]) / segmentLength
            val x = points[segment - 1].first +
                (points[segment].first - points[segment - 1].first) * fraction
            val y = points[segment - 1].second +
                (points[segment].second - points[segment - 1].second) * fraction
            out.add(x to y)
        }
        return out
    }

    private fun normalize(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val minX = points.minOf { it.first }
        val maxX = points.maxOf { it.first }
        val minY = points.minOf { it.second }
        val maxY = points.maxOf { it.second }
        val width = (maxX - minX).coerceAtLeast(1f)
        val height = (maxY - minY).coerceAtLeast(1f)
        return points.map { ((it.first - minX) / width) to ((it.second - minY) / height) }
    }

    fun recognize(points: List<Pair<Float, Float>>): String? {
        if (points.size < 8) return null
        val drawn = normalize(resample(points, 24))
        var bestLetter: String? = null
        var bestScore = Float.MAX_VALUE
        for ((letter, templatePoints) in TEMPLATES) {
            val template = normalize(resample(templatePoints, 24))
            var score = 0f
            for (i in drawn.indices) {
                score += hypot(drawn[i].first - template[i].first,
                    drawn[i].second - template[i].second)
            }
            score /= drawn.size
            if (score < bestScore) {
                bestScore = score
                bestLetter = letter
            }
        }
        return if (bestScore < 0.34f) bestLetter else null
    }
}
