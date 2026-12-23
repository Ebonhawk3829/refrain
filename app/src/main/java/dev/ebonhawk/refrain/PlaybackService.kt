package dev.ebonhawk.refrain

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Plays an endless shuffle. The queue holds the current track, one track
 * ahead (so "next" and gapless playback work) and a short history (so
 * "previous" works). A play is counted when a track starts, so skips count.
 * Bluetooth, headset and notification buttons arrive through the
 * media session; "play" with nothing queued picks up at the saved place, or
 * starts a fresh shuffle if there is none, even when the app was not running.
 * A file the player can't decode is dropped from the queue and the shuffle
 * moves on.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var exo: ExoPlayer
    private var nextEntry = 0L
    private val counted = HashSet<String>()
    private var failuresInARow = 0

    // Android can kill the app without warning, so the place is also saved
    // regularly during playback.
    private val handler = Handler(Looper.getMainLooper())
    private val saveRegularly = object : Runnable {
        override fun run() {
            savePlace()
            handler.postDelayed(this, SAVE_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Library.init(this)

        exo = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pause when Bluetooth drops
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        exo.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = onTrackStarted()

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    failuresInARow = 0
                    savePlace()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                handler.removeCallbacks(saveRegularly)
                if (isPlaying) handler.postDelayed(saveRegularly, SAVE_INTERVAL_MS) else savePlace()
            }

            // Covers seeking and moving to another track.
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) = savePlace()

            override fun onPlayerError(error: PlaybackException) = skipUnplayable()
        })

        val player = object : ForwardingPlayer(exo) {
            override fun prepare() {
                if (exo.mediaItemCount == 0) fillQueue()
                super.prepare()
            }

            override fun play() {
                if (exo.mediaItemCount == 0 && !fillQueue()) return
                if (exo.playbackState == Player.STATE_IDLE) exo.prepare()
                super.play()
            }

            override fun stop() {
                savePlace()
                super.stop()
                exo.clearMediaItems()
                counted.clear()
            }
        }

        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(object : MediaSession.Callback {
                override fun onPlaybackResumption(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
                    Futures.immediateFuture(startingQueue())
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!exo.playWhenReady || exo.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        savePlace()
        handler.removeCallbacks(saveRegularly)
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    /** Only while a track is loaded, so a file that won't open never replaces the saved place. */
    private fun savePlace() {
        if (exo.playbackState != Player.STATE_READY) return
        val item = exo.currentMediaItem ?: return
        Library.savePlace(docIdOf(item.mediaId), exo.currentPosition)
    }

    /** The saved place and a track after it, or a fresh shuffle if there is no saved place. */
    private fun startingQueue(): MediaSession.MediaItemsWithStartPosition {
        val place = Library.savedPlace()
        val current = place?.let { toMediaItem(it.track) }
            ?: return MediaSession.MediaItemsWithStartPosition(freshItems(), 0, 0)
        counted.add(current.mediaId) // its play was counted when it first started
        val next = Library.pick()?.let(::toMediaItem)
        return MediaSession.MediaItemsWithStartPosition(listOfNotNull(current, next), 0, place.positionMs)
    }

    /** The first track and the one after it, or nothing if the library is empty. */
    private fun freshItems(): List<MediaItem> {
        val first = Library.pick() ?: return emptyList()
        val second = Library.pick(listOf(first.docId))
        return listOfNotNull(first, second).mapNotNull(::toMediaItem)
    }

    private fun fillQueue(): Boolean {
        val queue = startingQueue()
        if (queue.mediaItems.isEmpty()) return false
        exo.setMediaItems(queue.mediaItems, queue.startIndex, queue.startPositionMs)
        return true
    }

    private fun onTrackStarted() {
        val item = exo.currentMediaItem ?: return
        if (counted.add(item.mediaId)) Library.recordPlay(docIdOf(item.mediaId))

        val index = exo.currentMediaItemIndex
        if (index >= exo.mediaItemCount - 1) {
            Library.pick()?.let(::toMediaItem)?.let(exo::addMediaItem)
        }
        if (index > HISTORY) {
            for (i in 0 until index - HISTORY) counted.remove(exo.getMediaItemAt(i).mediaId)
            exo.removeMediaItems(0, index - HISTORY)
        }
    }

    /**
     * Drops the track that failed and plays on. Stops trying after several
     * failures in a row, so a lost folder permission can't spin forever.
     */
    private fun skipUnplayable() {
        if (++failuresInARow > MAX_FAILURES_IN_A_ROW) return
        val index = exo.currentMediaItemIndex
        if (index == C.INDEX_UNSET || exo.mediaItemCount == 0) return
        counted.remove(exo.getMediaItemAt(index).mediaId)
        exo.removeMediaItem(index) // the next track becomes current, and a new one is queued
        if (exo.mediaItemCount == 0) {
            val items = freshItems() // not the saved place, which may be what just failed
            if (items.isEmpty()) return
            exo.setMediaItems(items)
        }
        exo.prepare()
    }

    private fun toMediaItem(track: Track): MediaItem? {
        val tree = Library.tree ?: return null
        // Title, artist, album and embedded art come from the file's tags;
        // folder art is the fallback for files without embedded art.
        val metadata = MediaMetadata.Builder().apply {
            if (track.cover.isNotEmpty()) {
                setArtworkUri(DocumentsContract.buildDocumentUriUsingTree(tree, track.cover))
            }
        }.build()
        return MediaItem.Builder()
            .setMediaId("${nextEntry++}|${track.docId}")
            .setUri(DocumentsContract.buildDocumentUriUsingTree(tree, track.docId))
            .setMediaMetadata(metadata)
            .build()
    }

    private fun docIdOf(mediaId: String) = mediaId.substringAfter('|')

    private companion object {
        const val HISTORY = 20
        const val SAVE_INTERVAL_MS = 5_000L
        const val MAX_FAILURES_IN_A_ROW = 5
    }
}
