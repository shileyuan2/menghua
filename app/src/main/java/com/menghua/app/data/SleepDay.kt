package com.menghua.app.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 睡眠日：以中午 12:00 为分界。
 *
 * 21:00 开始、跨过午夜 00:30 再录，仍然属于同一个睡眠日；
 * 第二天中午 12:00 之后才开始的新记录，才算新的一夜。
 *
 * 这样用户同一天晚上多次打开/关闭 App，不会被拆成好几夜。
 */
object SleepDay {

    private val keyFormat = SimpleDateFormat("yyyyMMdd", Locale.US)

    fun key(timestamp: Long): String {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = timestamp
            add(Calendar.HOUR_OF_DAY, -12)
        }
        return synchronized(keyFormat) { keyFormat.format(calendar.time) }
    }
}
