package com.vex.hyperisland

import android.content.Context
import android.graphics.Rect
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Host view for the overlay's Compose content.
 *
 * A plain `ComposeView` cannot be attached straight to the WindowManager from a
 * Service: Compose requires a `ViewTreeLifecycleOwner`, a
 * `ViewTreeViewModelStoreOwner` and a `ViewTreeSavedStateRegistryOwner` on the
 * view tree, otherwise `AbstractComposeView` throws on first composition.
 *
 * The accessibility service is none of those things (and `ComposeView` itself
 * is final, so it cannot be subclassed), so this [FrameLayout] container
 * implements the three owner interfaces and hosts the `ComposeView` child. The
 * owner tags are set on the container, so the child resolves them by walking
 * up the view tree.
 */
class IslandOverlayHost(context: Context) :
    FrameLayout(context),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)
    private val composeView = ComposeView(context)

    private var contentInstalled = false

    /**
     * Where taps are allowed to land, in this view's coordinate space.
     *
     * The window itself is deliberately larger than what is drawn on screen: it
     * is a fixed-size, fully transparent container, so expanding the card is a
     * pure Compose animation and never a WindowManager relayout. That would
     * normally mean the invisible rest of the container swallows every touch
     * underneath it, which is what the touchable region exists to prevent.
     *
     * `null` means "no restriction": the whole window accepts touches, which is
     * what an expanded card wants so its scrim can catch an outside tap.
     */
    private var touchableRegion: Rect? = null

    /**
     * Publishes [touchableRegion] as the window's touchable insets.
     *
     * This is the public, relayout-free way to narrow a window's hit area: the
     * WindowManager asks the view tree for the region during the normal
     * traversal, so nothing about the window's size, position or surface ever
     * changes — which is the entire point of the fixed-size container.
     */
    private val insetsListener = ViewTreeObserver.OnComputeInternalInsetsListener { info ->
        val region = touchableRegion ?: return@OnComputeInternalInsetsListener
        info.setTouchableInsets(ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_REGION)
        info.touchableRegion.set(region)
    }

    init {
        // The composition must survive the detach/re-attach cycles driven by the
        // window state machine, so only dispose it with this lifecycle.
        composeView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
        )

        // SavedStateRegistry must exist before the lifecycle leaves INITIALIZED.
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED

        setViewTreeLifecycleOwner(this)
        setViewTreeViewModelStoreOwner(this)
        setViewTreeSavedStateRegistryOwner(this)

        addView(
            composeView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
    }

    /**
     * Installs the Compose content once, then resumes the lifecycle. Safe to
     * call again if the same host is re-attached to the window.
     */
    fun setIslandContent(content: @Composable () -> Unit) {
        if (!contentInstalled) {
            composeView.setContent(content)
            contentInstalled = true
        }
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    /**
     * Narrows the window's hit area to [region] (window coordinates), or
     * releases the restriction with `null`.
     */
    fun setTouchableRegion(region: Rect?) {
        if (touchableRegion == region) return
        touchableRegion = region
        // The insets are read during a traversal, and only a traversal can push
        // them to the WindowManager. This is not a window resize: the window
        // keeps its exact size and position, only its hit area changes.
        requestLayout()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnComputeInternalInsetsListener(insetsListener)
    }

    override fun onDetachedFromWindow() {
        if (viewTreeObserver.isAlive) {
            viewTreeObserver.removeOnComputeInternalInsetsListener(insetsListener)
        }
        pauseContent()
        super.onDetachedFromWindow()
    }

    /** Suspends composition while the window is detached. */
    fun pauseContent() {
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
        }
    }

    /** Tears down the composition and its ViewModel store for good. */
    fun dispose() {
        pauseContent()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        store.clear()
    }

    /* -------------------------------------------------- owner implementations */

    override val lifecycle: Lifecycle get() = lifecycleRegistry

    override val viewModelStore: ViewModelStore get() = store

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry
}
