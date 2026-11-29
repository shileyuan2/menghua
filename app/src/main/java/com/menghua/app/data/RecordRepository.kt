package com.menghua.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlin.math.max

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
                timeline TEXT NOT NULL DEFAULT '',
                recorded_ms INTEGER NOT NULL DEFAULT 0,
                session_count INTEGER NOT NULL DEFAULT 1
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
                peaks TEXT NOT NULL DEFAULT '',
                transcript TEXT NOT NULL DEFAULT '',
                transcript_status TEXT NOT NULL DEFAULT 'NONE'
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_events_night ON events(night_id)")
        db.execSQL("CREATE INDEX idx_nights_started ON nights(started_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 只做增量迁移，绝不 DROP 表。旧数据必须跨版本保留。
        if (oldVersion < 2) {
            // 2.0 入口：表结构不变，为后续字段迁移留出位置。
        }
        if (oldVersion < 3) {
            // 3.0：多次开合 App 的录音需要合并到同一夜，记录“有效录音时长”和“会话次数”。
            ensureColumn(db, "nights", "recorded_ms", "INTEGER NOT NULL DEFAULT 0")
            ensureColumn(db, "nights", "session_count", "INTEGER NOT NULL DEFAULT 1")
            db.execSQL("UPDATE nights SET recorded_ms=duration_ms WHERE recorded_ms=0")
        }
        if (oldVersion < 4) {
            // 4.0：纯离线普通话转写结果，只存本机数据库。
            ensureColumn(db, "events", "transcript", "TEXT NOT NULL DEFAULT ''")
            ensureColumn(db, "events", "transcript_status", "TEXT NOT NULL DEFAULT 'NONE'")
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
        const val DB_VERSION = 4
    }
}

/** 开始一次监测时返回的信息：可能是新的一夜，也可能是同一夜的第二段录音。 */
data class NightStartInfo(
    val nightId: Long,
    val nightStartedAt: Long,
    val resumed: Boolean,
    val recordedMs: Long,
    val sessionCount: Int,
    val dreamCount: Int,
    val snoreMinutes: Int,
    val coughCount: Int,
    val bruxismMinutes: Int,
    val noiseMinutes: Int,
    val totalInterferenceMs: Long,
    val eventCount: Int,
    val timeline: IntArray
)

class RecordRepository private constructor(context: Context) {

    private val helper = DbHelper(context.applicationContext)

    /**
     * 同一睡眠日、且距离上一段结束不超过 6 小时，就接着上一夜继续记。
     * 否则新建一夜。
     */
    fun startOrResumeNight(now: Long): NightStartInfo {
        // 先把历史里被拆开的同一夜合并，避免又从其中一段接着记。
        runCatching { consolidateNights() }
        val existing = findResumableNight(now)
        if (existing != null) {
            val events = events(existing.id)
            return NightStartInfo(
                nightId = existing.id,
                nightStartedAt = existing.startedAt,
                resumed = true,
                recordedMs = if (existing.recordedMs > 0) existing.recordedMs else existing.durationMs,
                sessionCount = existing.sessionCount,
                dreamCount = existing.dreamCount,
                snoreMinutes = existing.snoreMinutes,
                coughCount = existing.coughCount,
                bruxismMinutes = existing.bruxismMinutes,
                noiseMinutes = existing.noiseMinutes,
                totalInterferenceMs = events.sumOf { it.durationMs },
                eventCount = events.size,
                timeline = existing.timelineValues()
            )
        }

        val values = ContentValues().apply { put("started_at", now) }
        val id = helper.writableDatabase.insert("nights", null, values)
        return NightStartInfo(
            nightId = id,
            nightStartedAt = now,
            resumed = false,
            recordedMs = 0,
            sessionCount = 0,
            dreamCount = 0,
            snoreMinutes = 0,
            coughCount = 0,
            bruxismMinutes = 0,
            noiseMinutes = 0,
            totalInterferenceMs = 0,
            eventCount = 0,
            timeline = IntArray(0)
        )
    }

    private fun findResumableNight(now: Long): NightSession? {
        helper.readableDatabase.query(
            "nights",
            null,
            "(ended_at=0 OR ended_at>=?)",
            arrayOf((now - MERGE_GAP_MS).toString()),
            null,
            null,
            "started_at DESC",
            "10"
        ).use { c ->
            while (c.moveToNext()) {
                val night = readNight(c)
                if (now < night.startedAt) continue
                if (SleepDay.key(night.startedAt) != SleepDay.key(now)) continue
                if (night.endedAt > 0 && now - night.endedAt > MERGE_GAP_MS) continue
                return night
            }
        }
        return null
    }

    fun finishNight(
        nightId: Long,
        endedAt: Long,
        durationMs: Long,
        recordedMs: Long,
        sessionCount: Int,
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
            put("recorded_ms", recordedMs)
            put("session_count", sessionCount)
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
            while (c.moveToNext()) list.add(readEvent(c))
        }
        return list
    }

    /** 等待离线转写的梦话片段；进程被杀后 PENDING 也会重新排队。 */
    fun pendingDreamEvents(nightId: Long? = null, limit: Int = 40): List<SoundEvent> {
        val args = ArrayList<String>()
        var where = "type=? AND transcript_status IN ('NONE','PENDING') AND file_path<>''"
        args.add(SoundType.DREAM)
        if (nightId != null) {
            where += " AND night_id=?"
            args.add(nightId.toString())
        }
        val list = ArrayList<SoundEvent>()
        helper.readableDatabase.query(
            "events", null, where, args.toTypedArray(), null, null, "start_ms ASC", limit.toString()
        ).use { c ->
            while (c.moveToNext()) list.add(readEvent(c))
        }
        return list
    }

    fun markTranscriptStatus(eventId: Long, status: String) {
        helper.writableDatabase.update(
            "events",
            ContentValues().apply { put("transcript_status", status) },
            "_id=?",
            arrayOf(eventId.toString())
        )
    }

    fun updateTranscript(eventId: Long, status: String, text: String) {
        helper.writableDatabase.update(
            "events",
            ContentValues().apply {
                put("transcript_status", status)
                put("transcript", text)
            },
            "_id=?",
            arrayOf(eventId.toString())
        )
    }

    /** 每夜的事件条数，用于历史列表。 */
    fun eventCounts(): Map<Long, Int> {        val map = HashMap<Long, Int>()
        helper.readableDatabase.rawQuery(
            "SELECT night_id, COUNT(*) FROM events GROUP BY night_id", null
        ).use { c ->
            while (c.moveToNext()) map[c.getLong(0)] = c.getInt(1)
        }
        return map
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

    /**
     * 把历史中“同一睡眠日、间隔不超过 6 小时”的多条夜晚合并成一条。
     * 旧版本每次打开都会新建一夜，这里能把已经拆散的数据重新接起来，不会丢失事件和文件。
     * 幂等：没有可合并的就不写库。
     */
    fun consolidateNights() {
        val db = helper.writableDatabase
        val all = ArrayList<NightSession>()
        db.query("nights", null, null, null, null, null, "started_at ASC").use { c ->
            while (c.moveToNext()) all.add(readNight(c))
        }
        if (all.size < 2) return

        var mergedAny = false
        db.beginTransaction()
        try {
            val kept = ArrayList<NightSession>()
            for (night in all) {
                val previous = kept.lastOrNull()
                if (previous != null && canMerge(previous, night)) {
                    kept[kept.lastIndex] = mergeInto(db, previous, night)
                    mergedAny = true
                } else {
                    kept.add(night)
                }
            }

            if (mergedAny) {
                recomputeScores(db, kept)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun canMerge(a: NightSession, b: NightSession): Boolean {
        if (b.startedAt <= a.startedAt || a.endedAt <= 0 || b.endedAt <= 0) return false
        if (SleepDay.key(a.startedAt) != SleepDay.key(b.startedAt)) return false
        val gap = b.startedAt - a.endedAt
        return gap in 0..MERGE_GAP_MS
    }

    private fun mergeInto(db: SQLiteDatabase, base: NightSession, other: NightSession): NightSession {
        val offsetMs = (other.startedAt - base.startedAt).coerceAtLeast(0)
        db.execSQL(
            "UPDATE events SET night_id=?, start_ms=start_ms+? WHERE night_id=?",
            arrayOf(base.id, offsetMs, other.id)
        )

        val endedAt = max(base.endedAt, other.endedAt)
        val durationMs = endedAt - base.startedAt
        val recordedMs = (if (base.recordedMs > 0) base.recordedMs else base.durationMs) +
            (if (other.recordedMs > 0) other.recordedMs else other.durationMs)
        val sessionCount = base.sessionCount + other.sessionCount
        val timeline = mergeTimeline(
            base.timeline,
            other.timeline,
            ((other.startedAt - base.startedAt) / 30_000L).toInt().coerceAtLeast(0)
        )

        val values = ContentValues().apply {
            put("ended_at", endedAt)
            put("duration_ms", durationMs)
            put("recorded_ms", recordedMs)
            put("session_count", sessionCount)
            put("dream_count", base.dreamCount + other.dreamCount)
            put("snore_minutes", base.snoreMinutes + other.snoreMinutes)
            put("cough_count", base.coughCount + other.coughCount)
            put("bruxism_minutes", base.bruxismMinutes + other.bruxismMinutes)
            put("noise_minutes", base.noiseMinutes + other.noiseMinutes)
            put("timeline", timeline)
        }
        db.update("nights", values, "_id=?", arrayOf(base.id.toString()))
        db.delete("nights", "_id=?", arrayOf(other.id.toString()))

        return base.copy(
            endedAt = endedAt,
            durationMs = durationMs,
            recordedMs = recordedMs,
            sessionCount = sessionCount,
            dreamCount = base.dreamCount + other.dreamCount,
            snoreMinutes = base.snoreMinutes + other.snoreMinutes,
            coughCount = base.coughCount + other.coughCount,
            bruxismMinutes = base.bruxismMinutes + other.bruxismMinutes,
            noiseMinutes = base.noiseMinutes + other.noiseMinutes,
            timeline = timeline
        )
    }

    private fun recomputeScores(db: SQLiteDatabase, nights: List<NightSession>) {
        val previous = ArrayList<NightSession>()
        for (night in nights) {
            val interference = db.rawQuery(
                "SELECT COALESCE(SUM(duration_ms),0) FROM events WHERE night_id=?",
                arrayOf(night.id.toString())
            ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
            val recorded = if (night.recordedMs > 0) night.recordedMs else night.durationMs
            val result = SleepScore.compute(
                durationMs = recorded,
                interferenceMs = interference,
                startedAt = night.startedAt,
                previous = previous
            )
            db.execSQL(
                "UPDATE nights SET score=?, duration_score=?, quality_score=?, regularity_score=? WHERE _id=?",
                arrayOf(result.score, result.durationScore, result.qualityScore, result.regularityScore, night.id)
            )
            previous.add(night.copy(score = result.score))
        }
    }

    private fun mergeTimeline(base: String, other: String, offsetSlots: Int): String {
        val out = ArrayList<Int>()
        parseTimeline(base, out)
        while (out.size < offsetSlots) out.add(-80)
        val otherValues = ArrayList<Int>()
        parseTimeline(other, otherValues)
        for (i in otherValues.indices) {
            val index = offsetSlots + i
            while (out.size <= index) out.add(-80)
            out[index] = otherValues[i]
        }
        return out.joinToString(",")
    }

    private fun parseTimeline(raw: String, out: MutableList<Int>) {
        if (raw.isBlank()) return
        for (part in raw.split(",")) {
            part.trim().toIntOrNull()?.let { out.add(it) }
        }
    }

    private fun readEvent(c: Cursor): SoundEvent = SoundEvent(
        id = c.getLong(c.getColumnIndexOrThrow("_id")),
        nightId = c.getLong(c.getColumnIndexOrThrow("night_id")),
        type = c.getString(c.getColumnIndexOrThrow("type")),
        startMs = c.getLong(c.getColumnIndexOrThrow("start_ms")),
        durationMs = c.getLong(c.getColumnIndexOrThrow("duration_ms")),
        peakDb = c.getFloat(c.getColumnIndexOrThrow("peak_db")),
        filePath = c.getString(c.getColumnIndexOrThrow("file_path")),
        peaks = c.getString(c.getColumnIndexOrThrow("peaks")),
        transcript = c.getString(c.getColumnIndexOrThrow("transcript")),
        transcriptStatus = c.getString(c.getColumnIndexOrThrow("transcript_status"))
    )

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
        timeline = c.getString(c.getColumnIndexOrThrow("timeline")),
        recordedMs = c.getLong(c.getColumnIndexOrThrow("recorded_ms")),
        sessionCount = c.getInt(c.getColumnIndexOrThrow("session_count"))
    )

    companion object {
        /** 同一睡眠日两段录音之间超过 6 小时，就视为新的一夜。 */
        private const val MERGE_GAP_MS = 6 * 60 * 60 * 1000L

        @Volatile
        private var instance: RecordRepository? = null

        fun get(context: Context): RecordRepository {
            return instance ?: synchronized(this) {
                instance ?: RecordRepository(context).also { instance = it }
            }
        }
    }
}
