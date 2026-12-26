package com.vex.hyperisland

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Turns system notifications into island content.
 *
 * The listener is the *only* component allowed to build the [ComponentName]
 * that `MediaSessionManager.getActiveSessions` needs, which is why
 * [HyperMediaController] is owned here rather than by the accessibility
 * service — one permission grant powers both notification mirroring and media
 * controls.
 *
 * Noise control matters more than coverage: group summaries, ongoing system
 * toasts, our own notifications and anything from the app already on screen are
 * dropped before they reach the island.
 */
class HyperNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaController: HyperMediaController? = null

    private var connected = false

    /** Settings snapshot, mirrored from DataStore so callbacks stay synchronous. */
    @Volatile
    private var settings: IslandSettings = IslandSettings()

    private val mainHandler = Handler(Looper.getMainLooper())

    /** Last mirrored notification, so a re-post of the same key is ignored. */
    private var lastPostedKey: String = ""
    private var lastPostedAt: Long = 0L

    /** Drops the mirrored notification once nobody is looking at it any more. */
    private val expireNotification = Runnable { IslandStateManager.clearNotification() }

    /* -------------------------------------------------------------- lifecycle */

    override fun onCreate() {
        super.onCreate()
        val preferences = IslandPreferences(applicationContext)

        val controller = HyperMediaController(
            context = applicationContext,
            scope = scope,
            isEnabled = { settings.mediaEnabled },
            autoExpand = { settings.autoExpand },
        )
        mediaController = controller

        scope.launch {
            preferences.settings.collect { updated ->
                val mediaWasEnabled = settings.mediaEnabled
                settings = updated
                if (updated.mediaEnabled != mediaWasEnabled && connected) {
                    if (updated.mediaEnabled) controller.refresh() else controller.clear()
                }
                if (!updated.notificationsEnabled) IslandStateManager.clearNotification()
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        instance = this
        mediaController?.start()
        // Repaint anything that arrived while we were disconnected.
        activeNotifications?.forEach { handlePosted(it) }
    }

    override fun onListenerDisconnected() {
        connected = false
        instance = null
        mainHandler.removeCallbacks(expireNotification)
        mediaController?.stop()
        IslandStateManager.clearNotification()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(expireNotification)
        mediaController?.stop()
        mediaController = null
        connected = false
        instance = null
        scope.cancel()
        super.onDestroy()
    }

    /* ----------------------------------------------------------- notifications */

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || !connected) return
        if (!settings.notificationsEnabled) return
        handlePosted(sbn)
    }

    private fun handlePosted(sbn: StatusBarNotification) {
        if (!isWorthMirroring(sbn)) return
        val snapshot = build(sbn) ?: return

        lastPostedKey = sbn.key
        lastPostedAt = System.currentTimeMillis()
        IslandStateManager.onNotification(snapshot, expanded = settings.autoExpand)

        // Notifications linger in the compact pill, then fall back to whatever
        // else is live (media, charging) instead of sticking around forever.
        mainHandler.removeCallbacks(expireNotification)
        mainHandler.postDelayed(expireNotification, IslandStateManager.NOTIFICATION_LINGER_MS)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val current = IslandStateManager.current.notification ?: return
        if (current.key != sbn.key) return

        mainHandler.removeCallbacks(expireNotification)
        IslandStateManager.clearNotification()
    }

    /* -------------------------------------------------------------- filtering */

    /**
     * Decides whether a notification deserves the island.
     *
     * Rejected: group summaries (their children carry the real content),
     * ongoing noise, our own notifications, the app already on screen, and
     * anything that carries neither text nor progress.
     */
    private fun isWorthMirroring(sbn: StatusBarNotification): Boolean {
        val notification = sbn.notification
        if (sbn.packageName == packageName) return false
        if (sbn.isOngoing && !isUsefulOngoing(notification)) return false
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return false

        // Never mirror the app the user is already looking at.
        if (sbn.packageName == foregroundPackage) return false

        // Already mirrored and unchanged (e.g. re-posted on group update).
        if (sbn.key == lastPostedKey && System.currentTimeMillis() - lastPostedAt < REPOST_WINDOW_MS) {
            return false
        }

        val extras = notification.extras ?: return false
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()

        if (title.isBlank() && text.isBlank() && !hasProgress(notification)) return false
        return true
    }

    /** True for ongoing notifications that carry something worth mirroring. */
    private fun isUsefulOngoing(notification: Notification): Boolean {
        if (hasProgress(notification)) return true
        if (notification.extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) == true) return true
        return notification.category == Notification.CATEGORY_STOPWATCH ||
            notification.category == Notification.CATEGORY_CALL ||
            notification.category == Notification.CATEGORY_NAVIGATION
    }

    private fun hasProgress(notification: Notification): Boolean {
        val max = notification.extras?.getInt(Notification.EXTRA_PROGRESS_MAX, 0) ?: 0
        return max > 0
    }

    /* --------------------------------------------------------------- snapshot */

    private fun build(sbn: StatusBarNotification): IslandNotification? {
        val notification = sbn.notification
        val extras = notification.extras ?: return null

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()

        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progress = if (max > 0) {
            val value = extras.getInt(Notification.EXTRA_PROGRESS, 0)
            ((value * 100f) / max).toInt().coerceIn(0, 100)
        } else {
            -1
        }

        // Timers are flagged with EXTRA_SHOW_CHRONOMETER; the platform stores
        // their base under EXTRA_CHRONOMETER_BASE, which is hidden, so the key
        // is read by name.
        val chronometerBase = if (extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)) {
            extras.getLong(EXTRA_CHRONOMETER_BASE, 0L)
        } else {
            0L
        }

        return IslandNotification(
            key = sbn.key,
            packageName = sbn.packageName.orEmpty(),
            appLabel = labelFor(sbn.packageName.orEmpty()),
            title = title,
            text = text,
            icon = notification.smallIcon?.let { loadIcon(it) },
            actions = notification.actions?.map { action ->
                IslandNotificationAction(
                    title = action.title?.toString().orEmpty(),
                    intent = action.actionIntent,
                )
            }.orEmpty(),
            contentIntent = notification.contentIntent,
            progress = progress,
            chronometerBase = chronometerBase,
        )
    }

    /** Decodes a notification small icon (adaptive icons included) to a bitmap. */
    private fun loadIcon(icon: Icon): Bitmap? = try {
        when (val drawable = icon.loadDrawable(this)) {
            null -> null
            is BitmapDrawable -> drawable.bitmap
            else -> Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
                .also { bmp ->
                    val canvas = Canvas(bmp)
                    drawable.setBounds(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
                    drawable.draw(canvas)
                }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Unable to decode notification icon", t)
        null
    }

    private fun labelFor(packageName: String): String = try {
        val pm = packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (t: Throwable) {
        packageName
    }

    companion object {
        private const val TAG = "HyperIsland"
        private const val ICON_SIZE_PX = 96

        /** A notification re-posted inside this window is treated as a duplicate. */
        private const val REPOST_WINDOW_MS = 750L

        /** Hidden Extras key holding a chronometer notification's base time. */
        private const val EXTRA_CHRONOMETER_BASE = "android.chronometerBase"

        /**
         * Active listener instance while connected; null otherwise.
         *
         * Written by the listener's own lifecycle callbacks, read by the
         * accessibility service, so it is deliberately not `private set`.
         */
        @Volatile
        var instance: HyperNotificationListener? = null

        /**
         * Package of the app currently in the foreground. Written by the
         * accessibility service (it sees window changes) and read here so we do
         * not mirror a notification the user is already looking at.
         */
        @Volatile
        internal var foregroundPackage: String? = null

        /** ComponentName of this listener — the key to active media sessions. */
        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, HyperNotificationListener::class.java)

        /**
         * Forwards a transport control from the island to the mirrored session.
         *
         * The accessibility service (which owns the window) calls this rather
         * than holding its own controller, so there is exactly one media
         * callback registered for the app.
         *
         * @return true when a live session accepted the action.
         */
        fun dispatchMedia(action: IslandMediaAction): Boolean {
            val controller = instance?.mediaController ?: return false
            controller.dispatch(action)
            return true
        }
    }
}
