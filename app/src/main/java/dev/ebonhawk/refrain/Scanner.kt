package dev.ebonhawk.refrain

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.annotation.OptIn
import androidx.media3.common.FileTypes
import androidx.media3.common.util.UnstableApi

/**
 * Walks the chosen folder tree for audio files, skipping system
 * directories (@eaDir, #recycle, lost+found) and anything hidden, such as
 * sync tools' metadata folders. Tags are not read here: the player reads
 * them from the file when a track starts, which keeps a rescan to a few
 * seconds.
 */
object Scanner {
    private val skipDirs = setOf("@eaDir", "#recycle", "lost+found")

    // Folder art names, in order of preference.
    private val coverNames = listOf("cover", "folder", "front", "album")
        .flatMap { n -> listOf("jpg", "jpeg", "png").map { "$n.$it" } }

    // Containers ExoPlayer can open that hold audio. MIDI is left out: it
    // needs a decoder extension this app doesn't bundle. Video-only
    // containers (FLV, AVI, MPEG-PS/TS) are left out too.
    private val audioFileTypes = setOf(
        FileTypes.AC3, FileTypes.AC4, FileTypes.ADTS, FileTypes.AMR,
        FileTypes.FLAC, FileTypes.MATROSKA, FileTypes.MP3, FileTypes.MP4,
        FileTypes.OGG, FileTypes.WAV,
    )

    /**
     * A file counts if ExoPlayer recognises it as one of the audio formats
     * above, by its MIME type or, failing that, its extension. Videos are
     * skipped even when their container (MP4, Matroska) could hold audio.
     * A file whose codec the phone can't decode is skipped at play time.
     */
    @OptIn(UnstableApi::class)
    private fun isAudio(name: String, mime: String?): Boolean {
        if (mime != null && mime.startsWith("video/")) return false
        var type = FileTypes.inferFileTypeFromMimeType(mime)
        if (type == FileTypes.UNKNOWN) {
            type = FileTypes.inferFileTypeFromUri(Uri.Builder().path(name).build())
        }
        return type in audioFileTypes
    }

    private val columns = arrayOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,
    )

    fun scan(context: Context, tree: Uri): List<Track> {
        val resolver = context.contentResolver
        val out = ArrayList<Track>()
        val pending = ArrayDeque<String>()
        pending.add(DocumentsContract.getTreeDocumentId(tree))

        while (pending.isNotEmpty()) {
            val dir = pending.removeLast()
            val files = ArrayList<String>()
            var cover = ""
            var coverRank = Int.MAX_VALUE

            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir)
            resolver.query(children, columns, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    if (name.startsWith(".")) continue
                    val mime = c.getString(2)
                    if (mime == Document.MIME_TYPE_DIR) {
                        if (name !in skipDirs) pending.add(id)
                        continue
                    }
                    if (isAudio(name, mime)) {
                        files.add(id)
                    } else {
                        val rank = coverNames.indexOf(name.lowercase())
                        if (rank in 0 until coverRank) {
                            cover = id
                            coverRank = rank
                        }
                    }
                }
            }
            files.mapTo(out) { Track(it, dir, cover) }
        }
        return out
    }
}
