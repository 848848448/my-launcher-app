package com.mylauncher.app

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Calendar

/** One home-screen / dock / folder entry. */
data class Item(
    var type: String = "app", // app | folder
    var pkg: String = "",
    var cls: String = "",
    var label: String = "",
    var folderName: String = "",
    var apps: MutableList<Item> = mutableListOf()
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("type", type); o.put("pkg", pkg); o.put("cls", cls)
        o.put("label", label); o.put("folder", folderName)
        val arr = JSONArray()
        for (a in apps) arr.put(a.toJson())
        o.put("apps", arr)
        return o
    }
    companion object {
        fun fromJson(o: JSONObject): Item {
            val it = Item(
                o.optString("type", "app"), o.optString("pkg"), o.optString("cls"),
                o.optString("label"), o.optString("folder")
            )
            val arr = o.optJSONArray("apps")
            if (arr != null) for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { child -> it.apps.add(fromJson(child)) }
            }
            return it
        }
        fun app(pkg: String, cls: String, label: String) = Item("app", pkg, cls, label)
    }
}

/**
 * All launcher settings and layout data, in one SharedPreferences file.
 * Key-based access so the settings screen can be generated from rows and so
 * presets / backup-restore are just key-value maps. No account, no network.
 */
object P {
    private const val FILE = "my_launcher"

    val DEF_I = mapOf(
        "cols" to 3, "rows" to 3, "drawerCols" to 4,
        "iconSize" to 68, "textSize" to 14, "dockCount" to 4,
        "accent" to Color.rgb(25, 167, 206),
        "labelColor" to Color.WHITE,
        "bgDim" to 0, "widgetHeight" to 170, "drawerTextSize" to 12
    )
    val DEF_B = mapOf(
        "showLabels" to true, "dock" to false, "dockLabels" to false,
        "searchBar" to false, "clockHeader" to false, "hebrewDate" to true,
        "qinHome" to true, "drawerButton" to true,
        "edgeBack" to true, "numberKeys" to false,
        "searchApps" to true, "searchContacts" to false, "searchSettings" to true,
        "recentRow" to false, "frequentRow" to false,
        "batteryHeader" to false, "quickButtons" to false,
        "hideStatusBar" to false, "fullscreen" to false,
        "xlText" to false, "highContrast" to false,
        "autoBackup" to false, "firstRunDone" to false,
        "vibrate" to true, "lockShortcut" to false
    )
    val DEF_S = mapOf(
        "preset" to "Qin",
        "searchPos" to "bottom", // top | bottom
        "clockStyle" to "digital", // digital | big | analog | minimal | none
        "dateFormat" to "EEE, MMM d",
        "bgStyle" to "wallpaper", // wallpaper | gradient_blue | gradient_dark | gradient_purple | gradient_sunset | color_black | color_white | color_blue
        "theme" to "system", // system | light | dark
        "indicator" to "dots", // dots | line | numbers | none
        "iconShape" to "squircle", // circle | squircle | square | teardrop | system
        "iconPack" to "",
        "drawerStyle" to "grid", // grid | list
        "drawerTab" to "all", // all | frequent | new
        "badgeStyle" to "dot", // dot | count | none
        "folderCover" to "grid", // grid | first | folder
        "pageTransition" to "slide", // slide | fade | cube | none
        "drawerAnim" to "slide", // slide | fade | none
        "gSwipeUp" to "extra", "gSwipeDown" to "notifications",
        "gDoubleTap" to "hidden", "gSwipeLeft" to "page", "gSwipeRight" to "page",
        "gPinch" to "drawer", "gBottomUp" to "drawer",
        "hidePinHash" to ""
    )

    fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    fun i(c: Context, k: String): Int = sp(c).getInt(k, DEF_I[k] ?: 0)
    fun b(c: Context, k: String): Boolean = sp(c).getBoolean(k, DEF_B[k] ?: false)
    fun s(c: Context, k: String): String = sp(c).getString(k, DEF_S[k] ?: "") ?: ""
    fun setI(c: Context, k: String, v: Int) { sp(c).edit().putInt(k, v).apply(); maybeBackup(c) }
    fun setB(c: Context, k: String, v: Boolean) { sp(c).edit().putBoolean(k, v).apply(); maybeBackup(c) }
    fun setS(c: Context, k: String, v: String) { sp(c).edit().putString(k, v).apply(); maybeBackup(c) }

    fun isDark(c: Context): Boolean = when (s(c, "theme")) {
        "dark" -> true
        "light" -> false
        else -> (c.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    // ----- home layout -----
    fun loadPages(c: Context): MutableList<MutableList<Item?>> {
        val raw = sp(c).getString("pages", null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val pages = mutableListOf<MutableList<Item?>>()
            for (p in 0 until arr.length()) {
                val pageArr = arr.optJSONArray(p) ?: JSONArray()
                val page = mutableListOf<Item?>()
                for (i in 0 until pageArr.length()) {
                    val o = pageArr.optJSONObject(i)
                    page.add(if (o == null) null else Item.fromJson(o))
                }
                pages.add(page)
            }
            pages
        } catch (e: Exception) { mutableListOf() }
    }

    fun savePages(c: Context, pages: List<List<Item?>>) {
        val arr = JSONArray()
        for (page in pages) {
            val pa = JSONArray()
            for (item in page) pa.put(item?.toJson() ?: JSONObject.NULL)
            arr.put(pa)
        }
        sp(c).edit().putString("pages", arr.toString()).apply()
        maybeBackup(c)
    }

    fun loadDock(c: Context): MutableList<Item> {
        val raw = sp(c).getString("dockItems", null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<Item>()
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(Item.fromJson(it)) }
            out
        } catch (e: Exception) { mutableListOf() }
    }

    fun saveDock(c: Context, dock: List<Item>) {
        val arr = JSONArray()
        for (item in dock) arr.put(item.toJson())
        sp(c).edit().putString("dockItems", arr.toString()).apply()
        maybeBackup(c)
    }

    /** Widget ids hosted in the widget area, in order. */
    fun widgetIds(c: Context): MutableList<Int> {
        val raw = sp(c).getString("widgetIds", "") ?: ""
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }.toMutableList()
    }
    fun saveWidgetIds(c: Context, ids: List<Int>) {
        sp(c).edit().putString("widgetIds", ids.joinToString(",")).apply()
    }

    // ----- small string maps (renames, hidden, scales, ...) -----
    fun map(c: Context, key: String): MutableMap<String, String> {
        val raw = sp(c).getString(key, null) ?: return mutableMapOf()
        return try {
            val o = JSONObject(raw)
            val out = mutableMapOf<String, String>()
            val keys = o.keys()
            while (keys.hasNext()) { val k = keys.next(); out[k] = o.optString(k) }
            out
        } catch (e: Exception) { mutableMapOf() }
    }
    fun saveMap(c: Context, key: String, m: Map<String, String>) {
        val o = JSONObject()
        for ((k, v) in m) o.put(k, v)
        sp(c).edit().putString(key, o.toString()).apply()
        maybeBackup(c)
    }
    fun mapPut(c: Context, key: String, k: String, v: String?) {
        val m = map(c, key)
        if (v == null) m.remove(k) else m[k] = v
        saveMap(c, key, m)
    }

    fun hidden(c: Context): MutableSet<String> =
        (sp(c).getStringSet("hiddenApps", emptySet()) ?: emptySet()).toMutableSet()
    fun hiddenFromLauncher(c: Context): Set<String> = hidden(c) + Extras.spaceApps(c, "hidden")

    fun saveHidden(c: Context, set: Set<String>) {
        sp(c).edit().putStringSet("hiddenApps", set).apply(); maybeBackup(c)
    }

    fun recordLaunch(c: Context, pkg: String) {
        val counts = map(c, "launchCounts")
        counts[pkg] = ((counts[pkg]?.toIntOrNull() ?: 0) + 1).toString()
        saveMap(c, "launchCounts", counts)
        val recents = (sp(c).getString("recents", "") ?: "")
            .split(",").filter { it.isNotEmpty() && it != pkg }.toMutableList()
        recents.add(0, pkg)
        sp(c).edit().putString("recents", recents.take(12).joinToString(",")).apply()
    }
    fun recents(c: Context): List<String> =
        (sp(c).getString("recents", "") ?: "").split(",").filter { it.isNotEmpty() }

    fun pinHash(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(("my-launcher:" + pin).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    // ----- backup / restore -----
    fun exportJson(c: Context): String {
        val root = JSONObject()
        root.put("app", "My Launcher")
        root.put("backupVersion", 1)
        val data = JSONObject()
        for ((k, v) in sp(c).all) {
            when (v) {
                is String, is Int, is Boolean -> data.put(k, v)
                is Set<*> -> data.put(k, JSONArray(v.map { it.toString() }))
            }
        }
        root.put("data", data)
        return root.toString(2)
    }

    fun importJson(c: Context, text: String): Boolean {
        return try {
            val root = JSONObject(text)
            val data = root.optJSONObject("data") ?: root
            val editor = sp(c).edit()
            val keys = data.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                when (val v = data.get(k)) {
                    is String -> editor.putString(k, v)
                    is Int -> editor.putInt(k, v)
                    is Boolean -> editor.putBoolean(k, v)
                    is JSONArray -> editor.putStringSet(
                        k, (0 until v.length()).map { v.optString(it) }.toSet())
                }
            }
            editor.apply()
            true
        } catch (e: Exception) { false }
    }

    private var lastBackupAt = 0L
    fun maybeBackup(c: Context) {
        try {
            if (!b(c, "autoBackup")) return
            val now = System.currentTimeMillis()
            if (now - lastBackupAt < 5000) return
            lastBackupAt = now
            val dir = c.getExternalFilesDir(null) ?: c.filesDir
            File(dir, "my-launcher-backup.json").writeText(exportJson(c))
        } catch (e: Exception) { /* backup is best-effort */ }
    }
}

/** A ready-made layout. Applying one sets the keys; everything stays editable. */
data class Preset(val name: String, val desc: String, val values: Map<String, Any>)

object Presets {
    val ALL: List<Preset> = listOf(
        Preset(
            "Qin",
            "Big clock with Gregorian and Hebrew date, 3 big buttons, then 3x3 pages of big icons. Made for Qin keypad phones.",
            mapOf(
                "qinHome" to true, "cols" to 3, "rows" to 3, "drawerCols" to 3,
                "iconSize" to 68, "textSize" to 14, "showLabels" to true,
                "dock" to false, "searchBar" to false, "clockHeader" to false,
                "clockStyle" to "big", "hebrewDate" to true,
                "dateFormat" to "yyyy-MM-dd EEE",
                "bgStyle" to "wallpaper", "theme" to "dark",
                "indicator" to "dots", "iconShape" to "squircle",
                "drawerStyle" to "grid", "drawerButton" to true,
                "numberKeys" to true, "badgeStyle" to "dot"
            )
        ),
        Preset(
            "Classic",
            "The familiar phone layout: 4x5 grid, dock, swipe up for all apps.",
            mapOf(
                "qinHome" to false, "cols" to 3, "rows" to 3, "drawerCols" to 4,
                "iconSize" to 48, "textSize" to 12, "showLabels" to true,
                "dock" to true, "dockCount" to 4, "searchBar" to true,
                "searchPos" to "bottom", "clockHeader" to true,
                "clockStyle" to "digital", "hebrewDate" to false,
                "bgStyle" to "wallpaper", "indicator" to "dots",
                "iconShape" to "squircle", "drawerStyle" to "grid"
            )
        ),
        Preset(
            "Pixel",
            "5x5 grid, round icons, search bar at the bottom, clock at a glance.",
            mapOf(
                "qinHome" to false, "cols" to 5, "rows" to 5, "drawerCols" to 5,
                "iconSize" to 44, "textSize" to 11, "showLabels" to true,
                "dock" to true, "dockCount" to 5, "searchBar" to true,
                "searchPos" to "bottom", "clockHeader" to true,
                "clockStyle" to "minimal", "bgStyle" to "wallpaper",
                "iconShape" to "circle", "indicator" to "dots",
                "drawerStyle" to "grid", "recentRow" to true
            )
        ),
        Preset(
            "Samsung",
            "4x5 grid, squircle icons, dock with an apps button, search on top.",
            mapOf(
                "qinHome" to false, "cols" to 3, "rows" to 3, "drawerCols" to 4,
                "iconSize" to 50, "textSize" to 12, "showLabels" to true,
                "dock" to true, "dockCount" to 4, "searchBar" to true,
                "searchPos" to "top", "clockHeader" to false,
                "bgStyle" to "wallpaper", "iconShape" to "squircle",
                "indicator" to "dots", "drawerStyle" to "grid",
                "drawerButton" to true
            )
        ),
        Preset(
            "Minimal",
            "Few big icons, no labels, no search bar. Calm and clean.",
            mapOf(
                "qinHome" to false, "cols" to 3, "rows" to 4, "drawerCols" to 4,
                "iconSize" to 64, "textSize" to 12, "showLabels" to false,
                "dock" to false, "searchBar" to false, "clockHeader" to true,
                "clockStyle" to "minimal", "bgStyle" to "gradient_dark",
                "iconShape" to "circle", "indicator" to "line",
                "drawerButton" to false
            )
        ),
        Preset(
            "Big Icons",
            "Huge icons and text, easy to see and tap. Great for accessibility.",
            mapOf(
                "qinHome" to false, "cols" to 3, "rows" to 4, "drawerCols" to 3,
                "iconSize" to 80, "textSize" to 16, "showLabels" to true,
                "dock" to true, "dockCount" to 3, "dockLabels" to true,
                "searchBar" to false, "clockHeader" to true,
                "clockStyle" to "big", "bgStyle" to "gradient_blue",
                "iconShape" to "squircle", "indicator" to "dots",
                "xlText" to true, "drawerStyle" to "list"
            )
        ),
        Preset(
            "Kids / Simple",
            "Very simple: 3x3 big icons with labels, no search, no clutter.",
            mapOf(
                "qinHome" to false, "cols" to 3, "rows" to 3, "drawerCols" to 3,
                "iconSize" to 76, "textSize" to 15, "showLabels" to true,
                "dock" to true, "dockCount" to 3, "dockLabels" to true,
                "searchBar" to false, "clockHeader" to false,
                "bgStyle" to "gradient_sunset", "iconShape" to "circle",
                "indicator" to "dots", "drawerButton" to true
            )
        ),
        Preset(
            "Compact",
            "Many small icons for power users: 6x7 grid, list drawer.",
            mapOf(
                "qinHome" to false, "cols" to 6, "rows" to 7, "drawerCols" to 6,
                "iconSize" to 42, "textSize" to 10, "showLabels" to true,
                "dock" to true, "dockCount" to 5, "searchBar" to true,
                "searchPos" to "top", "clockHeader" to false,
                "bgStyle" to "wallpaper", "iconShape" to "square",
                "indicator" to "line", "drawerStyle" to "list",
                "frequentRow" to true
            )
        ),
        Preset(
            "Elegant Dark",
            "Dark gradient, teardrop icons, analog clock, no labels in the dock.",
            mapOf(
                "qinHome" to false, "cols" to 3, "rows" to 3, "drawerCols" to 4,
                "iconSize" to 48, "textSize" to 11, "showLabels" to true,
                "dock" to true, "dockCount" to 4, "searchBar" to false,
                "clockHeader" to true, "clockStyle" to "analog",
                "bgStyle" to "gradient_purple", "theme" to "dark",
                "iconShape" to "teardrop", "indicator" to "line"
            )
        )
    )

    fun apply(c: Context, preset: Preset) {
        val editor = P.sp(c).edit()
        for ((k, v) in preset.values) {
            when (v) {
                is Int -> editor.putInt(k, v)
                is Boolean -> editor.putBoolean(k, v)
                is String -> editor.putString(k, v)
            }
        }
        editor.putString("preset", preset.name)
        editor.apply()
    }
}

/**
 * Real Hebrew (Jewish) calendar conversion, computed from the calendar
 * rules (molad, postponements, leap years, month lengths) - no lookup
 * tables of dates and no network. Day begins at midnight here, like most
 * phone widgets; the Hebrew day itself begins at sunset.
 */
object HebrewDate {
    private val MONTHS = arrayOf(
        "Tishrei", "Cheshvan", "Kislev", "Tevet", "Shevat", "Adar",
        "Nisan", "Iyar", "Sivan", "Tammuz", "Av", "Elul"
    )
    private val MONTHS_LEAP = arrayOf(
        "Tishrei", "Cheshvan", "Kislev", "Tevet", "Shevat", "Adar I", "Adar II",
        "Nisan", "Iyar", "Sivan", "Tammuz", "Av", "Elul"
    )

    fun format(cal: Calendar): String {
        val (day, month, year) = fromGregorian(
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
        return "$day $month, $year"
    }

    fun isLeap(year: Int): Boolean = ((7 * year + 1) % 19) < 7

    private fun elapsedDays(year: Int): Long {
        val months = (235L * year - 234) / 19
        val parts = 12084L + 13753L * months
        var day = 29L * months + parts / 25920L
        if ((3L * (day + 1)) % 7 < 3) day++
        return day
    }

    private fun newYearDay(year: Int): Long {
        val prev = elapsedDays(year - 1)
        val cur = elapsedDays(year)
        val next = elapsedDays(year + 1)
        val delay = when {
            next - cur == 356L -> 2L
            cur - prev == 382L -> 1L
            else -> 0L
        }
        return cur + delay
    }

    private fun monthLengths(year: Int): IntArray {
        val yearLength = (newYearDay(year + 1) - newYearDay(year)).toInt()
        val cheshvan = if (yearLength % 10 == 5) 30 else 29
        val kislev = if (yearLength % 10 == 3) 29 else 30
        return if (isLeap(year)) {
            intArrayOf(30, cheshvan, kislev, 29, 30, 30, 29, 30, 29, 30, 29, 30, 29)
        } else {
            intArrayOf(30, cheshvan, kislev, 29, 30, 29, 30, 29, 30, 29, 30, 29)
        }
    }

    /** Gregorian date to Julian Day Number. */
    private fun julianDay(y: Int, m: Int, d: Int): Long {
        val a = (14 - m) / 12
        val yy = y + 4800 - a
        val mm = m + 12 * a - 3
        return d + (153L * mm + 2) / 5 + 365L * yy + yy / 4 - yy / 100 + yy / 400 - 32045
    }

    fun fromGregorian(y: Int, m: Int, d: Int): Triple<Int, String, Int> {
        // Days since the Hebrew epoch (1 Tishrei of year 1 = JDN 347998).
        val days = julianDay(y, m, d) - 347998L
        var year = (days / 366).toInt() + 1
        while (newYearDay(year + 1) <= days) year++
        while (newYearDay(year) > days) year--
        var offset = (days - newYearDay(year)).toInt()
        val lengths = monthLengths(year)
        val names = if (isLeap(year)) MONTHS_LEAP else MONTHS
        var month = 0
        while (month < lengths.size - 1 && offset >= lengths[month]) {
            offset -= lengths[month]
            month++
        }
        return Triple(offset + 1, names[month], year)
    }
}
