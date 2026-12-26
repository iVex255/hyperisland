package com.vex.hyperisland

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Region
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * The core of HyperIsland: an accessibility service that owns a single
 * `TYPE_ACCESSIBILITY_OVERLAY` window containing a Compose island.
 *
 * Responsibilities:
 *  - attach / detach the Compose window as [IslandState] becomes visible,
 *  - size that window once — it is a fixed, fully transparent container, so
 *    opening and closing the card is a pure Compose animation (see
 *    [buildLayoutParams] for why the window is never resized),
 *  - restrict the touchable region to what is actually drawn, so the invisible
 *    part of the container never swallows touches meant for the app below,
 *  - listen for charging events so the island can react to the plug.
 */
class HyperIslandAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var preferences: IslandPreferences

    private var islandView: IslandOverlayHost? = null

    /** Latest persisted geometry, mirrored from DataStore. */
    private var currentSettings: IslandSettings = IslandSettings()

    private var receiverRegistered = false

    /** True while the island window is currently on screen. */
    private var windowAttached = false

    /**
     * The params the window was added with.
     *
     * Kept because the touchable region has to be written into the very same
     * params object for `updateViewLayout` to carry it, and because every other
     * field must stay put: the window's size and position never change after
     * [attachWindow].
     */
    private var appliedParams: WindowManager.LayoutParams? = null

    /**
     * Dynamic receiver for power/battery events. Registered in
     * [onServiceConnected] and unregistered in [onDestroy] so it never leaks.
     */
    private val chargingReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!currentSettings.chargingEnabled) return

            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    // Plug: read the sticky battery intent for the live level and
                    // auto-expand when the user asked for it.
                    val sticky = currentBatteryIntent()
                    val percent = sticky?.batteryPercent()?.takeIf { it > 0 }
                        ?: currentBatteryPercent()
                    IslandStateManager.onBatteryEvent(
                        percent = percent,
                        charging = true,
                        expanded = currentSettings.autoExpand,
                    )
                }

                Intent.ACTION_POWER_DISCONNECTED -> {
                    IslandStateManager.onBatteryEvent(
                        percent = currentBatteryPercent(),
                        charging = false,
                    )
                }

                Intent.ACTION_BATTERY_CHANGED -> {
                    IslandStateManager.onBatteryIntent(intent, expanded = false)
                }
            }
        }
    }

    /* ------------------------------------------------------------ lifecycle */

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        preferences = IslandPreferences(applicationContext)

        registerChargingReceiver()
        observeSettings()
        observeState()

        // Seed the island from the sticky battery broadcast so it appears the
        // moment the service is enabled while plugged in.
        val sticky = registerReceiver(null, batteryIntentFilter())
        if (sticky != null && currentSettings.chargingEnabled) {
            IslandStateManager.onBatteryIntent(sticky, expanded = false)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        // Track the foreground app so the notification listener can skip
        // mirroring anything the user can already see on screen.
        val packageName = event.packageName?.toString() ?: return
        if (packageName == this.packageName) return
        HyperNotificationListener.foregroundPackage = packageName
    }

    override fun onInterrupt() {
        // Nothing to interrupt; the island is purely event driven.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        unregisterChargingReceiver()
        detachWindow()
        IslandStateManager.hide()
        IslandStateManager.invalidateBatteryCache()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        unregisterChargingReceiver()
        detachWindow()
        islandView?.dispose()
        islandView = null
        isRunning = false
        scope.cancel()
        super.onDestroy()
    }

    /* -------------------------------------------------------------- observe */

    /**
     * Keeps the window geometry in sync with settings.
     *
     * A settings edit is the one moment the window does have to change size (a
     * wider pill or a lower offset means a taller container), and it happens
     * long after any animation, so re-adding the window is acceptable here.
     */
    private fun observeSettings() {
        scope.launch {
            preferences.settings.collect { settings ->
                if (settings != currentSettings) {
                    currentSettings = settings
                    reattachWindow()
                }
            }
        }
    }

    /**
     * Attaches / detaches the window as the island state changes.
     *
     * Nothing is relaid out here: the window keeps one fixed geometry for its
     * whole lifetime, and the only thing that follows the state is which part
     * of it accepts touches. That is what removes the resize stutter — a
     * `updateViewLayout` per frame would make the WindowManager re-measure and
     * re-composite the surface underneath the animation.
     */
    private fun observeState() {
        scope.launch {
            IslandStateManager.state.collect { state ->
                if (state.isVisible) {
                    if (!windowAttached) attachWindow()
                    updateTouchableRegion(state)
                } else if (windowAttached) {
                    detachWindow()
                }
            }
        }
    }

    /* --------------------------------------------------------------- window */

    /**
     * The one and only geometry the overlay window ever uses.
     *
     * It is a fixed, fully transparent container that is wide enough for the
     * expanded card and tall enough for both the card and the split bubble that
     * hangs off it. The island itself is drawn at the top-centre of it and
     * everything else stays empty, which means:
     *
     *  - opening / closing the card never touches the WindowManager, so the
     *    geometry animation is a plain Compose spring with no relayout, no
     *    surface resize and therefore no stutter;
     *  - the compact pill keeps the same screen position it had before,
     *    because the compact layout is anchored to the top of the container and
     *    follows [IslandSettings.yOffset] — the container simply extends below
     *    it (and slightly to the sides, for the split bubble);
     *  - the container is transparent and never focused, so it cannot change
     *    what the app underneath looks like.
     *
     * The invisible remainder is kept from stealing touches by
     * [updateTouchableRegion].
     */
    @SuppressLint("RtlHardcoded")
    private fun buildLayoutParams(): WindowManager.LayoutParams {
        val metrics = resources.displayMetrics

        return WindowManager.LayoutParams().apply {
            type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            format = PixelFormat.TRANSLUCENT
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL

            // Draw over the camera cutout instead of being pushed below it.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }

            // Full screen width, so the expanded card is never clipped and its
            // dismiss scrim can span the whole top of the display.
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = (IslandStyle.containerHeightDp(currentSettings) * metrics.density)
                .toInt()
                .coerceAtLeast(1)
            // The pill's own offsets are applied inside the composition: that is
            // what lets the pill glide between its resting and expanded position
            // instead of being repositioned by the WindowManager.
            x = 0
            y = 0
        }
    }

    /**
     * Points the window's touchable region at whatever is actually on screen.
     *
     * Only ever called on a state or settings change — never per frame — so the
     * hit area follows the card's rest position, not its mid-flight geometry.
     * The two ends of the animation are the only places a tap can start from,
     * which is why this is not a source of the relayout stutter.
     */
    private fun updateTouchableRegion(state: IslandState) {
        if (!windowAttached) return
        val view = islandView ?: return
        val params = appliedParams ?: return

        // `touchableRegion` is a Region, and an *empty* region means the window
        // accepts no touches at all — so "no restriction" has to be spelled out
        // as the window's own bounds rather than left empty.
        val region = touchableRegionFor(view, state)
            ?: Region().apply { set(0, 0, view.width, view.height) }

        if (!setTouchableRegionCompat(params, region)) return
        try {
            windowManager.updateViewLayout(view, params)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to apply the island touchable region", t)
        }
    }

    /**
     * The area of the fixed-size container that should accept touches.
     *
     * Derived from the same numbers the composition lays the pill out with, so
     * it needs no coordination with the Compose tree:
     *  - the island is centred horizontally in the container,
     *  - its top edge sits at [IslandSettings.yOffset],
     *  - the split bubble parks beside the pill and drifts by
     *    [IslandStyle.BUBBLE_BOUNCE_DP], which the region allows for up front
     *    instead of tracking it frame by frame.
     */
    private fun touchableRegionFor(view: IslandOverlayHost, state: IslandState): Region? {
        // Expanded: the card needs a full-width scrim to catch "tap outside to
        // dismiss", so the whole container stays touchable.
        if (state.size == IslandSize.Expanded) return null

        if (view.width <= 0 || view.height <= 0) return null

        val density = resources.displayMetrics.density
        val pillW = currentSettings.pillWidth * density
        val cardH = maxOf(currentSettings.pillHeight.toFloat(), IslandStyle.BUBBLE_DP) * density
        // A few dp of slack: a 36dp pill is under the 48dp touch target, and the
        // bounce travel would otherwise slide the bubble out of its own region.
        val slop = TOUCH_SLOP_DP * density

        val centerX = view.width / 2f
        val halfPill = pillW / 2f
        val bubbleReach = if (state.hasSplit) {
            (IslandStyle.BUBBLE_GAP_DP + IslandStyle.BUBBLE_DP) * density -
                IslandStyle.BUBBLE_BOUNCE_DP * density + slop
        } else {
            0f
        }
        val top = currentSettings.yOffset * density
        val drift = if (state.hasSplit) IslandStyle.BUBBLE_BOUNCE_DP * density else 0f

        val bounds = Rect(
            (centerX - halfPill - bubbleReach - slop).toInt().coerceAtLeast(0),
            (top - slop - drift).toInt().coerceAtLeast(0),
            (centerX + halfPill + bubbleReach + slop).toInt().coerceAtMost(view.width),
            (top + cardH + slop + drift).toInt().coerceAtMost(view.height),
        )
        return bounds.takeIf { !it.isEmpty }?.let { rect ->
            // `Region(Rect)` is not public API; the region is built by union.
            Region().apply { set(rect) }
        }
    }

    private fun attachWindow() {
        if (windowAttached) return

        val view = islandView ?: IslandOverlayHost(this).also { islandView = it }
        val params = buildLayoutParams()

        view.setIslandContent {
            IslandOverlayContent()
        }
        view.onBoundsChanged = { updateTouchableRegion(IslandStateManager.current) }

        try {
            windowManager.addView(view, params)
            windowAttached = true
            isRunning = true
            appliedParams = params
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to attach island window", t)
            windowAttached = false
            isRunning = false
            return
        }

        // The touchable region is expressed in the host's own coordinates, so it
        // can only be computed after the first layout pass — onBoundsChanged
        // fires then and refines whatever was set here.
        updateTouchableRegion(IslandStateManager.current)
    }

    /**
     * Re-adds the window so a geometry change (a settings edit) is applied at
     * once. `updateViewLayout` is avoided on purpose: it re-measures the whole
     * window and re-composites the surface, which is exactly the hitch the
     * fixed-size container exists to avoid. It only ever runs on a settings
     * change, never during an animation.
     */
    private fun reattachWindow() {
        if (!windowAttached) return
        val view = islandView ?: return
        try {
            windowManager.removeViewImmediate(view)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to reattach island window", t)
            return
        }
        windowAttached = false
        attachWindow()
    }

    /**
     * Collapses on a power unplug / battery change, but leaves a user-driven
     * expansion alone until the Compose auto-collapse timer fires.
     */
    private fun detachWindow() {
        if (!windowAttached) return
        val view = islandView
        try {
            if (view != null) windowManager.removeViewImmediate(view)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to detach island window", t)
        } finally {
            windowAttached = false
            isRunning = false
            appliedParams = null
            view?.pauseContent()
        }
    }

    /* -------------------------------------------------------------- battery */

    private fun registerChargingReceiver() {
        if (receiverRegistered) return
        registerReceiver(chargingReceiver, batteryIntentFilter())
        receiverRegistered = true
    }

    private fun unregisterChargingReceiver() {
        if (!receiverRegistered) return
        try {
            unregisterReceiver(chargingReceiver)
        } catch (t: Throwable) {
            Log.w(TAG, "Charging receiver already unregistered", t)
        } finally {
            receiverRegistered = false
        }
    }

    private fun currentBatteryIntent(): Intent? = registerReceiver(null, batteryIntentFilter())

    private fun currentBatteryPercent(): Int {
        val manager = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val capacity = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (capacity in 0..100) return capacity
        return currentBatteryIntent()?.batteryPercent() ?: 0
    }

    companion object {
        private const val TAG = "HyperIsland"

        /** Slack around the pill's touchable region so it clears the 48dp target. */
        private const val TOUCH_SLOP_DP = 8f

        /** True when the accessibility overlay service is currently running. */
        var isRunning: Boolean = false
            private set

        /**
         * Sets `WindowManager.LayoutParams#touchableRegion`.
         *
         * The field is part of the hidden API surface — it is not in the public
         * SDK stubs the app compiles against — so it is written reflectively.
         *
         * @return true when the region was stored, false when the platform does
         *   not expose it (the window then keeps its full-size hit area).
         */
        private fun setTouchableRegionCompat(
            params: WindowManager.LayoutParams,
            region: Region,
        ): Boolean = try {
            val field = WindowManager.LayoutParams::class.java
                .getDeclaredField("touchableRegion")
            field.isAccessible = true
            when (val current = field.get(params)) {
                // Reuse the Region instance the platform already allocated.
                is Region -> current.set(region)
                else -> field.set(params, region)
            }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Touchable region unavailable on this platform", t)
            false
        }
    }
}

/** The Compose content hosted inside the overlay window. */
@Composable
private fun IslandOverlayContent() {
    val state by IslandStateManager.state.collectAsState()
    val settings = rememberIslandSettings()

    HyperIslandComposable(
        state = state,
        settings = settings,
        onTapIsland = { target ->
            when {
                state.size == IslandSize.Expanded -> IslandStateManager.collapse()
                // Tapping the bubble opens a card for whichever activity it holds,
                // so the secondary activity can be inspected too.
                target == IslandTapTarget.Split -> {
                    val splitActivity = state.splitActivity
                    IslandStateManager.expand(activity = splitActivity)
                }

                else -> IslandStateManager.expand()
            }
        },
        onDismiss = { IslandStateManager.collapse() },
        expandedWindow = state.size == IslandSize.Expanded,
        onMediaAction = { action -> HyperNotificationListener.dispatchMedia(action) },
        onNotificationDismiss = { IslandStateManager.clearNotification() },
        onExpandedInteraction = { IslandStateManager.keepNotificationAlive() },
    )
}

/** Reads the persisted settings inside the overlay composition. */
@Composable
private fun rememberIslandSettings(): IslandSettings {
    val context = LocalContext.current
    val preferences = remember(context) { IslandPreferences(context) }
    val flow = remember(preferences) { preferences.settings }
    val settings by produceState(initialValue = IslandSettings(), key1 = flow) {
        flow.collect { value = it }
    }
    return settings
}
