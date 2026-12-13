package com.mylauncher.app

import android.app.Activity
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.widget.Toast
import java.io.File

/** A launchable app. */
data class AppInfo(
    val pkg: String,
    val cls: String,
    val label: String,
    val firstInstall: Long = 0L
) {
    fun toItem() = Item.app(pkg, cls, label)
}

/**
 * Installed-app discovery, icon loading (with a memory cache, custom icons
 * and standard icon packs), launching and system intents. Plain framework
 * APIs only, so it stays light on low-RAM phones.
 */
object Apps {
    @Volatile private var cache: List<AppInfo>? = null
    private val iconCache = LruCache<String, Bitmap>(120)
    private var iconPackMap: Map<String, String>? = null
    private var iconPackLoadedFor: String? = null
    var torchOn = false

    fun load(c: Context, force: Boolean = false): List<AppInfo> {
        cache?.let { if (!force) return it }
        val pm = c.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(intent, 0)
        } catch (e: Exception) { emptyList() }
        val seen = HashSet<String>()
        val out = mutableListOf<AppInfo>()
        for (ri in resolved) {
            val pkg = ri.activityInfo.packageName
            val cls = ri.activityInfo.name
            if (pkg == c.packageName) continue
            if (!seen.add(pkg)) continue
            val label = try { ri.loadLabel(pm).toString() } catch (e: Exception) { pkg }
            out.add(AppInfo(pkg, cls, label))
        }
        out.sortBy { it.label.lowercase() }
        cache = out
        return out
    }

    fun invalidate() { cache = null; iconCache.evictAll(); iconPackMap = null }

    fun byPkg(c: Context, pkg: String): AppInfo? =
        load(c).firstOrNull { it.pkg == pkg }

    fun displayLabel(c: Context, item: Item): String {
        val renamed = P.map(c, "renames")[item.pkg]
        if (!renamed.isNullOrEmpty()) return renamed
        if (item.label.isNotEmpty()) return item.label
        return byPkg(c, item.pkg)?.label ?: item.pkg
    }

    // ----- icons -----
    private fun drawnIcon(bg: Int, fg: Int, glyph: String): Bitmap { val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); val cv = Canvas(bmp); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); p.color = bg; cv.drawRoundRect(android.graphics.RectF(0f, 0f, 192f, 192f), 48f, 48f, p); p.color = fg; p.textSize = 104f; p.typeface = android.graphics.Typeface.DEFAULT_BOLD; p.textAlign = android.graphics.Paint.Align.CENTER; val m = p.fontMetrics; cv.drawText(glyph, 96f, 96f - (m.ascent + m.descent) / 2f, p); return bmp } private fun iconForIntent(c: Context, intent: Intent): Bitmap? { return try { val ri = c.packageManager.resolveActivity(intent, 0) ?: return null; if (ri.activityInfo.packageName == "android") return null; drawableToBitmap(ri.loadIcon(c.packageManager), 192) } catch (e: Exception) { null } } private fun iconForLabel(c: Context, words: List<String>): Bitmap? { val app = load(c).firstOrNull { a -> words.any { a.label.contains(it, ignoreCase = true) } } ?: return null; return icon(c, app.pkg, app.cls, 192) } fun specialIcon(c: Context, pkg: String): Bitmap? { return when (pkg) { "special:messages" -> iconForIntent(c, Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.APP_MESSAGING")) ?: iconForIntent(c, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))) ?: iconForLabel(c, listOf("Messages", "Messaging", "SMS")) ?: drawnIcon(android.graphics.Color.WHITE, android.graphics.Color.rgb(25, 120, 220), "\u2709") ; "special:calllog" -> iconForIntent(c, Intent(Intent.ACTION_VIEW, Uri.parse("content://call_log/calls"))) ?: iconForIntent(c, Intent(Intent.ACTION_DIAL)) ?: iconForLabel(c, listOf("Phone", "Call")) ?: drawnIcon(android.graphics.Color.rgb(0, 168, 150), android.graphics.Color.WHITE, "\u260E") ; "special:contacts" -> iconForIntent(c, Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.APP_CONTACTS")) ?: iconForIntent(c, Intent(Intent.ACTION_VIEW, Uri.parse("content://contacts/people/"))) ?: iconForLabel(c, listOf("Contacts", "People")) ?: drawnIcon(android.graphics.Color.WHITE, android.graphics.Color.rgb(25, 120, 220), "\uD83D\uDC64") ; "special:dialer" -> iconForIntent(c, Intent(Intent.ACTION_DIAL)) ?: iconForLabel(c, listOf("Phone", "Dialer")) ?: drawnIcon(android.graphics.Color.rgb(0, 168, 150), android.graphics.Color.WHITE, "\u260E") ; "special:camera" -> iconForIntent(c, Intent(MediaStore.ACTION_IMAGE_CAPTURE)) ?: iconForLabel(c, listOf("Camera")) ?: drawnIcon(android.graphics.Color.rgb(40, 44, 52), android.graphics.Color.WHITE, "\uD83D\uDCF7") ; "special:settings" -> iconForIntent(c, Intent(Settings.ACTION_SETTINGS)) ?: iconForLabel(c, listOf("Settings")) ?: drawnIcon(android.graphics.Color.rgb(90, 100, 115), android.graphics.Color.WHITE, "\u2699") ; "special:flashlight" -> drawnIcon(android.graphics.Color.rgb(245, 180, 30), android.graphics.Color.WHITE, "\uD83D\uDD26") ; else -> null } } fun icon(c: Context, pkg: String, cls: String, sizePx: Int): Bitmap? {
        if (pkg.startsWith("special:")) return specialIcon(c, pkg)?.let { if (it.width == sizePx) it else Bitmap.createScaledBitmap(it, sizePx, sizePx, true) }; val key = pkg + "/" + cls + "/" + sizePx + "/" + P.s(c, "iconPack")
        iconCache.get(key)?.let { return it }
        var bmp: Bitmap? = null
        // 1. Custom icon chosen from the gallery.
        val customPath = P.map(c, "customIcons")[pkg]
        if (!customPath.isNullOrEmpty()) {
            bmp = try {
                val raw = BitmapFactory.decodeFile(customPath)
                if (raw != null) Bitmap.createScaledBitmap(raw, sizePx, sizePx, true) else null
            } catch (e: Exception) { null }
        }
        // 2. Icon pack (standard appfilter.xml format).
        if (bmp == null) bmp = iconFromPack(c, pkg, cls, sizePx)
        // 3. The app's own icon.
        if (bmp == null) {
            bmp = try {
                val drawable = if (cls.isNotEmpty()) {
                    c.packageManager.getActivityIcon(ComponentName(pkg, cls))
                } else {
                    c.packageManager.getApplicationIcon(pkg)
                }
                drawableToBitmap(drawable, sizePx)
            } catch (e: Exception) { null }
        }
        if (bmp != null) iconCache.put(key, bmp)
        return bmp
    }

    fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bmp
    }

    /** Installed icon packs: package to label. */
    fun iconPacks(c: Context): List<Pair<String, String>> {
        val pm = c.packageManager
        val found = LinkedHashMap<String, String>()
        for (action in listOf("org.adw.launcher.THEMES", "com.gau.go.launcherex.theme")) {
            try {
                for (ri in pm.queryIntentActivities(Intent(action), 0)) {
                    found[ri.activityInfo.packageName] =
                        ri.loadLabel(pm).toString()
                }
            } catch (e: Exception) { /* no packs for this action */ }
        }
        return found.entries.map { it.key to it.value }.sortedBy { it.second.lowercase() }
    }

    private fun loadIconPackMap(c: Context, packPkg: String): Map<String, String> {
        if (iconPackLoadedFor == packPkg) iconPackMap?.let { return it }
        val map = HashMap<String, String>()
        try {
            val res = c.packageManager.getResourcesForApplication(packPkg)
            val id = res.getIdentifier("appfilter", "xml", packPkg)
            if (id != 0) {
                val parser = res.getXml(id)
                var event = parser.eventType
                while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    if (event == org.xmlpull.v1.XmlPullParser.START_TAG &&
                        parser.name == "item"
                    ) {
                        val component = parser.getAttributeValue(null, "component") ?: ""
                        val drawable = parser.getAttributeValue(null, "drawable") ?: ""
                        // ComponentInfo{com.example/com.example.Main}
                        val inner = component.substringAfter("{").substringBefore("}")
                        if (inner.contains("/") && drawable.isNotEmpty()) {
                            map[inner] = drawable
                        }
                    }
                    event = parser.next()
                }
            }
        } catch (e: Exception) { /* broken pack: fall back to app icons */ }
        iconPackMap = map
        iconPackLoadedFor = packPkg
        return map
    }

    private fun iconFromPack(c: Context, pkg: String, cls: String, sizePx: Int): Bitmap? {
        val packPkg = P.s(c, "iconPack")
        if (packPkg.isEmpty()) return null
        return try {
            val map = loadIconPackMap(c, packPkg)
            val drawableName = map["$pkg/$cls"] ?: map.entries
                .firstOrNull { it.key.startsWith("$pkg/") }?.value ?: return null
            val res = c.packageManager.getResourcesForApplication(packPkg)
            val id = res.getIdentifier(drawableName, "drawable", packPkg)
            if (id == 0) return null
            val drawable = res.getDrawable(id, null) ?: return null
            drawableToBitmap(drawable, sizePx)
        } catch (e: Exception) { null }
    }

    // ----- launching -----
    fun launch(c: Context, item: Item): Boolean {
        if (item.type == "folder") return false
        return launchPkg(c, item.pkg, item.cls)
    }

    fun launchPkg(c: Context, pkg: String, cls: String = ""): Boolean {
        try {
            when (pkg) {
                "special:messages" -> {
                    if (openDefaultApp(c, Intent(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_APP_MESSAGING),
                            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))) return true
                    return showLaunchError(c)
                }
                "special:calllog" -> {
                    if (openDefaultApp(c, Intent(Intent.ACTION_VIEW)
                            .setDataAndType(Uri.parse("content://call_log/calls"), "vnd.android.cursor.dir/calls"))) return true
                    Toast.makeText(c, "Call history isn’t available directly. Opening Phone.",
                        Toast.LENGTH_SHORT).show()
                    return openDefaultApp(c, Intent(Intent.ACTION_DIAL)) || showLaunchError(c)
                }
                "special:dialer" -> {
                    return openDefaultApp(c, Intent(Intent.ACTION_DIAL)) || showLaunchError(c)
                }
                "special:camera" -> {
                    c.startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true
                }
                "special:flashlight" -> { toggleTorch(c); return true }
                "special:settings" -> {
                    c.startActivity(Intent(Settings.ACTION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true
                }
                "special:contacts" -> {
                    return openDefaultApp(c, Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_APP_CONTACTS),
                        Intent(Intent.ACTION_VIEW, android.provider.ContactsContract.Contacts.CONTENT_URI)) ||
                        showLaunchError(c)
                }
            }
            val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            if (cls.isNotEmpty() && openDefaultApp(c, Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName(pkg, cls)).addFlags(flags))) {
                P.recordLaunch(c, pkg)
                return true
            }
            // Existing home shortcuts can retain an old activity name after an app update.
            val fallback = c.packageManager.getLaunchIntentForPackage(pkg)
            if (fallback != null && openDefaultApp(c, fallback.addFlags(flags))) {
                P.recordLaunch(c, pkg)
                return true
            }
        } catch (e: Exception) { /* report below */ }
        return showLaunchError(c)
    }

    private fun openDefaultApp(c: Context, vararg intents: Intent): Boolean {
        for (intent in intents) {
            try {
                c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: android.content.ActivityNotFoundException) { /* try the next option */ }
            catch (e: SecurityException) { /* try the next option */ }
        }
        return false
    }

    private fun showLaunchError(c: Context): Boolean {
        Toast.makeText(c, "Could not open this app", Toast.LENGTH_SHORT).show()
        return false
    }

    fun toggleTorch(c: Context) {
        try {
            val cm = c.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull { camId ->
                val chars = cm.getCameraCharacteristics(camId)
                chars.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: cm.cameraIdList.firstOrNull() ?: return
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
            Toast.makeText(c, if (torchOn) "Flashlight on" else "Flashlight off",
                Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(c, "Flashlight is not available", Toast.LENGTH_SHORT).show()
        }
    }

    fun openAppInfo(c: Context, pkg: String) {
        try {
            c.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) { /* ignore */ }
    }

    fun uninstall(c: Context, pkg: String) {
        try {
            c.startActivity(
                Intent(Intent.ACTION_DELETE).setData(Uri.parse("package:$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) { /* ignore */ }
    }

    /** Long-press app shortcuts (the ones apps publish), Android 7.1+. */
    fun shortcuts(c: Context, pkg: String): List<ShortcutInfo> {
        if (Build.VERSION.SDK_INT < 25) return emptyList()
        return try {
            val launcherApps = c.getSystemService(Context.LAUNCHER_APPS_SERVICE)
                as LauncherApps
            if (!launcherApps.hasShortcutHostPermission()) return emptyList()
            val query = LauncherApps.ShortcutQuery()
                .setPackage(pkg)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            launcherApps.getShortcuts(query, Process.myUserHandle()) ?: emptyList()
        } catch (e: Exception) { emptyList() }
    }

    fun startShortcut(c: Context, shortcut: ShortcutInfo) {
        if (Build.VERSION.SDK_INT < 25) return
        try {
            val launcherApps = c.getSystemService(Context.LAUNCHER_APPS_SERVICE)
                as LauncherApps
            launcherApps.startShortcut(shortcut, null, null)
            P.recordLaunch(c, shortcut.`package`)
        } catch (e: Exception) {
            Toast.makeText(c, "Could not open this shortcut", Toast.LENGTH_SHORT).show()
        }
    }

    // ----- default launcher -----
    fun isDefaultLauncher(c: Context): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = c.packageManager.resolveActivity(intent, 0)
            resolved?.activityInfo?.packageName == c.packageName
        } catch (e: Exception) { false }
    }

    /** Ask Android to make My Launcher the home app (role request on
     *  Android 10+, home settings screen on older versions). */
    fun requestDefaultLauncher(activity: Activity) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val roleManager = activity.getSystemService(RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
                    !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
                ) {
                    activity.startActivityForResult(
                        roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME), 4711)
                    return
                }
            }
            activity.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (e: Exception) {
            try {
                activity.startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (ignored: Exception) { /* ignore */ }
        }
    }

    // ----- finding the usual apps for a first-run layout -----
    private fun resolvePkg(c: Context, intent: Intent): AppInfo? {
        return try {
            val ri = c.packageManager.resolveActivity(intent, 0) ?: return null
            val pkg = ri.activityInfo.packageName
            if (pkg == "android") return null
            byPkg(c, pkg) ?: AppInfo(pkg, ri.activityInfo.name,
                ri.loadLabel(c.packageManager).toString())
        } catch (e: Exception) { null }
    }

    fun findPhone(c: Context): AppInfo? =
        resolvePkg(c, Intent(Intent.ACTION_DIAL))
    fun findMessages(c: Context): AppInfo? {
        val smsPkg = try {
            android.provider.Telephony.Sms.getDefaultSmsPackage(c)
        } catch (e: Exception) { null }
        if (!smsPkg.isNullOrEmpty()) byPkg(c, smsPkg)?.let { return it }
        return resolvePkg(c, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
    }
    fun findContacts(c: Context): AppInfo? =
        resolvePkg(c, Intent(Intent.ACTION_VIEW)
            .setData(Uri.parse("content://contacts/people/")))
    fun findCamera(c: Context): AppInfo? =
        resolvePkg(c, Intent(MediaStore.ACTION_IMAGE_CAPTURE))
    fun findBrowser(c: Context): AppInfo? =
        resolvePkg(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")))
    fun findClock(c: Context): AppInfo? =
        resolvePkg(c, Intent("android.intent.action.SHOW_ALARMS"))
    fun findCalendar(c: Context): AppInfo? =
        resolvePkg(c, Intent(Intent.ACTION_VIEW)
            .setData(Uri.parse("content://com.android.calendar/time")))
    fun findGallery(c: Context): AppInfo? =
        resolvePkg(c, Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://media/external/images/media"), "image/*"))
    fun findSettings(c: Context): AppInfo? =
        resolvePkg(c, Intent(Settings.ACTION_SETTINGS))
    fun findByLabel(c: Context, vararg words: String): AppInfo? {
        val apps = load(c)
        for (word in words) {
            apps.firstOrNull { it.label.equals(word, ignoreCase = true) }?.let { return it }
        }
        for (word in words) {
            apps.firstOrNull { it.label.contains(word, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    fun saveCustomIcon(c: Context, pkg: String, bmp: Bitmap): String? {
        return try {
            val dir = File(c.filesDir, "custom_icons")
            dir.mkdirs()
            val file = File(dir, pkg.replace('.', '_') + ".png")
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            iconCache.evictAll()
            file.absolutePath
        } catch (e: Exception) { null }
    }
}
