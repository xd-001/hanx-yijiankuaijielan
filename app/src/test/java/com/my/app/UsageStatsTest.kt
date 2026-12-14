package com.my.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class UsageStatsTest {
    private val now = LocalDateTime.of(2026, 12, 14, 23, 52)

    private val daily = mapOf(
        "app.a|20261214|n" to 10,
        "app.a|20261214|w" to 5,
        "app.b|20261214|n" to 7,
        "app.a|20261213|n" to 1,
        "app.b|20261213|w" to 2,
        "app.a|20261208|n" to 3,
        "app.a|20261207|n" to 99,
        "app.a|20261115|n" to 4,
        "app.a|20261001|w" to 8,
        "app.a|20251001|n" to 6,
        "action:torch|20261214|n" to 1000
    )

    private val hourly = mapOf(
        "app.a|2026121416|n" to 2,
        "app.a|2026121423|w" to 4,
        "app.a|2026121423|n" to 1,
        "app.b|2026121416|n" to 3,
        "app.a|2026121412|n" to 100,
        "action:torch|2026121423|n" to 500
    )

    @Test
    fun todayUsesSameSourceAndExcludesActions() {
        val all = UsageStats.query(daily, hourly, UsageStats.RANGE_TODAY, null, now = now)
        assertEquals(22, all.total)
        assertEquals(listOf("app.a" to 15, "app.b" to 7), all.perApp)
        assertEquals(2, all.activeApps)
        assertEquals(3, all.previousTotal)

        val notify = UsageStats.query(daily, hourly, UsageStats.RANGE_TODAY, "n", now = now)
        assertEquals(17, notify.total)
        assertEquals(listOf("app.a" to 10, "app.b" to 7), notify.perApp)
        assertEquals(1, notify.previousTotal)
        assertEquals("比昨天多 16 次", UsageStats.comparisonText(notify.total, notify.previousTotal!!))

        val widget = UsageStats.query(daily, hourly, UsageStats.RANGE_TODAY, "w", now = now)
        assertEquals(5, widget.total)
        assertEquals(listOf("app.a" to 5), widget.perApp)
    }

    @Test
    fun eightHoursUsesHourlyBucketsNotWholeDays() {
        val all = UsageStats.query(daily, hourly, UsageStats.RANGE_8H, null, now = now)
        // 16 点的 2+3，23 点的 4+1；12 点桶在窗口外；动作不算
        assertEquals(10, all.total)
        assertEquals(listOf("app.a" to 7, "app.b" to 3), all.perApp)
        assertEquals(8, all.series.size)
        assertEquals(listOf(5, 0, 0, 0, 0, 0, 0, 5), all.series)
        assertEquals("现在", all.labels.last())

        val notify = UsageStats.query(daily, hourly, UsageStats.RANGE_8H, "n", now = now)
        assertEquals(6, notify.total)
        assertEquals(listOf("app.a" to 3, "app.b" to 3), notify.perApp)
    }

    @Test
    fun sevenDaysAreChronologicalAndHaveCorrectBoundary() {
        val r = UsageStats.query(daily, hourly, UsageStats.RANGE_7D, null, now = now)
        // 12/08~12/14：3 + 1 + 2 + 10 + 5 + 7 = 28，12/07 的 99 不算
        assertEquals(28, r.total)
        assertEquals(7, r.series.size)
        assertEquals(listOf(3, 0, 0, 0, 0, 3, 22), r.series)
        assertEquals("12/08", r.labels.first())
        assertEquals("今天", r.labels.last())
    }

    @Test
    fun thirtyDaysIncludeBoundaryAndExcludeOlder() {
        val r = UsageStats.query(daily, hourly, UsageStats.RANGE_30D, null, now = now)
        // 11/15 包含；10/01 不在近 30 天；12/07 的 99 在近 30 天内
        assertEquals(3 + 1 + 2 + 22 + 4 + 99, r.total)
        assertEquals(30, r.series.size)
        assertEquals(4, r.series.first())
    }

    @Test
    fun allTimeGroupsBySourceAndBuildsEveryMonth() {
        val all = UsageStats.query(daily, hourly, UsageStats.RANGE_ALL, null, now = now)
        assertEquals(10 + 5 + 7 + 1 + 2 + 3 + 99 + 4 + 8 + 6, all.total)
        // 2025-10 → 2026-12 共 15 个月（没有被计入的月份补 0）
        assertEquals(15, all.series.size)
        assertEquals(6, all.series.first())
        assertEquals(127, all.series.last()) // 12 月：22+3+3+99
        assertEquals(8, all.series[all.series.size - 3]) // 2026-10
        val onlyWidget = UsageStats.query(daily, hourly, UsageStats.RANGE_ALL, "w", now = now)
        assertEquals(5 + 2 + 8, onlyWidget.total)
        assertEquals(listOf("app.a" to 13, "app.b" to 2), onlyWidget.perApp)
    }

    @Test
    fun focusedQueryOnlyChangesItsOwnSeries() {
        val focus = UsageStats.query(daily, hourly, UsageStats.RANGE_TODAY, null, focusPkg = "app.b", now = now)
        assertEquals(listOf("app.b" to 7), focus.perApp)
        val overall = UsageStats.query(daily, hourly, UsageStats.RANGE_TODAY, null, now = now)
        assertEquals(22, overall.total)
        assertTrue(focus.total < overall.total)
    }

    @Test
    fun emptyDataIsSafe() {
        val r = UsageStats.query(emptyMap(), emptyMap(), UsageStats.RANGE_ALL, null, now = now)
        assertEquals(0, r.total)
        assertTrue(r.series.isEmpty())
        assertTrue(r.perApp.isEmpty())
        assertEquals(0, UsageStats.query(emptyMap(), emptyMap(), UsageStats.RANGE_TODAY, null, now = now).previousTotal)
    }
}
