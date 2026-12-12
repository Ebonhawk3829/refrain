package dev.ebonhawk.refrain

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.format.DateUtils
import android.widget.Button
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlin.concurrent.thread

/** Folder, rescan, start/stop and what's playing. Everything else happens through media controls. */
class MainActivity : ComponentActivity() {
    private lateinit var nowPlaying: TextView
    private lateinit var status: TextView
    private lateinit var startStop: Button
    private lateinit var rescanButton: Button

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val controller: MediaController?
        get() = controllerFuture?.takeIf { it.isDone && !it.isCancelled }?.get()

    @Volatile private var scanning = false

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) setFolder(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Library.init(this)

        nowPlaying = findViewById(R.id.now_playing)
        status = findViewById(R.id.status)
        startStop = findViewById(R.id.start_stop)
        rescanButton = findViewById(R.id.rescan)

        findViewById<Button>(R.id.choose_folder).setOnClickListener { pickFolder.launch(Library.tree) }
        rescanButton.setOnClickListener { rescan() }
        startStop.setOnClickListener {
            val c = controller ?: return@setOnClickListener
            if (c.playWhenReady && c.mediaItemCount > 0) c.stop() else c.play()
        }

        refresh()
        // A rescan only lists files, so doing one on every launch is cheap and
        // picks up whatever was added since.
        if (savedInstanceState == null) rescan()
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val c = controller ?: return@addListener
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
            })
            refresh()
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        controllerFuture?.let(MediaController::releaseFuture)
        controllerFuture = null
        super.onStop()
    }

    private fun setFolder(uri: Uri) {
        Library.tree?.takeIf { it != uri }?.let { old ->
            runCatching { contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Library.tree = uri
        rescan()
    }

    private fun rescan() {
        if (Library.tree == null || scanning) return
        scanning = true
        refresh()
        thread(name = "rescan") {
            val error = runCatching { Library.rescan() }.exceptionOrNull()
            runOnUiThread {
                scanning = false
                refresh()
                if (error != null) status.text = getString(R.string.scan_failed, error.message ?: error.javaClass.simpleName)
            }
        }
    }

    private fun refresh() {
        val c = controller
        val playing = c != null && c.playWhenReady && c.mediaItemCount > 0
        startStop.setText(if (playing) R.string.stop else R.string.start)
        startStop.isEnabled = c != null && Library.trackCount > 0
        rescanButton.isEnabled = Library.tree != null && !scanning

        val md = c?.mediaMetadata
        nowPlaying.text = when {
            !playing || md == null -> getString(R.string.not_playing)
            else -> listOfNotNull(md.title, md.artist).joinToString("\n")
        }

        val tree = Library.tree
        status.text = when {
            tree == null -> getString(R.string.no_folder)
            scanning -> getString(R.string.scanning)
            else -> getString(
                R.string.library_status,
                folderName(tree),
                Library.albumCount,
                Library.trackCount,
                Library.lastScan.takeIf { it > 0 }
                    ?.let { DateUtils.getRelativeTimeSpanString(it).toString() } ?: "never",
            )
        }
    }

    private fun folderName(tree: Uri): String =
        DocumentsContract.getTreeDocumentId(tree).substringAfter(':').ifEmpty { "/" }
}
