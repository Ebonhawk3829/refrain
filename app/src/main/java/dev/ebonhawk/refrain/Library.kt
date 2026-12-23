package dev.ebonhawk.refrain

import android.content.Context
import android.net.Uri
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.random.Random

/** Where playback was: a track and how far into it. */
data class Place(val track: Track, val positionMs: Long)

/** The app-wide library: chosen folder, track index, play counts, shuffle. */
object Library {
    private const val PREFS = "refrain"
    private const val KEY_TREE = "tree"
    private const val KEY_LAST_SCAN = "last_scan"
    private const val KEY_PLACE_TRACK = "place_track"
    private const val KEY_PLACE_POSITION = "place_position"

    private lateinit var appContext: Context
    private lateinit var store: Store
    private val plays = ConcurrentHashMap<String, Int>()
    private val writes = Executors.newSingleThreadExecutor()
    private val rng = Random.Default

    @Volatile private var shuffler: Shuffler<Track> = Shuffler(emptyList())
    @Volatile private var byId: Map<String, Track> = emptyMap()
    @Volatile var trackCount = 0; private set
    @Volatile var albumCount = 0; private set

    @Synchronized
    fun init(context: Context) {
        if (::store.isInitialized) return
        appContext = context.applicationContext
        store = Store(appContext)
        plays.putAll(store.loadPlays())
        load(store.loadTracks())
    }

    private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var tree: Uri?
        get() = prefs().getString(KEY_TREE, null)?.let(Uri::parse)
        set(value) = prefs().edit().putString(KEY_TREE, value?.toString()).apply()

    val lastScan: Long get() = prefs().getLong(KEY_LAST_SCAN, 0)

    /** Rescans the chosen folder. Blocking: call off the main thread. */
    @Synchronized
    fun rescan() {
        val t = tree ?: return
        val tracks = Scanner.scan(appContext, t)
        store.replaceTracks(tracks)
        load(tracks)
        prefs().edit().putLong(KEY_LAST_SCAN, System.currentTimeMillis()).apply()
    }

    private fun load(tracks: List<Track>) {
        val albums = tracks.groupBy { it.dir }.values.toList()
        shuffler = Shuffler(albums)
        byId = tracks.associateBy { it.docId }
        trackCount = tracks.size
        albumCount = albums.size
    }

    /**
     * Picks the next track. [queued] are tracks already lined up but not yet
     * played; they count as played, so an album is worked through before
     * any of its tracks repeat.
     */
    fun pick(queued: List<String> = emptyList()): Track? {
        val extra = queued.groupingBy { it }.eachCount()
        return shuffler.pick({ (plays[it.docId] ?: 0) + (extra[it.docId] ?: 0) }, rng)
    }

    fun savePlace(docId: String, positionMs: Long) =
        prefs().edit().putString(KEY_PLACE_TRACK, docId).putLong(KEY_PLACE_POSITION, positionMs).apply()

    /** The saved place, or null if there is none or its track has left the library. */
    fun savedPlace(): Place? {
        val track = prefs().getString(KEY_PLACE_TRACK, null)?.let { byId[it] } ?: return null
        return Place(track, prefs().getLong(KEY_PLACE_POSITION, 0))
    }

    fun recordPlay(docId: String) {
        plays.merge(docId, 1, Int::plus)
        val now = System.currentTimeMillis() / 1000
        writes.execute { store.recordPlay(docId, now) }
    }
}
