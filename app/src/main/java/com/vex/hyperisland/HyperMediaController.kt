package com.vex.hyperisland

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Tracks the system's active media sessions and mirrors them into the island.
 *
 * The controller needs notification-listener access: [MediaSessionManager]'s
 * `getActiveSessions` requires a [ComponentName] belonging to a service that
 * holds `BIND_NOTIFICATION_LISTENER_SERVICE`, which is exactly what
 * [HyperNotificationListener] is. Without that grant the controller simply
 * stays quiet instead of throwing.
 *
 * Callbacks are filtered against [isEnabled] so the "Media Controls" toggle in
 * the dashboard takes effect immediately.
 */
class HyperMediaController(
    context: Context,
    private val scope: CoroutineScope,
    private val isEnabled: () -> Boolean,
    private val autoExpand: () -> Boolean = { false },
) {
    private val appContext = context.applicationContext

    private val listenerComponent = ComponentName(appContext, HyperNotificationListener::class.java)

    private val sessionManager =
        appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        rebind(controllers.orEmpty())
    }

    /** The controller currently driving the island. */
    private var activeController: MediaController? = null

    private var activeToken: String? = null

    private var started = false

    /** Latest snapshot handed to the island; artwork is merged in afterwards. */
    private var currentMedia: IslandMedia? = null

    private var lastAlbumArt: Bitmap? = null

    /** Identity of the track the cached artwork belongs to. */
    private var lastMetadataToken: String = ""

    private var artJob: Job? = null

    /** Detaches every callback and clears the media slot. */
    fun start() {
        if (started) return
        started = true
        try {
            sessionManager?.addOnActiveSessionsChangedListener(sessionListener, listenerComponent)
        } catch (t: Throwable) {
            // Thrown when notification-listener access has not been granted.
            Log.w(TAG, "Media session listener unavailable", t)
            return
        }
        rebind(activeSessions())
    }

    /** Stops listening; the island drops its now-playing content. */
    fun stop() {
        if (!started) return
        started = false
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to unregister media listener", t)
        }
        activeController = null
        activeToken = null
        clearMedia()
    }

    /** Drops the media slot while keeping the session listener attached. */
    fun clear() = clearMedia()

    /** Re-reads the active sessions, e.g. after notification access is granted. */
    fun refresh() {
        if (!started) return
        rebind(activeSessions())
    }

    /** Forwards a transport control to the mirrored session. */
    fun dispatch(action: IslandMediaAction) {
        val controller = activeController ?: return
        val transport = controller.transportControls ?: return
        try {
            when (action) {
                IslandMediaAction.PlayPause -> {
                    val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
                    if (playing) transport.pause() else transport.play()
                }

                IslandMediaAction.Next -> transport.skipToNext()
                IslandMediaAction.Previous -> transport.skipToPrevious()
                IslandMediaAction.Play -> transport.play()
                IslandMediaAction.Pause -> transport.pause()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Media action $action failed", t)
        }
    }

    /* ------------------------------------------------------------- internals */

    private fun activeSessions(): List<MediaController> {
        val manager = sessionManager ?: return emptyList()
        return try {
            manager.getActiveSessions(listenerComponent)
        } catch (t: Throwable) {
            Log.w(TAG, "Active media sessions unavailable", t)
            emptyList()
        }
    }

    /** Chooses the best session (playing > paused > most recent) and binds to it. */
    private fun rebind(controllers: List<MediaController>) {
        if (!isEnabled()) {
            if (activeController != null) {
                detachActive()
                clearMedia()
            }
            return
        }

        val chosen = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull { it.playbackState != null }

        if (chosen == null) {
            detachActive()
            clearMedia()
            return
        }

        val token = chosen.sessionToken?.toString().orEmpty()
        if (token != activeToken) {
            detachActive()
            activeController = chosen
            activeToken = token
            chosen.registerCallback(controllerCallback)
        }
        publish(chosen)
    }

    private fun detachActive() {
        try {
            activeController?.unregisterCallback(controllerCallback)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to detach media callback", t)
        }
        activeController = null
        activeToken = null
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishActive()

        override fun onMetadataChanged(metadata: MediaMetadata?) = publishActive()

        override fun onSessionDestroyed() {
            detachActive()
            clearMedia()
        }
    }

    private fun publishActive() {
        val controller = activeController ?: return
        publish(controller)
    }

    /**
     * Converts the controller's metadata + playback state into an
     * [IslandMedia] snapshot and pushes it to the state manager.
     */
    private fun publish(controller: MediaController) {
        val metadata = controller.metadata
        val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING

        val rawTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""

        // A paused session with no metadata at all has nothing to show — drop
        // it rather than leaving an empty pill behind.
        if (!playing && rawTitle.isBlank()) {
            clearMedia()
            return
        }
        val title = rawTitle.ifBlank { controller.packageName.orEmpty() }

        val metadataToken = buildString {
            append(title).append('|').append(artist).append('|')
            append(metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L)
        }
        val trackChanged = metadataToken != lastMetadataToken
        if (trackChanged) {
            lastMetadataToken = metadataToken
            lastAlbumArt = null
            artJob?.cancel()
        }

        val snapshot = IslandMedia(
            title = title,
            artist = artist,
            isPlaying = playing,
            albumArt = lastAlbumArt,
            packageName = controller.packageName.orEmpty(),
            sessionToken = activeToken.orEmpty(),
        )
        currentMedia = snapshot
        // Only a *fresh* play auto-expands; pause/resume updates the pill only.
        IslandStateManager.onMediaChanged(snapshot, expanded = autoExpand())

        // Artwork is only re-read when the track changes, and never re-sent
        // once it has been decoded.
        if (trackChanged || (lastAlbumArt == null && artJob?.isActive != true)) {
            loadAlbumArt(controller, metadataToken)
        }
    }

    /**
     * Artwork decoding is done off the main thread and only once per track —
     * `METADATA_KEY_ALBUM_ART` is a full-size bitmap on many players.
     */
    private fun loadAlbumArt(controller: MediaController, metadataToken: String) {
        val source = controller.metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: controller.metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: return

        artJob?.cancel()
        artJob = scope.launch {
            val scaled = try {
                Bitmap.createScaledBitmap(source, ART_SIZE_PX, ART_SIZE_PX, true)
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to scale album art", t)
                null
            } ?: return@launch

            // A newer track may have landed while we were scaling.
            if (lastMetadataToken != metadataToken) return@launch

            lastAlbumArt = scaled
            val merged = (currentMedia ?: return@launch).copy(albumArt = scaled)
            currentMedia = merged
            IslandStateManager.onMediaChanged(merged)
        }
    }

    private fun clearMedia() {
        artJob?.cancel()
        artJob = null
        lastAlbumArt = null
        lastMetadataToken = ""
        currentMedia = null
        IslandStateManager.clearMedia()
    }

    private companion object {
        const val TAG = "HyperIsland"
        const val ART_SIZE_PX = 192
    }
}
