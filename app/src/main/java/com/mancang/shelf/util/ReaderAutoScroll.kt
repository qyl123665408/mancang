package com.mancang.shelf.util

import kotlin.math.floor

/**
 * 3.4 全集自动播放的固定速度滚动换算（纯 JVM，可单测）：
 *  - 速度档位：慢 50 / 标准 100 / 快 160 dp/s（存阅读偏好）；
 *  - 按真实经过时间换算像素：dp/s × density × elapsedMs / 1000；
 *  - 单帧时间上限 [MAX_FRAME_MS]，避免卡顿后一次跳太远；
 *  - 保留不足 1px 的余量到下一帧，慢速时也不会永远滚不动；
 *  - 只做向下滚动，不做循环。
 */
object ReaderAutoScroll {
    const val SPEED_SLOW = 50
    const val SPEED_STANDARD = 100
    const val SPEED_FAST = 160
    const val SPEED_COUNT = 3
    const val DEFAULT_SPEED_INDEX = 1
    const val MAX_FRAME_MS = 100L

    fun speedDpPerSec(index: Int): Int = when (index) {
        0 -> SPEED_SLOW
        2 -> SPEED_FAST
        else -> SPEED_STANDARD
    }

    fun speedLabel(index: Int): String = when (index) {
        0 -> "慢 · 50 dp/s"
        2 -> "快 · 160 dp/s"
        else -> "标准 · 100 dp/s"
    }

    data class Advance(val pixels: Int, val remainderPx: Double)

    fun advance(remainderPx: Double, elapsedMs: Long, dpPerSecond: Int, density: Float): Advance {
        val dt = elapsedMs.coerceIn(0L, MAX_FRAME_MS)
        if (dt <= 0L || dpPerSecond <= 0 || density <= 0f) return Advance(0, remainderPx.coerceAtLeast(0.0))
        val delta = dpPerSecond.toDouble() * density.toDouble() * dt.toDouble() / 1000.0 + remainderPx.coerceAtLeast(0.0)
        val whole = floor(delta).toInt().coerceAtLeast(0)
        val remainder = (delta - whole).coerceAtLeast(0.0)
        return Advance(whole, remainder)
    }
}