package dev.ebonhawk.refrain

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** A track is a file in the chosen folder; its album is the directory it sits in. */
data class Track(val docId: String, val dir: String, val cover: String)

/**
 * The index and play counts. Tracks are keyed by document id, which is the
 * file's path on the device (e.g. "primary:Music/Artist/Album/01.flac"), so
 * play counts survive rescans and re-picking the same folder. Play counts
 * are kept when a file disappears, so a half-finished sync loses nothing.
 */
class Store(context: Context) : SQLiteOpenHelper(context, "refrain.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE tracks (
                doc_id TEXT PRIMARY KEY,
                dir    TEXT NOT NULL,
                cover  TEXT NOT NULL DEFAULT ''
            )"""
        )
        db.execSQL(
            """CREATE TABLE plays (
                doc_id      TEXT PRIMARY KEY,
                count       INTEGER NOT NULL DEFAULT 0,
                last_played INTEGER NOT NULL DEFAULT 0
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun loadTracks(): List<Track> =
        readableDatabase.rawQuery("SELECT doc_id, dir, cover FROM tracks", null).use { c ->
            buildList { while (c.moveToNext()) add(Track(c.getString(0), c.getString(1), c.getString(2))) }
        }

    fun loadPlays(): Map<String, Int> =
        readableDatabase.rawQuery("SELECT doc_id, count FROM plays", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
        }

    fun replaceTracks(tracks: List<Track>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM tracks")
            val stmt = db.compileStatement("INSERT OR REPLACE INTO tracks (doc_id, dir, cover) VALUES (?, ?, ?)")
            for (t in tracks) {
                stmt.bindString(1, t.docId)
                stmt.bindString(2, t.dir)
                stmt.bindString(3, t.cover)
                stmt.executeInsert()
                stmt.clearBindings()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun recordPlay(docId: String, now: Long) {
        writableDatabase.execSQL(
            """INSERT INTO plays (doc_id, count, last_played) VALUES (?, 1, ?)
               ON CONFLICT(doc_id) DO UPDATE SET count = count + 1, last_played = excluded.last_played""",
            arrayOf<Any>(docId, now)
        )
    }
}
