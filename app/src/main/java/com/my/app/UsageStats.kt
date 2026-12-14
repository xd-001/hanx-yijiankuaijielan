package com.my.app

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * 主页统一统计查询。
 *
 * 所有卡片共用同一份结果：同一个时间档、同一个来源筛选，数字、趋势、
 * 应用排行从同一批聚合桶算出来。时长超过一天的档位读按天聚合，8 小时
 * 档读按小时聚合，不再拿明细（会被 100 条上限裁掉）或拿自然日冒充小时。
 *
 * 纯函数，便于单测：输入是 NotifyCore 的两张聚合表和当前时间。
 */
data class UsageSnapshot(
    val total: Int,
    val activeApps: Int,
    val series: List<Int>,
    val labels: List<String>,
    val perApp: List<Pair<String, Int>>,
    /** 今日档的昨日同来源总数；其它档为 null。 */
    val previousTotal: Int? = null
)

object UsageStats {
    // 沿用 MainActivity 里 chartRange 的既有数值，避免迁移旧状态时出错
    const val RANGE_TODAY = 0
    const val RANGE_8H = 5
    const val RANGE_7D = 1
    const val RANGE_30D = 2
    const val RANGE_ALL = 3

    val RANGE_ORDER = intArrayOf(RANGE_TODAY, RANGE_8H, RANGE_7D, RANGE_30D, RANGE_ALL)

    private val DAY_FMT = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val HOUR_FMT = DateTimeFormatter.ofPattern("yyyyMMddHH")
    private val MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM")

    private data class Row(val pkg: String, val bucket: String, val src: String?, val value: Int)

    private fun parse(map: Map<String, Int>): List<Row> = map.mapNotNull { (key, value) ->
        if (value <= 0) return@mapNotNull null
        val p = key.split("|")
        if (p.size < 2) return@mapNotNull null
        Row(p[0], p[1], if (p.size >= 3) p[2] else null, value)
    }

    /**
     * @param src null=合计；"n"=通知栏；"w"=桌面
     * @param focusPkg 只看某个应用的趋势；null=全部应用
     */
    fun query(
        daily: Map<String, Int>,
        hourly: Map<String, Int>,
        range: Int,
        src: String?,
        focusPkg: String? = null,
        now: LocalDateTime = LocalDateTime.now()
    ): UsageSnapshot {
        val today = now.toLocalDate()
        fun allowed(r: Row): Boolean {
            if (QuickActions.isAction(r.pkg)) return false
            if (src != null && r.src != src) return false
            if (focusPkg != null && r.pkg != focusPkg) return false
            return true
        }

        val dailyRows = parse(daily).filter(::allowed)
        val hourlyRows = parse(hourly).filter(::allowed)

        fun aggregateByApp(rows: List<Row>, buckets: Set<String>): Pair<Int, List<Pair<String, Int>>> {
            val acc = HashMap<String, Int>()
            for (r in rows) {
                if (r.bucket in buckets) acc[r.pkg] = (acc[r.pkg] ?: 0) + r.value
            }
            val list = acc.entries.sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }
            ).map { it.key to it.value }
            return list.sumOf { it.second } to list
        }

        fun valuesFor(rows: List<Row>, buckets: List<String>): List<Int> {
            val counts = HashMap<String, Int>(buckets.size)
            for (r in rows) {
                if (r.bucket in buckets) counts[r.bucket] = (counts[r.bucket] ?: 0) + r.value
            }
            return buckets.map { counts[it] ?: 0 }
        }

        when (range) {
            RANGE_8H -> {
                val baseHour = now.truncatedTo(ChronoUnit.HOURS)
                val hours = (7 downTo 0).map { baseHour.minusHours(it.toLong()) }
                val keys = hours.map { it.format(HOUR_FMT) }
                val (total, perApp) = aggregateByApp(hourlyRows, keys.toSet())
                val fullLabels = hours.mapIndexed { i, h ->
                    if (i == hours.lastIndex) "现在" else "${h.hour}时"
                }
                return UsageSnapshot(
                    total = total,
                    activeApps = perApp.size,
                    series = valuesFor(hourlyRows, keys),
                    labels = sampleLabels(fullLabels),
                    perApp = perApp
                )
            }

            RANGE_7D, RANGE_30D -> {
                val days = if (range == RANGE_7D) 7 else 30
                val dates = (days - 1 downTo 0).map { today.minusDays(it.toLong()) }
                val keys = dates.map { it.format(DAY_FMT) }
                val (total, perApp) = aggregateByApp(dailyRows, keys.toSet())
                val fullLabels = dates.map { d ->
                    if (d == today) "今天" else "%02d/%02d".format(d.monthValue, d.dayOfMonth)
                }
                return UsageSnapshot(
                    total = total,
                    activeApps = perApp.size,
                    series = valuesFor(dailyRows, keys),
                    labels = sampleLabels(fullLabels),
                    perApp = perApp
                )
            }

            RANGE_ALL -> {
                val (total, perApp) = aggregateByApp(
                    dailyRows, dailyRows.asSequence().map { it.bucket }.toSet()
                )
                val byMonth = HashMap<String, Int>()
                for (r in dailyRows) {
                    val m = r.bucket.take(6)
                    if (m.length == 6) byMonth[m] = (byMonth[m] ?: 0) + r.value
                }
                val currentMonth = YearMonth.from(today)
                val validMonths = byMonth.keys.mapNotNull {
                    runCatching { YearMonth.parse(it, MONTH_FMT) }.getOrNull()
                }.filter { !it.isAfter(currentMonth) }
                val months = if (validMonths.isEmpty()) {
                    emptyList()
                } else {
                    val first = validMonths.minOrNull()!!
                    val out = ArrayList<YearMonth>()
                    var m = first
                    while (!m.isAfter(currentMonth)) {
                        out.add(m)
                        m = m.plusMonths(1)
                        if (out.size > 1200) break // 极端脏数据保护（100 年）
                    }
                    out
                }
                val values = months.map { byMonth[it.format(MONTH_FMT)] ?: 0 }
                val fullLabels = months.map {
                    if (it == currentMonth) "本月"
                    else "%02d/%02d".format(it.year % 100, it.monthValue)
                }
                return UsageSnapshot(
                    total = total,
                    activeApps = perApp.size,
                    series = values,
                    labels = sampleLabels(fullLabels),
                    perApp = perApp
                )
            }

            else -> {
                val todayKey = today.format(DAY_FMT)
                val (total, perApp) = aggregateByApp(dailyRows, setOf(todayKey))
                val hours = (0..now.hour).map { now.truncatedTo(ChronoUnit.DAYS).plusHours(it.toLong()) }
                val keys = hours.map { it.format(HOUR_FMT) }
                val fullLabels = hours.map { if (it.hour == now.hour) "现在" else "${it.hour}点" }
                val yesterdayKey = today.minusDays(1).format(DAY_FMT)
                val yesterday = dailyRows.filter { it.bucket == yesterdayKey }.sumOf { it.value }
                return UsageSnapshot(
                    total = total,
                    activeApps = perApp.size,
                    series = valuesFor(hourlyRows, keys),
                    labels = sampleLabels(fullLabels),
                    perApp = perApp,
                    previousTotal = yesterday
                )
            }
        }
    }

    /** 从 n 个标签里等距抽最多 5 个，保留首尾（UsageChartView 自己等距摆放）。 */
    private fun sampleLabels(full: List<String>): List<String> {
        if (full.size <= 5) return full
        return (0..4).map { full[it * (full.size - 1) / 4] }
    }

    fun labelOf(range: Int): String = when (range) {
        RANGE_8H -> "近 8 小时"
        RANGE_7D -> "近 7 天"
        RANGE_30D -> "近 30 天"
        RANGE_ALL -> "全部时间"
        else -> "今日"
    }

    fun heroLabelOf(range: Int): String = when (range) {
        RANGE_8H -> "近 8 小时打开"
        RANGE_7D -> "近 7 天打开"
        RANGE_30D -> "近 30 天打开"
        RANGE_ALL -> "累计打开"
        else -> "今日打开"
    }

    /** 环比文案：给人话，不带正负号。 */
    fun comparisonText(today: Int, yesterday: Int): String =
        when {
            today == yesterday -> "与昨天持平"
            today > yesterday -> "比昨天多 ${today - yesterday} 次"
            else -> "比昨天少 ${yesterday - today} 次"
        }
}
