package com.eyeshot.core.common

fun Double.clampTo(min: Double, max: Double): Double = if (this < min) min else if (this > max) max else this
fun Float.clampTo(min: Float, max: Float): Float = if (this < min) min else if (this > max) max else this
fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t

/** Population standard deviation. */
fun DoubleArray.stdDev(): Double {
    if (isEmpty()) return 0.0
    val m = average()
    var acc = 0.0
    for (v in this) acc += (v - m) * (v - m)
    return kotlin.math.sqrt(acc / size)
}

fun List<Double>.median(): Double {
    if (isEmpty()) return 0.0
    val s = sorted()
    return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
}
