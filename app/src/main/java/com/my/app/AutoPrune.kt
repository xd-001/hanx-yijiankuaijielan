package com.my.app

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 自动清理「低频应用」：按最近 7 天的打开频率判断，低于所选阈值就从已选队列
 * （以及桌面两套槽位）里移出去。只在设置里显式开启后才跑（默认关）。
 *
 * 规则：
 *  - 评价窗口固定为最近 7 天，阈值可选：少于 1 / 3 / 5 / 7 / 14 次就清（关闭=0）
 *  - 「几天没打开」的情况天然被覆盖：7 天 0 次 < 任何阈值
 *  - 置顶（星标）的不动；QuickActions 的系统动作不动
 *  - 新加入不满 7 天的不动（sel_added_at_<pkg> 记加入时间，老数据没记录视为早就加入）
 *  - 只摆在桌面槽位、不在通知队列的应用也参与清理；没有加入时间的，第一次看到先记下，满 7 天再评判
 *  - 次数口径是「经本 App（通知栏 / 桌面插件）打开」，从系统桌面直接打开的不计入
 *  - 已卸载的交给 NotifyCore.pruneUninstalledApps，不在这里记
 * 每次删除都写进 files/auto-prune.txt（只存本机），设置里「自动清理记录」能看、能清空。
 * 自动执行入口是看门狗 tick 和 App 冷启动，内部节流为每天最多检查一次。
 */
object AutoPrune {

    private const val PREFS = "QuickPrefs"
    private const val KEY_MIN7 = "auto_prune_min7"
    /** 实验版遗留的天数键，切规则时顺手清掉 */
    private const val KEY_DAYS_LEGACY = "auto_prune_days"
    private const val KEY_LAST_CHECK = "auto_prune_last_ms"
    private const val KEY_ADDED_PREFIX = "sel_added_at_"
    private const val LOG_FILE = "auto-prune.txt"
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val WINDOW_DAYS = 7
    private const val MAX_LOG_CHARS = 64 * 1024

    /** 阈值：最近 7 天打开次数少于该值就清；0 = 关闭 */
    val THRESHOLDS = intArrayOf(0, 1, 3, 5, 7, 14)
    val THRESHOLD_LABELS = arrayOf(
        "关闭",
        "7 天少于 1 次（一周没打开）",
        "7 天少于 3 次",
        "7 天少于 5 次",
        "7 天少于 7 次（日均不到 1 次）",
        "7 天少于 14 次（日均不到 2 次）"
    )

    data class Removed(
        val pkg: String,
        val label: String,
        val addedAt: Long,
        val lastUsedAt: Long?,
        val count7: Int
    )

    fun getThreshold(context: Context): Int {
        val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_MIN7, 0)
        return if (v in THRESHOLDS) v else 0
    }

    fun setThreshold(context: Context, min7: Int) {
        val v = if (min7 in THRESHOLDS) min7 else 0
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_MIN7, v)
            .remove(KEY_DAYS_LEGACY)
            .apply()
    }

    /**
     * 给新加入队列的应用记下加入时间；已有的不覆盖。
     * 在 saveData 落盘时调用：新出现的包（不在旧 selected_apps 里）一定重置为现在。
     */
    fun recordAddedTimes(prefs: SharedPreferences, pkgs: List<String>, now: Long = System.currentTimeMillis()) {
        val old = (prefs.getString("selected_apps", "") ?: "")
            .split(",").filter { it.isNotEmpty() }.toSet()
        val ed = prefs.edit()
        var changed = false
        for (p in pkgs) {
            if (p.isEmpty()) continue
            val existing = prefs.getLong(KEY_ADDED_PREFIX + p, 0L)
            if (p !in old || existing <= 0L) {
                ed.putLong(KEY_ADDED_PREFIX + p, now)
                changed = true
            }
        }
        if (changed) ed.apply()
    }

    /** 看门狗 / 冷启动调用：开着且距上次检查满 24 小时才真正执行，返回被清理的条目 */
    fun maybeRun(context: Context): List<Removed> {
        val min7 = getThreshold(context)
        if (min7 <= 0) return emptyList()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_LAST_CHECK, 0L) < DAY_MS) return emptyList()
        prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
        return run(context, min7, now)
    }

    /** 用户在设置里刚开启 / 改阈值时立刻跑一次 */
    fun runNow(context: Context): List<Removed> {
        val min7 = getThreshold(context)
        if (min7 <= 0) return emptyList()
        val now = System.currentTimeMillis()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_CHECK, now).apply()
        return run(context, min7, now)
    }

    private fun run(context: Context, min7: Int, now: Long): List<Removed> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pm = context.packageManager
        val sel = (prefs.getString("selected_apps", "") ?: "").split(",").filter { it.isNotEmpty() }
        // 桌面两套槽位里可能挂着「只上桌面、不在通知队列」的应用，它们同样要参与清理
        val slotPkgs = LinkedHashSet<String>()
        for (wide in booleanArrayOf(true, false)) {
            val prefix = if (wide) "wide_slot_" else "tall_slot_"
            for (i in 0 until NotifyCore.SLOT_POOL_SIZE) {
                val v = prefs.getString(prefix + i, null)
                if (!v.isNullOrEmpty()) slotPkgs += v
            }
        }
        val candidates = (sel + slotPkgs).distinct()
        if (candidates.isEmpty()) return emptyList()
        // 三家星标各自独立，任意一家标了星都不动
        val pinned = HashSet<String>()
        for (k in listOf("pinned_apps", "desk_pinned_wide", "desk_pinned_tall")) {
            pinned.addAll((prefs.getString(k, "") ?: "").split(",").filter { it.isNotEmpty() })
        }
        val cutoff = now - WINDOW_DAYS * DAY_MS

        // 明细记录只用来给日志补一行「上次打开」；记录功能关着/明细被裁了就显示 —
        val lastUsedMap = HashMap<String, Long>()
        runCatching {
            for ((pkg, ts) in NotifyCore.getOpenRecords(context)) {
                val prev = lastUsedMap[pkg]
                if (prev == null || ts > prev) lastUsedMap[pkg] = ts
            }
        }

        val removed = ArrayList<Removed>()
        val firstSeen = ArrayList<String>()
        for (pkg in candidates) {
            if (QuickActions.isAction(pkg)) continue
            if (pkg in pinned) continue
            val launchable = try { pm.getLaunchIntentForPackage(pkg) != null } catch (e: Exception) { false }
            if (!launchable) continue   // 已卸载的交给 pruneUninstalledApps
            val addedAt = prefs.getLong(KEY_ADDED_PREFIX + pkg, 0L)
            if (addedAt <= 0L && pkg !in sel) {
                // 只摆在桌面槽位的应用没有「加入队列」时间：第一次看到先记下，满 7 天后再评判，
                // 免得刚摆上去就被清掉
                firstSeen += pkg
                continue
            }
            if (addedAt > cutoff) continue   // 加入不满 7 天，先留着
            val count7 = NotifyCore.countSince(context, cutoff, pkg)
            if (count7 >= min7) continue
            removed.add(Removed(pkg, labelOf(context, pkg), addedAt, lastUsedMap[pkg], count7))
        }
        if (firstSeen.isNotEmpty()) {
            val ed = prefs.edit()
            for (p in firstSeen) ed.putLong(KEY_ADDED_PREFIX + p, now)
            ed.apply()
        }
        if (removed.isEmpty()) return emptyList()

        val removedSet = removed.map { it.pkg }.toSet()
        val kept = sel.filter { it !in removedSet }

        // 槽位同步（必须在改 selected_apps 之前做，rawDesktopSlots 的兜底还依赖旧列表）：
        //  - 某套槽位里挂着被清包 → 先把这套「当前显示」固化成独立槽位（含未自定义时按通知栏同下标
        //    兜底补进来的格子），再剔除被清包。只 remove 槽位 key 不够：非独立套的 rawDesktopSlots
        //    会用 selected_apps 同下标把空位补回，而 selected_apps 前移后同下标已经是另一个应用，
        //    桌面上就会凭空多出重复图标（飞书 / Edge 事件就是这么来的）。
        //  - 某套槽位里没有被清包（纯跟随通知栏）→ 不动它，跟随 selected_apps 自动变短。
        for (wide in booleanArrayOf(true, false)) {
            val prefix = if (wide) "wide_slot_" else "tall_slot_"
            val touched = (0 until NotifyCore.SLOT_POOL_SIZE).any {
                prefs.getString(prefix + it, null) in removedSet
            }
            if (!touched) continue
            val shown = NotifyCore.rawDesktopSlots(context, wide, NotifyCore.SLOT_POOL_SIZE)
            val sed = prefs.edit()
            for (i in 0 until NotifyCore.SLOT_POOL_SIZE) {
                val v = shown.getOrNull(i)?.takeIf { it !in removedSet }
                if (v == null) sed.remove(prefix + i) else sed.putString(prefix + i, v)
            }
            sed.putBoolean(if (wide) "slot_custom_wide" else "slot_custom_tall", true).apply()
        }

        val ed = prefs.edit()
        ed.putString("selected_apps", kept.joinToString(","))
        for (r in removed) ed.remove(KEY_ADDED_PREFIX + r.pkg)
        ed.apply()
        for (wide in booleanArrayOf(true, false)) NotifyCore.syncSlotEmptyFlag(prefs, wide)

        appendLog(context, min7, removed)
        return removed
    }

    private fun labelOf(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { pkg }

    private fun fmt(ts: Long): String = if (ts <= 0L) "—"
    else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ts))

    private fun dayFmt(ts: Long): String = if (ts <= 0L) "未记录"
    else SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(ts))

    private fun logFile(context: Context) = File(context.filesDir, LOG_FILE)

    private fun appendLog(context: Context, min7: Int, removed: List<Removed>) {
        runCatching {
            val head = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            val block = buildString {
                appendLine("[$head] 清理 ${removed.size} 个低频应用（最近 $WINDOW_DAYS 天打开少于 $min7 次）")
                for (r in removed) {
                    appendLine(
                        "  · ${r.label}（${r.pkg}）— 最近 $WINDOW_DAYS 天 ${r.count7} 次，" +
                            "上次打开 ${fmt(r.lastUsedAt ?: 0L)}，加入时间 ${dayFmt(r.addedAt)}"
                    )
                }
            }
            val f = logFile(context)
            val old = if (f.exists()) f.readText() else ""
            var text = block + old
            if (text.length > MAX_LOG_CHARS) text = text.take(MAX_LOG_CHARS)
            f.writeText(text)
        }
    }

    fun logText(context: Context): String =
        runCatching { logFile(context).takeIf { it.exists() }?.readText() ?: "" }.getOrDefault("")

    /** 日志里有几个清理批次（每条以 [ 开头） */
    fun logEntryCount(context: Context): Int =
        logText(context).lineSequence().count { it.startsWith("[") }

    fun clearLog(context: Context) {
        runCatching { logFile(context).delete() }
    }
}
