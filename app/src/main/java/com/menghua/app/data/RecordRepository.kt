package com.menghua.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class DbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE nights (
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                started_at INTEGER NOT NULL,
                ended_at INTEGER NOT NULL DEFAULT 0,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                score INTEGER NOT NULL DEFAULT 0,
                duration_score INTEGER NOT NULL DEFAULT 0,
                quality_score INTEGER NOT NULL DEFAULT 0,
                regularity_score INTEGER NOT NULL DEFAULT 0,
                dream_count INTEGER NOT NULL DEFAULT 0,
                snore_minutes INTEGER NOT NULL DEFAULT 0,
                cough_count INTEGER NOT NULL DEFAULT 0,
                bruxism_minutes INTEGER NOT NULL DEFAULT 0,
                noise_minutes INTEGER NOT NULL DEFAULT 0,
                timeline TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE events (
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                night_id INTEGER NOT NULL,
                type TEXT NOT NULL,
                start_ms INTEGER NOT NULL,
                duration_ms INTEGER NOT NULL,
                peak_db REAL NOT NULL DEFAULT 0,
                file_path TEXT NOT NULL DEFAULT '',
                peaks TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_events_night ON events(night_id)")
        db.execSQL("CREATE INDEX idx_nights_started ON nights(started_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 只做增量迁移，绝不 DROP 表。旧数据必须跨版本保留。
        // 1 -> 2：仅把数据库版本登记为 2，表结构不变，为后续字段迁移留出入口。
        if (oldVersion < 2) {
            // 预留：新增列请用 ensureColumn，例如
            // ensureColumn(db, "nights", "mood", "TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion > newVersion) {
            // 理论上不会走到；即使降级也不删数据。
        }
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 安装旧版本时保留全部数据，不抛异常、不重建。
    }

    private fun ensureColumn(db: SQLiteDatabase, table: String, column: String, definition: String) {
        val exists = db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val names = ArrayList<String>()
            while (c.moveToNext()) names.add(c.getString(c.getColumnIndexOrThrow("name")))
            names.contains(column)
        }
        if (!exists) db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
    }

    companion object {
        const val DB_NAME = "menghua.db"
        private const val DB_VERSION = 2
    }
}

class RecordRepository private constructor(context: Context) {

    private val helper = DbHelper(context.applicationContext)

    fun startNight(startedAt: Long): Long {
        val values = ContentValues().apply { put("started_at", startedAt) }
        return helper.writableDatabase.insert("nights", null, values)
    }

    fun finishNight(
        nightId: Long,
        endedAt: Long,
        durationMs: Long,
        score: Int,
        durationScore: Int,
        qualityScore: Int,
        regularityScore: Int,
        dreamCount: Int,
        snoreMinutes: Int,
        coughCount: Int,
        bruxismMinutes: Int,
        noiseMinutes: Int,
        timeline: String
    ) {
        val values = ContentValues().apply {
            put("ended_at", endedAt)
            put("duration_ms", durationMs)
            put("score", score)
            put("duration_score", durationScore)
            put("quality_score", qualityScore)
            put("regularity_score", regularityScore)
            put("dream_count", dreamCount)
            put("snore_minutes", snoreMinutes)
            put("cough_count", coughCount)
            put("bruxism_minutes", bruxismMinutes)
            put("noise_minutes", noiseMinutes)
            put("timeline", timeline)
        }
        helper.writableDatabase.update("nights", values, "_id=?", arrayOf(nightId.toString()))
    }

    fun addEvent(
        nightId: Long,
        type: String,
        startMs: Long,
        durationMs: Long,
        peakDb: Float,
        filePath: String,
        peaks: String
    ): Long {
        val values = ContentValues().apply {
            put("night_id", nightId)
            put("type", type)
            put("start_ms", startMs)
            put("duration_ms", durationMs)
            put("peak_db", peakDb)
            put("file_path", filePath)
            put("peaks", peaks)
        }
        return helper.writableDatabase.insert("events", null, values)
    }

    fun latestNight(): NightSession? {
        helper.readableDatabase.query(
            "nights", null, "duration_ms>0", null, null, null, "started_at DESC", "1"
        ).use { c ->
            if (c.moveToFirst()) return readNight(c)
        }
        return null
    }

    fun night(id: Long): NightSession? {
        helper.readableDatabase.query(
            "nights", null, "_id=?", arrayOf(id.toString()), null, null, null, null
        ).use { c ->
            if (c.moveToFirst()) return readNight(c)
        }
        return null
    }

    fun nights(limit: Int = 60): List<NightSession> {
        val list = ArrayList<NightSession>()
        helper.readableDatabase.query(
            "nights", null, "duration_ms>0", null, null, null, "started_at DESC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) list.add(readNight(c))
        }
        return list
    }

    fun nightsBetween(from: Long, to: Long): List<NightSession> {
        val list = ArrayList<NightSession>()
        helper.readableDatabase.query(
            "nights", null, "started_at>=? AND started_at<=? AND duration_ms>0",
            arrayOf(from.toString(), to.toString()), null, null, "started_at ASC", null
        ).use { c ->
            while (c.moveToNext()) list.add(readNight(c))
        }
        return list
    }

    fun events(nightId: Long): List<SoundEvent> {
        val list = ArrayList<SoundEvent>()
        helper.readableDatabase.query(
            "events", null, "night_id=?", arrayOf(nightId.toString()), null, null, "start_ms ASC", null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    SoundEvent(
                        id = c.getLong(c.getColumnIndexOrThrow("_id")),
                        nightId = c.getLong(c.getColumnIndexOrThrow("night_id")),
                        type = c.getString(c.getColumnIndexOrThrow("type")),
                        startMs = c.getLong(c.getColumnIndexOrThrow("start_ms")),
                        durationMs = c.getLong(c.getColumnIndexOrThrow("duration_ms")),
                        peakDb = c.getFloat(c.getColumnIndexOrThrow("peak_db")),
                        filePath = c.getString(c.getColumnIndexOrThrow("file_path")),
                        peaks = c.getString(c.getColumnIndexOrThrow("peaks"))
                    )
                )
            }
        }
        return list
    }

    /** 用于删除某个夜晚及其事件。 */
    fun deleteNight(nightId: Long) {
        helper.writableDatabase.delete("events", "night_id=?", arrayOf(nightId.toString()))
        helper.writableDatabase.delete("nights", "_id=?", arrayOf(nightId.toString()))
    }

    fun deleteNightsBefore(timestamp: Long) {
        val db = helper.writableDatabase
        db.delete("events", "night_id IN (SELECT _id FROM nights WHERE started_at<?)", arrayOf(timestamp.toString()))
        db.delete("nights", "started_at<? AND duration_ms>0", arrayOf(timestamp.toString()))
    }

    fun clearAll() {
        helper.writableDatabase.delete("events", null, null)
        helper.writableDatabase.delete("nights", null, null)
    }

    private fun readNight(c: Cursor): NightSession = NightSession(
        id = c.getLong(c.getColumnIndexOrThrow("_id")),
        startedAt = c.getLong(c.getColumnIndexOrThrow("started_at")),
        endedAt = c.getLong(c.getColumnIndexOrThrow("ended_at")),
        durationMs = c.getLong(c.getColumnIndexOrThrow("duration_ms")),
        score = c.getInt(c.getColumnIndexOrThrow("score")),
        durationScore = c.getInt(c.getColumnIndexOrThrow("duration_score")),
        qualityScore = c.getInt(c.getColumnIndexOrThrow("quality_score")),
        regularityScore = c.getInt(c.getColumnIndexOrThrow("regularity_score")),
        dreamCount = c.getInt(c.getColumnIndexOrThrow("dream_count")),
        snoreMinutes = c.getInt(c.getColumnIndexOrThrow("snore_minutes")),
        coughCount = c.getInt(c.getColumnIndexOrThrow("cough_count")),
        bruxismMinutes = c.getInt(c.getColumnIndexOrThrow("bruxism_minutes")),
        noiseMinutes = c.getInt(c.getColumnIndexOrThrow("noise_minutes")),
        timeline = c.getString(c.getColumnIndexOrThrow("timeline"))
    )

    companion object {
        @Volatile
        private var instance: RecordRepository? = null

        fun get(context: Context): RecordRepository {
            return instance ?: synchronized(this) {
                instance ?: RecordRepository(context).also { instance = it }
            }
        }
    }
}
