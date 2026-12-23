package com.mancang.shelf.util

import kotlin.math.floor

/**
 * 3.4/3.5 全集自动播放的速度滚动换算（纯 JVM，可单测）：
 *  - 3.5 起速度改为可自定义的 dp/s：范围 1～1000（最高 1000 dp/s），默认 100 dp/s；
 *    保留 50 / 100 / 160 等快捷预设；旧版 0/1/2 档位索引由 [legacySpeedDpPerSec] 迁移为 50/100/160；
 *  - 按真实经过时间换算像素：dp/s × density × elapsedMs / 1000；
 *  - 单帧时间上限 [MAX_FRAME_MS]，避免卡顿后一次跳太远；
 *  - 保留不足 1px 的余量到下一帧，慢速时也不会永远滚不动；
 *  - 只做向下滚动，不做循环。
 */
object ReaderAutoScroll {
    const val MIN_SPEED_DP_PER_SEC = 1
    const val MAX_SPEED_DP_PER_SEC = 1000
    const val SPEED_SLOW = 50
    const val SPEED_STANDARD = 100
    const val SPEED_FAST = 160
    const val DEFAULT_SPEED_DP_PER_SEC = SPEED_STANDARD
    /** 设置面板的快捷预设（仍可输入 1～1000 的任意整数） */
    val PRESET_SPEEDS: List<Int> = listOf(50, 100, 160, 300, 500, MAX_SPEED_DP_PER_SEC)
    const val MAX_FRAME_MS = 100L

    /** 把任意输入归一到合法速度：小于 1 取 1，大于 1000 取 1000。 */
    fun coerceSpeed(dpPerSec: Int): Int = dpPerSec.coerceIn(MIN_SPEED_DP_PER_SEC, MAX_SPEED_DP_PER_SEC)

    /** 旧版档位索引（0 慢 50 / 1 标准 100 / 2 快 160）迁移为 dp/s；未知值回退标准 100。 */
    fun legacySpeedDpPerSec(index: Int): Int = when (index) {
        0 -> SPEED_SLOW
        2 -> SPEED_FAST
        else -> SPEED_STANDARD
    }

    fun speedLabel(dpPerSec: Int): String = "${coerceSpeed(dpPerSec)} dp/s"

    data class Advance(val pixels: Int, val remainderPx: Double)

    fun advance(remainderPx: Double, elapsedMs: Long, dpPerSecond: Int, density: Float): Advance {
        val dt = elapsedMs.coerceIn(0L, MAX_FRAME_MS)
        if (dt <= 0L || dpPerSecond <= 0 || density <= 0f) return Advance(0, remainderPx.coerceAtLeast(0.0))
        val speed = dpPerSecond.coerceAtMost(MAX_SPEED_DP_PER_SEC)
        val delta = speed.toDouble() * density.toDouble() * dt.toDouble() / 1000.0 + remainderPx.coerceAtLeast(0.0)
        val whole = floor(delta).toInt().coerceAtLeast(0)
        val remainder = (delta - whole).coerceAtLeast(0.0)
        return Advance(whole, remainder)
    }
}