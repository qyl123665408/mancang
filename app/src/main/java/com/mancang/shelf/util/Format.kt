package com.mancang.shelf.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Format {
    const val TRASH_KEEP_DAYS = 30L
    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun bytes(b: Long): String {
        if (b < 1024) return "$b B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = b.toDouble() / 1024.0
        var i = 0
        while (v >= 1024.0 && i < units.lastIndex) {
            v /= 1024.0
            i++
        }
        return if (v >= 100) String.format(Locale.US, "%.0f %s", v, units[i])
        else String.format(Locale.US, "%.1f %s", v, units[i])
    }

    fun dateTime(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))

    fun dateCompact(millis: Long): String =
        SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date(millis))

    /** 回收站剩余天数（向上取整，最少 0 天）。 */
    fun trashDaysLeft(deletedAt: Long, now: Long = System.currentTimeMillis()): Int {
        val expireAt = deletedAt + TRASH_KEEP_DAYS * DAY_MS
        val left = expireAt - now
        if (left <= 0) return 0
        return ((left + DAY_MS - 1) / DAY_MS).toInt()
    }
}