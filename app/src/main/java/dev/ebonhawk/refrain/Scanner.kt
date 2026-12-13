package dev.ebonhawk.refrain

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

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

    // Playlists report an audio MIME type but aren't tracks.
    private val playlistTypes = setOf(
        "audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl",
        "audio/x-scpls", "application/x-cue",
    )

    // Audio extensions that some devices report as application/octet-stream.
    private val audioExtensions = setOf(
        "mp3", "flac", "m4a", "m4b", "aac", "ogg", "oga", "opus",
        "wav", "mka", "amr", "ac3", "eac3",
    )

    /**
     * Any file Android identifies as audio counts. Whether it actually plays
     * is up to the player: files it can't decode are skipped at play time.
     */
    private fun isAudio(name: String, mime: String?): Boolean {
        val type = mime?.lowercase() ?: ""
        if (type in playlistTypes) return false
        if (type.startsWith("audio/") || type == "application/ogg") return true
        return name.substringAfterLast('.', "").lowercase() in audioExtensions &&
            !type.startsWith("video/")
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
