package com.mylauncher.app

import android.accessibilityservice.AccessibilityService
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import java.io.File
import java.io.FileNotFoundException

/**
 * Optional notification badges. Only runs if the user grants notification
 * access in system settings; it only counts notifications per app and
 * never reads or sends their contents anywhere.
 */
class BadgeListenerService : NotificationListenerService() {
    companion object {
        const val ACTION_BADGES_CHANGED = "com.mylauncher.app.BADGES_CHANGED"
        @Volatile var counts: Map<String, Int> = emptyMap()
        @Volatile var connected = false
    }

    override fun onListenerConnected() {
        connected = true
        refresh()
    }

    override fun onListenerDisconnected() {
        connected = false
        counts = emptyMap()
        broadcast()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        try {
            val map = HashMap<String, Int>()
            for (sbn in activeNotifications ?: emptyArray()) {
                if (sbn.isOngoing) continue
                val pkg = sbn.packageName ?: continue
                val number = sbn.notification?.number ?: 0
                map[pkg] = (map[pkg] ?: 0) + if (number > 0) number else 1
            }
            counts = map
        } catch (e: Exception) {
            counts = emptyMap()
        }
        broadcast()
    }

    private fun broadcast() {
        try {
            sendBroadcast(Intent(ACTION_BADGES_CHANGED).setPackage(packageName))
        } catch (e: Exception) { /* ignore */ }
    }
}

/**
 * Optional double-tap-to-lock. Android only lets an app lock the screen
 * through an accessibility service the user explicitly enables
 * (GLOBAL_ACTION_LOCK_SCREEN, Android 9+). This service reads nothing:
 * window-content access is off in its config, and it only acts when the
 * launcher asks it to lock.
 */
class LockAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: LockAccessibilityService? = null
        fun lockNow(): Boolean {
            val service = instance ?: return false
            if (Build.VERSION.SDK_INT < 28) return false
            return try {
                service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            } catch (e: Exception) { false }
        }
        fun isEnabled(c: Context): Boolean {
            return try {
                val enabled = android.provider.Settings.Secure.getString(
                    c.contentResolver,
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                enabled.split(':').any {
                    it.equals("${c.packageName}/.LockAccessibilityService", true) ||
                        it.equals("${c.packageName}/${LockAccessibilityService::class.java.name}", true)
                }
            } catch (e: Exception) { false }
        }
    }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean {
        if (instance == this) instance = null
        return super.onUnbind(intent)
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* reads nothing */ }
    override fun onInterrupt() { /* nothing */ }
}

/**
 * Serves the downloaded update APK from the app cache to the system
 * package installer (a tiny stand-in for FileProvider, since this app
 * uses no AndroidX). Only files inside the cache updates folder are
 * exposed, and only to apps the system grants the URI to.
 */
class UpdateFileProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    private fun fileFor(uri: Uri): File {
        val name = uri.lastPathSegment ?: throw FileNotFoundException("No file")
        if (name.contains("/") || name.contains("..")) {
            throw FileNotFoundException("Bad name")
        }
        val ctx = context ?: throw FileNotFoundException("No context")
        return File(File(ctx.cacheDir, "updates"), name)
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = fileFor(uri)
        if (!file.exists()) throw FileNotFoundException(file.absolutePath)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "application/vnd.android.package-archive"
    override fun query(uri: Uri, projection: Array<out String>?,
                       selection: String?, selectionArgs: Array<out String>?,
                       sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?,
                        selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int = 0

    companion object {
        fun uriFor(c: Context, file: File): Uri =
            Uri.parse("content://com.mylauncher.app.files/${file.name}")
    }
}
