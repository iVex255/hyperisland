package com.vex.hyperisland

import android.content.Context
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
 * A [ComposeView] that brings its own owners.
 *
 * A plain [ComposeView] cannot be attached straight to the WindowManager from a
 * Service: Compose requires a `ViewTreeLifecycleOwner`, a
 * `ViewTreeViewModelStoreOwner` and a `ViewTreeSavedStateRegistryOwner` on the
 * view tree, otherwise `AbstractComposeView` throws on first composition.
 *
 * The accessibility service is none of those things, so this view hosts a
 * minimal registry of its own, driven by the service as the window is attached
 * and removed.
 */
class IslandComposeView(context: Context) :
    ComposeView(context),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)

    private var contentInstalled = false

    init {
        // The composition must survive detach/re-attach cycles driven by the
        // window state machine, so only dispose it with the lifecycle.
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
        )

        // SavedStateRegistry must exist before the lifecycle leaves INITIALIZED.
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED

        setViewTreeLifecycleOwner(this)
        setViewTreeViewModelStoreOwner(this)
        setViewTreeSavedStateRegistryOwner(this)
    }

    /**
     * Installs the Compose content once, then resumes the lifecycle. Safe to
     * call again if the same view is re-attached to the window.
     */
    fun setIslandContent(content: @Composable () -> Unit) {
        if (!contentInstalled) {
            setContent(content)
            contentInstalled = true
        }
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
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

    override fun onDetachedFromWindow() {
        pauseContent()
        super.onDetachedFromWindow()
    }

    /* -------------------------------------------------- owner implementations */

    override val lifecycle: Lifecycle get() = lifecycleRegistry

    override val viewModelStore: ViewModelStore get() = store

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry
}
