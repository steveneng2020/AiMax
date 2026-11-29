package com.nox.feature.settings.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新检查的「失败语义」回归测试。
 *
 * 针对的是 2026-11-29 实测到的问题：GitHub 匿名接口配额耗尽返回 403 时，
 * 旧实现把非 2xx 一律当「没有新版本」，用户看到的是「有时能检测到新版本、
 * 有时检测不到」，很像网络有延迟。这里锁定两条不可回退的性质：
 *
 *  1. 403/429 必须被识别成「限流」而非普通错误（决定提示文案与是否可重试）
 *  2. 限流等待时长必须是「至少 1 分钟的正数」，不能算出 0 或负数
 */
class UpdateCheckRateLimitTest {

    // ---- isRateLimitedStatus ----

    @Test
    fun rateLimited_403_isRateLimited() {
        // GitHub 超配额返回的就是 403（不是规范里的 429），这一条是核心
        assertTrue(isRateLimitedStatus(403))
    }

    @Test
    fun rateLimited_429_isRateLimited() {
        assertTrue(isRateLimitedStatus(429))
    }

    @Test
    fun rateLimited_otherStatusAreNotRateLimited() {
        assertFalse(isRateLimitedStatus(200))
        assertFalse(isRateLimitedStatus(304))
        assertFalse(isRateLimitedStatus(401))
        assertFalse(isRateLimitedStatus(404))
        assertFalse(isRateLimitedStatus(500))
        assertFalse(isRateLimitedStatus(503))
    }

    // ---- rateLimitWaitMinutes ----

    @Test
    fun waitMinutes_roundsUpToWholeMinutes() {
        val now = 1_700_000_000_000L // epoch 毫秒
        val nowSeconds = now / 1000
        // 剩 1 秒 → 向上取整 1 分钟（不能显示「等 0 分钟」）
        assertEquals(1, rateLimitWaitMinutes(nowSeconds + 1, now))
        // 剩 60 秒 → 正好 1 分钟
        assertEquals(1, rateLimitWaitMinutes(nowSeconds + 60, now))
        // 剩 61 秒 → 2 分钟
        assertEquals(2, rateLimitWaitMinutes(nowSeconds + 61, now))
        // 剩 50 分钟
        assertEquals(50, rateLimitWaitMinutes(nowSeconds + 50 * 60, now))
    }

    @Test
    fun waitMinutes_alreadyExpiredStillReturnsAtLeastOne() {
        val now = 1_700_000_000_000L
        val nowSeconds = now / 1000
        // 重置点已过 10 分钟：说明拿到的是过期响应，仍给正数提示而不是 0
        assertEquals(1, rateLimitWaitMinutes(nowSeconds - 600, now))
        assertEquals(1, rateLimitWaitMinutes(nowSeconds, now))
    }

    @Test
    fun waitMinutes_isNeverZeroOrNegative() {
        val now = 1_700_000_000_000L
        val nowSeconds = now / 1000
        val samples = listOf(
            nowSeconds - 100_000,
            nowSeconds - 1,
            nowSeconds,
            nowSeconds + 1,
            nowSeconds + 3_600,
            nowSeconds + 86_400
        )
        samples.forEach { resetAt ->
            val minutes = rateLimitWaitMinutes(resetAt, now)
            assertTrue("resetAt=$resetAt 应给出正整数分钟，实际 $minutes", minutes >= 1)
        }
    }

    /**
     * 大配额场景：GitHub 重置窗口最长 1 小时，此时应算出 60 分钟而不是溢出成负数。
     */
    @Test
    fun waitMinutes_oneHourWindow() {
        val now = 1_700_000_000_000L
        assertEquals(60, rateLimitWaitMinutes(now / 1000 + 3600, now))
    }
}
