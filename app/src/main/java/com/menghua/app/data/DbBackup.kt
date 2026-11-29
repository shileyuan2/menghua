package com.menghua.app.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 数据库快照。每次冷启动在打开数据库之前复制一份，升级/异常时可回退。
 * 只保留最近 5 份，避免占空间。
 */
object DbBackup {

    fun snapshot(context: Context) {
        runCatching {
            val db = context.getDatabasePath(DbHelper.DB_NAME)
            if (!db.isFile || db.length() <= 0) return@runCatching

            val dir = File(db.parentFile, "backups")
            if (!dir.isDirectory && !dir.mkdirs()) return@runCatching

            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val dest = File(dir, "menghua-$stamp.db")
            if (!dest.exists()) db.copyTo(dest, overwrite = false)

            dir.listFiles { f -> f.isFile && f.name.endsWith(".db") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(5)
                ?.forEach { it.delete() }
        }
    }
}
