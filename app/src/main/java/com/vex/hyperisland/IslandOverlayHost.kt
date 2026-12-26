package com.vex.hyperisland

import android.content.Context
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
     * Invoked once this view has been measured, and again on every size change.
     *
     * The overlay window's touchable region is expressed in this view's
     * coordinate space, so it cannot be computed until the first layout pass has
     * produced a size. The service owns the window and its layout params; this
     * host only reports that the bounds it needs now exist.
     */
    var onBoundsChanged: (() -> Unit)? = null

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

    override fun onDetachedFromWindow() {
        pauseContent()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        onBoundsChanged?.invoke()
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
