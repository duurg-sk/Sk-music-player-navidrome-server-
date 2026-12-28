package fr.flal.navipk.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.Gson
import fr.flal.navipk.api.Song

data class CachedLyrics(
    val songId: String,
    val song: Song,
    /** LRC text when [synced], otherwise plain lines. Empty means "no lyrics found". */
    val body: String,
    val synced: Boolean,
    val fetchedAt: Long
)

data class PlayStat(val song: Song, val plays: Int, val lastPlayedAt: Long)

/** One database per server account, so switching accounts never mixes libraries. */
class SmartDb(context: Context, name: String) : SQLiteOpenHelper(context, name, null, VERSION) {

    private val gson = Gson()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE songs (id TEXT PRIMARY KEY, json TEXT NOT NULL)")
        db.execSQL(
            "CREATE TABLE lyrics (song_id TEXT PRIMARY KEY, song_json TEXT NOT NULL, body TEXT NOT NULL, " +
                "synced INTEGER NOT NULL, fetched_at INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE play_stats (song_id TEXT PRIMARY KEY, song_json TEXT NOT NULL, " +
                "plays INTEGER NOT NULL, last_played INTEGER NOT NULL)"
        )
    }

    // Version 1 is the first schema. Later versions must migrate here without dropping play_stats.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun song(json: String): Song? = runCatching { gson.fromJson(json, Song::class.java) }.getOrNull()

    // Metadata

    fun replaceSongs(songs: List<Song>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("songs", null, null)
            for (s in songs) {
                db.insertWithOnConflict("songs", null, ContentValues().apply {
                    put("id", s.id); put("json", gson.toJson(s))
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun songs(): List<Song> = readableDatabase.rawQuery("SELECT json FROM songs", null).use { c ->
        buildList { while (c.moveToNext()) song(c.getString(0))?.let(::add) }
    }

    fun songCount(): Int = longQuery("SELECT COUNT(*) FROM songs").toInt()
    fun metadataBytes(): Long = longQuery("SELECT COALESCE(SUM(LENGTH(CAST(json AS BLOB))), 0) FROM songs")
    fun clearSongs() { writableDatabase.delete("songs", null, null) }

    // Lyrics

    fun putLyrics(entry: CachedLyrics) {
        writableDatabase.insertWithOnConflict("lyrics", null, ContentValues().apply {
            put("song_id", entry.songId)
            put("song_json", gson.toJson(entry.song))
            put("body", entry.body)
            put("synced", if (entry.synced) 1 else 0)
            put("fetched_at", entry.fetchedAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun readLyrics(where: String?, args: Array<String>?): List<CachedLyrics> =
        readableDatabase.query(
            "lyrics", arrayOf("song_id", "song_json", "body", "synced", "fetched_at"),
            where, args, null, null, null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val s = song(c.getString(1)) ?: continue
                    add(CachedLyrics(c.getString(0), s, c.getString(2), c.getInt(3) == 1, c.getLong(4)))
                }
            }
        }

    fun lyrics(songId: String): CachedLyrics? = readLyrics("song_id = ?", arrayOf(songId)).firstOrNull()
    fun allLyrics(): List<CachedLyrics> = readLyrics("body != ''", null)
    fun deleteLyrics(songId: String) { writableDatabase.delete("lyrics", "song_id = ?", arrayOf(songId)) }
    fun clearLyrics() { writableDatabase.delete("lyrics", null, null) }
    fun lyricsCount(): Int = longQuery("SELECT COUNT(*) FROM lyrics WHERE body != ''").toInt()
    fun lyricsBytes(): Long = longQuery(
        "SELECT COALESCE(SUM(LENGTH(CAST(body AS BLOB)) + LENGTH(CAST(song_json AS BLOB))), 0) FROM lyrics"
    )

    // Listening history used by Smart Downloads

    fun recordPlay(s: Song, at: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val plays = db.rawQuery("SELECT plays FROM play_stats WHERE song_id = ?", arrayOf(s.id))
                .use { if (it.moveToFirst()) it.getInt(0) else 0 }
            db.insertWithOnConflict("play_stats", null, ContentValues().apply {
                put("song_id", s.id); put("song_json", gson.toJson(s))
                put("plays", plays + 1); put("last_played", at)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun playStats(): List<PlayStat> =
        readableDatabase.rawQuery("SELECT song_json, plays, last_played FROM play_stats", null).use { c ->
            buildList {
                while (c.moveToNext()) song(c.getString(0))?.let { add(PlayStat(it, c.getInt(1), c.getLong(2))) }
            }
        }

    private fun longQuery(sql: String): Long =
        readableDatabase.rawQuery(sql, null).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    companion object {
        private const val VERSION = 1
    }
}
