package com.eyeshot.core.common

import kotlin.math.abs
import kotlin.math.roundToLong

object Format {
    /** 75_400 -> "01:15.4" ; 3_725_000 -> "1:02:05.0" */
    fun timestamp(ms: Long): String {
        val totalTenths = (ms / 100.0).roundToLong()
        val tenths = totalTenths % 10
        val totalSec = totalTenths / 10
        val s = totalSec % 60
        val m = (totalSec / 60) % 60
        val h = totalSec / 3600
        return if (h > 0) "%d:%02d:%02d.%d".format(h, m, s, tenths) else "%02d:%02d.%d".format(m, s, tenths)
    }

    fun duration(ms: Long): String {
        val sec = ms / 1000.0
        return if (sec < 60) "%.1fs".format(sec) else "%dm %02ds".format((ms / 60000), (ms / 1000) % 60)
    }

    fun fileSize(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
        bytes >= 1L shl 10 -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }

    fun ev(value: Double): String = when {
        abs(value) < 0.05 -> "0.0"
        value > 0 -> "+%.1f".format(value)
        else -> "%.1f".format(value)
    }

    fun percent(f: Float): String = "${(f * 100).toInt()}%"

    fun distance(meters: Double, imperial: Boolean): String =
        if (imperial) "%.1f ft".format(meters * 3.28084) else if (meters < 1) "%.0f cm".format(meters * 100) else "%.1f m".format(meters)
}
