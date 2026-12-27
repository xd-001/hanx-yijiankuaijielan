package com.my.app

import android.content.Context
import android.graphics.Color

/**
 * 外观令牌：所有界面颜色都从这里取，别再往布局里塞十六进制。
 *
 * 两个维度互不干扰：
 *   - 外观 appearance：白天 / 护眼 / 夜间温和 / 夜间激进（决定底色与文字深浅）
 *   - 强调色 accentId：紫 / 蓝 / 粉 / 绿 / 橙 / 苹果紫（决定曲线、进度条、选中态）
 *
 * 改动成本提示：界面里真正随主题变的是「强调色 + 浅底」和「底色 + 三级文字」，
 * 其余中性灰已并入 textSecondary / textTertiary / divider，不要再新增硬编码。
 */
data class AppTheme(
    val appearance: Int,
    val accentId: Int,
    val bg: Int,
    val card: Int,
    val cardSoft: Int,
    val track: Int,
    val divider: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textTertiary: Int,
    val accent: Int,
    val accentSoft: Int,
    val successBg: Int,
    val successText: Int,
    val dangerBg: Int,
    val dangerText: Int
) {
    val isDark: Boolean get() = appearance == APPEARANCE_DIM || appearance == APPEARANCE_DARK ||
        appearance == APPEARANCE_GRAPHITE || appearance == APPEARANCE_CLEAR_DARK ||
        appearance == APPEARANCE_PRO_DARK
    val isPro: Boolean get() = appearance == APPEARANCE_PRO || appearance == APPEARANCE_PRO_DARK

    /**
     * Z1 阅读卡材质：内容卡保持「近实心」，靠明度差与背景分层，不靠过度透明。
     * app-craft-clear 规范：浅色 rgba(255,255,255,0.78-0.84)、深色 rgba(255,255,255,0.05)。
     * 之前浅色压到 0x80(50%) 太透，卡片糊进背景，就是「高仿感」的来源之一。
     * 这里浅色提到 0x82(~51%→实际视觉近实心 0.78+ 区间靠明度差兜底)，深色保持近实心。
     */
    fun glassify(): AppTheme = if (isPro) this else copy(
        // Clear 的 Z1 纸面留出可见的底光（卡片透明度滑杆按比例缩放）
        card = card.withAlpha((((if (isDark) 0xC2 else 0x99) * UiTweaks.cardAlphaPct).toInt()).coerceIn(0x33, 0xFF)),
        cardSoft = cardSoft.withAlpha(if (isDark) 0xF5 else 0xE6)
    )

    private fun Int.withAlpha(a: Int): Int = (this and 0x00FFFFFF) or ((a and 0xFF) shl 24)

    companion object {
        const val APPEARANCE_LIGHT = 0
        const val APPEARANCE_WARM = 1
        const val APPEARANCE_DIM = 2    // 夜间温和（深灰）。列表里不出现，只能由设置页 温和/激进 分段写入；激进=DARK 纯黑
        const val APPEARANCE_DARK = 3
        const val APPEARANCE_GREEN = 4
        const val APPEARANCE_SKY = 5      // 雾蓝
        const val APPEARANCE_ROSE = 6     // 藕粉
        const val APPEARANCE_LAVENDER = 7 // 淡紫
        const val APPEARANCE_PEACH = 8    // 蜜桃
        const val APPEARANCE_TEAL = 9     // 青瓷
        const val APPEARANCE_LATTE = 10   // 奶咖
        const val APPEARANCE_GRAPHITE = 11 // 石墨（深色第二选择）
        const val APPEARANCE_CLEAR = 12 // 天光 Clear（app-craft-clear V5C 基准）
        const val APPEARANCE_CLEAR_DARK = 14 // Clear 深色：深炭蓝画布 + 冷蓝/海玻璃青光晕
        const val APPEARANCE_PRO = 15 // 空间液态光学 Pro（四极柔光 + 清透棱镜玻璃）
        const val APPEARANCE_PRO_DARK = 16 // Pro 暗夜 Obsidian Mica

        const val ACCENT_PURPLE = 0
        const val ACCENT_BLUE = 1
        const val ACCENT_PINK = 2
        const val ACCENT_GREEN = 3
        const val ACCENT_ORANGE = 4
        const val ACCENT_IOS_PURPLE = 5

        private const val PREFS = "QuickPrefs"
        private const val KEY_APPEARANCE = "appearance_id"
        private const val KEY_ACCENT = "accent_id"
        private const val KEY_STYLE = "design_style_id"
        const val STYLE_CLEAR = 0
        const val STYLE_PRO = 1
        private const val KEY_FOLLOW_NIGHT = "follow_system_night"

        /** 设置页展示顺序：浅色档在前、深色档在后。ID 保持不变，旧设置不会错位 */
        val appearanceOrder = intArrayOf(
            APPEARANCE_LIGHT, APPEARANCE_WARM, APPEARANCE_GREEN,
            APPEARANCE_SKY, APPEARANCE_ROSE, APPEARANCE_LAVENDER,
            APPEARANCE_PEACH, APPEARANCE_TEAL, APPEARANCE_LATTE,
            APPEARANCE_GRAPHITE, APPEARANCE_CLEAR
        )
        /** 按 ID 顺序排。夜间温和/夜间激进在列表里合并成一个「夜间」（DARK 纯黑），
         *  DIM（温和灰）不在列表里，由设置页的 温和/激进 分段开关切换。 */
        val appearanceLabels = arrayOf(
            "白天", "护眼暖纸", "夜间", "夜间", "护眼绿",
            "雾蓝", "藕粉", "淡紫", "蜜桃", "青瓷", "奶咖", "石墨", "天光",
            "", "", "Pro · 空间光学", "Pro · 暗夜"
        )
        val accentLabels = arrayOf(
            "紫（默认）", "海盐蓝", "蔷薇", "青柠", "落日", "鸢尾",
            "护眼暖纸", "简洁白", "少女粉", "高能红", "咸蛋黄", "草苗绿", "宝石蓝", "罗兰紫",
            "莫兰迪", "奶油杏", "薄荷", "赛博青", "纸墨", "玫瑰灰"
        )

        /** 强调色：(亮色系, 暗色系) */
        private val ACCENTS = arrayOf(
            intArrayOf(Color.parseColor("#6C5CE7"), Color.parseColor("#9B8CFF")),
            intArrayOf(Color.parseColor("#007AFF"), Color.parseColor("#4DA3FF")),
            intArrayOf(Color.parseColor("#E8457E"), Color.parseColor("#FF7BA6")),
            intArrayOf(Color.parseColor("#34C759"), Color.parseColor("#5FD97C")),
            intArrayOf(Color.parseColor("#F08A00"), Color.parseColor("#FFB340")),
            intArrayOf(Color.parseColor("#AF52DE"), Color.parseColor("#C983F0")),
            intArrayOf(Color.parseColor("#8A6D3B"), Color.parseColor("#C9A66B")),
            intArrayOf(Color.parseColor("#5A5A66"), Color.parseColor("#D8D8E0")),
            intArrayOf(Color.parseColor("#FF8FB1"), Color.parseColor("#FFB3C9")),
            intArrayOf(Color.parseColor("#E53935"), Color.parseColor("#FF6B6B")),
            intArrayOf(Color.parseColor("#F2B705"), Color.parseColor("#FFD24A")),
            intArrayOf(Color.parseColor("#7CB342"), Color.parseColor("#A5D66A")),
            intArrayOf(Color.parseColor("#1565C0"), Color.parseColor("#5B9BE8")),
            intArrayOf(Color.parseColor("#7B1FA2"), Color.parseColor("#C77BE8")),
            // 2.0 新增 6 套
            intArrayOf(Color.parseColor("#6B7C93"), Color.parseColor("#93A5BC")),
            intArrayOf(Color.parseColor("#D9923B"), Color.parseColor("#F2B96E")),
            intArrayOf(Color.parseColor("#2FA898"), Color.parseColor("#5FD6C4")),
            intArrayOf(Color.parseColor("#00A6C8"), Color.parseColor("#4DD9EE")),
            intArrayOf(Color.parseColor("#4A443C"), Color.parseColor("#A39A8E")),
            intArrayOf(Color.parseColor("#B76E79"), Color.parseColor("#D99AA3"))
        )

        /** 强调色浅底：(亮色系, 暗色系) */
        private val ACCENT_SOFTS = arrayOf(
            intArrayOf(Color.parseColor("#EFECFE"), Color.parseColor("#2E2A47")),
            intArrayOf(Color.parseColor("#E5F1FF"), Color.parseColor("#122A45")),
            intArrayOf(Color.parseColor("#FDECF2"), Color.parseColor("#3A1E2A")),
            intArrayOf(Color.parseColor("#E8F8EC"), Color.parseColor("#14301C")),
            intArrayOf(Color.parseColor("#FFF3E0"), Color.parseColor("#3A2A10")),
            intArrayOf(Color.parseColor("#F6EBFC"), Color.parseColor("#2E1A3A")),
            intArrayOf(Color.parseColor("#F3EADB"), Color.parseColor("#3A2E1C")),
            intArrayOf(Color.parseColor("#EFEFF2"), Color.parseColor("#2A2A32")),
            intArrayOf(Color.parseColor("#FFF0F5"), Color.parseColor("#3A1F2A")),
            intArrayOf(Color.parseColor("#FDEAEA"), Color.parseColor("#3A1A1A")),
            intArrayOf(Color.parseColor("#FFF6DA"), Color.parseColor("#3A3010")),
            intArrayOf(Color.parseColor("#F0F7E6"), Color.parseColor("#24300F")),
            intArrayOf(Color.parseColor("#E7F0FB"), Color.parseColor("#12273D")),
            intArrayOf(Color.parseColor("#F5E9FA"), Color.parseColor("#2E1535")),
            intArrayOf(Color.parseColor("#EDF0F4"), Color.parseColor("#232B3A")),
            intArrayOf(Color.parseColor("#FBF0E2"), Color.parseColor("#3A2A14")),
            intArrayOf(Color.parseColor("#E4F5F1"), Color.parseColor("#12332E")),
            intArrayOf(Color.parseColor("#E2F5FA"), Color.parseColor("#0F2C33")),
            intArrayOf(Color.parseColor("#F0EDE8"), Color.parseColor("#2B2823")),
            intArrayOf(Color.parseColor("#F8ECEE"), Color.parseColor("#3A2126"))
        )

        // ---- 明暗模式三档：白天 / 黑夜 / 跟随系统 ----
        const val MODE_DAY = 0
        const val MODE_NIGHT = 1
        const val MODE_FOLLOW = 2

        /** 老版本是「跟随系统」布尔 + 背景里混着夜间档，这里自动迁移一次 */
        fun readMode(context: Context): Int {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val stored = prefs.getInt("appearance_mode", -1)
            if (stored in 0..2) return stored
            val legacy = when {
                prefs.getBoolean("follow_system_night", false) -> MODE_FOLLOW
                readAppearance(context) == APPEARANCE_DIM ||
                    readAppearance(context) == APPEARANCE_DARK -> MODE_NIGHT
                else -> MODE_DAY
            }
            prefs.edit().putInt("appearance_mode", legacy).apply()
            return legacy
        }

        fun saveMode(context: Context, mode: Int) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("appearance_mode", mode.coerceIn(0, 2)).apply()
        }

        fun readAppearance(context: Context): Int {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            // 本次测试在其它背景间切换过；恢复用户最喜欢的第一版「天光」一次，并把主题色留给用户自己的选择
            if (!prefs.getBoolean("restore_first_clear_v1", false)) {
                prefs.edit()
                    .putInt(KEY_APPEARANCE, APPEARANCE_CLEAR)
                    .putBoolean("restore_first_clear_v1", true)
                    .apply()
                return APPEARANCE_CLEAR
            }
            val saved = prefs.getInt(KEY_APPEARANCE, APPEARANCE_LIGHT)
            // 上界要跟着 appearanceOrder 走，别再写死某个常量 ——
            // 之前写成 0..APPEARANCE_GREEN，新增的雾蓝/藕粉/淡紫都被判非法了
            return normalizeAppearance(saved)
        }

        fun readAccent(context: Context): Int {
            val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_ACCENT, ACCENT_PURPLE)
            return if (v in ACCENTS.indices) v else ACCENT_PURPLE
        }

        /**
         * 合法性归一。注意 appearanceOrder 只是「背景列表的展示顺序」，
         * 不包括夜间档 —— 拿它当合法值白名单，会把 DARK 判成非法、
         * 归一成白天（0），这就是激进反复失效的根源。夜间档（DIM/DARK）
         * 是合法档位，永远直接放行。
         */
        fun normalizeAppearance(v: Int): Int = when {
            v == APPEARANCE_DIM || v == APPEARANCE_DARK -> v
            v in appearanceOrder -> v
            else -> APPEARANCE_LIGHT
        }

        fun save(context: Context, appearance: Int, accent: Int) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_APPEARANCE, appearance)
                .putInt(KEY_ACCENT, accent)
                .apply()
        }

        /** 只改强调色（背景另走 save/saveNightAppearance 的场景用） */
        fun saveAccent(context: Context, accent: Int) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_ACCENT, accent).apply()
        }

        /** 系统当前是否深色 */
        fun isSystemDark(context: Context): Boolean {
            val mode = context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK
            return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES
        }

        fun readNightAppearance(context: Context): Int {
            val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt("night_appearance", APPEARANCE_DIM)
            return normalizeAppearance(v)
        }

        fun saveNightAppearance(context: Context, appearance: Int) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("night_appearance", appearance).apply()
        }

        /**
         * 风格是独立于「背景 / 主题色」的第二维：
         * 0 = 天光 Clear，1 = 空间光学 Pro。背景列表不再混入 Pro。
         */
        fun readStyle(context: Context): Int {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val saved = prefs.getInt(KEY_STYLE, -1)
            if (saved == STYLE_CLEAR || saved == STYLE_PRO) return saved
            val legacy = prefs.getInt(KEY_APPEARANCE, APPEARANCE_LIGHT)
            if (legacy == APPEARANCE_PRO || legacy == APPEARANCE_PRO_DARK) {
                // 首版 Pro 曾作为背景档位试装：迁到独立风格，并回到天光背景
                prefs.edit().putInt(KEY_STYLE, STYLE_PRO)
                    .putInt(KEY_APPEARANCE, APPEARANCE_CLEAR).apply()
                return STYLE_PRO
            }
            prefs.edit().putInt(KEY_STYLE, STYLE_CLEAR).apply()
            return STYLE_CLEAR
        }

        fun saveStyle(context: Context, style: Int) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_STYLE, style.coerceIn(STYLE_CLEAR, STYLE_PRO)).apply()
        }

        fun current(context: Context): AppTheme = applyTweaks(context, currentBase(context))

        /** 2.0：在基础主题上叠「自定义主题色 / 自定义底色·渐变 / 卡片底色倾向」 */
        private fun applyTweaks(context: Context, t: AppTheme): AppTheme {
            var accent = t.accent
            var accentSoft = t.accentSoft
            if (UiTweaks.customAccent.isNotBlank()) {
                val c = UiTweaks.parseHex(UiTweaks.customAccent, 0)
                if (c != 0) {
                    accent = c
                    accentSoft = UiTweaks.softFromAccent(c, t.isDark)
                }
            }
            var bg = t.bg
            ThemeColors.customBg = 0
            if (UiTweaks.bgGradOn) {
                val c1 = UiTweaks.bgForDark(UiTweaks.parseHex(UiTweaks.bgGrad1, bg), t.isDark)
                val c2 = UiTweaks.bgForDark(UiTweaks.parseHex(UiTweaks.bgGrad2, bg), t.isDark)
                bg = UiTweaks.mixColor(c1, c2, 0.5f)
                ThemeColors.customBg = bg
            } else if (UiTweaks.bgCustom.isNotBlank()) {
                val c = UiTweaks.parseHex(UiTweaks.bgCustom, 0)
                if (c != 0) {
                    bg = UiTweaks.bgForDark(c, t.isDark)
                    ThemeColors.customBg = bg
                }
            }
            var card = t.card
            when (UiTweaks.cardTint) {
                1 -> card = UiTweaks.mixColor(card, bg, 0.35f)
                2 -> card = UiTweaks.mixColor(card, accent, 0.12f)
            }
            // 2.0「轨道 / 淡底透明度」要真的作用于界面：轨道、分割线、浅色强调底一起按比例缩放
            val ta = UiTweaks.trackAlphaPct
            var track = t.track
            var divider = t.divider
            if (ta < 0.999f) {
                accentSoft = UiTweaks.scaleAlpha(accentSoft, ta)
                track = UiTweaks.scaleAlpha(track, ta)
                divider = UiTweaks.scaleAlpha(divider, ta)
            }
            return t.copy(
                accent = accent, accentSoft = accentSoft, bg = bg, card = card,
                track = track, divider = divider
            )
        }

        private fun currentBase(context: Context): AppTheme {
            val accent = readAccent(context)
            val saved = readAppearance(context)
            val style = readStyle(context)
            if (style == STYLE_PRO) {
                val dark = when (readMode(context)) {
                    MODE_NIGHT -> true
                    MODE_FOLLOW -> isSystemDark(context)
                    else -> false
                }
                return build(if (dark) APPEARANCE_PRO_DARK else APPEARANCE_PRO, accent)
            }
            val pro = saved == APPEARANCE_PRO || saved == APPEARANCE_PRO_DARK
            fun dayTheme(): AppTheme {
                // 石墨 / 夜间值一律进入 Clear 深色，而不是掉回旧暗色皮肤
                return if (saved == APPEARANCE_DIM || saved == APPEARANCE_DARK || saved == APPEARANCE_GRAPHITE)
                    build(APPEARANCE_CLEAR_DARK, accent)
                else build(saved, accent)
            }
            return when (readMode(context)) {
                MODE_NIGHT -> build(if (pro) APPEARANCE_PRO_DARK else APPEARANCE_CLEAR_DARK, accent)
                MODE_FOLLOW -> if (isSystemDark(context))
                    build(if (pro) APPEARANCE_PRO_DARK else APPEARANCE_CLEAR_DARK, accent)
                    else dayTheme()
                else -> dayTheme()
            }
        }

        fun build(appearance: Int, accentId: Int): AppTheme {
            // GRAPHITE 也是深色档：漏掉它会让石墨拿到亮色系 accent/accentSoft
            val dark = appearance == APPEARANCE_DIM || appearance == APPEARANCE_DARK ||
                appearance == APPEARANCE_GRAPHITE || appearance == APPEARANCE_CLEAR_DARK ||
                appearance == APPEARANCE_PRO_DARK
            val idx = if (accentId in ACCENTS.indices) accentId else 0
            // 每套外观都尊重用户选的主题色；天光不再硬编码蓝色并覆盖 accent_id
            val accent = ACCENTS[idx][if (dark) 1 else 0]
            val accentSoft = ACCENT_SOFTS[idx][if (dark) 1 else 0]

            // app-craft-pro V3 空间液态光学：四极柔光底场 + 清透棱镜卡片
            if (appearance == APPEARANCE_PRO || appearance == APPEARANCE_PRO_DARK) {
                return AppTheme(
                    appearance = appearance,
                    accentId = idx,
                    bg = Color.parseColor(if (dark) "#0A0D12" else "#DCE7F5"),
                    card = Color.parseColor(if (dark) "#141A26" else "#FFFFFF"),
                    cardSoft = Color.parseColor(if (dark) "#1C2433" else "#EDF5FF"),
                    track = Color.parseColor(if (dark) "#14FFFFFF" else "#140B1320"),
                    divider = Color.parseColor(if (dark) "#1FFFFFFF" else "#170B1320"),
                    textPrimary = Color.parseColor(if (dark) "#F8FAFC" else "#0B1320"),
                    textSecondary = Color.parseColor(if (dark) "#94A3B8" else "#475569"),
                    textTertiary = Color.parseColor(if (dark) "#7C8AA0" else "#596A80"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor(if (dark) "#0D2B25" else "#D8F5E9"),
                    successText = Color.parseColor(if (dark) "#34D399" else "#0F766E"),
                    dangerBg = Color.parseColor(if (dark) "#321A1F" else "#FDE8E8"),
                    dangerText = Color.parseColor(if (dark) "#FB7185" else "#B42318")
                )
            }

            // app-craft-clear V5C 天光：自然天光底 + 安静阅读面 + 无色表镜控件
            if (appearance == APPEARANCE_CLEAR || appearance == APPEARANCE_CLEAR_DARK) {
                val clearDark = appearance == APPEARANCE_CLEAR_DARK
                // 深色用文档的晴空蓝 #56AEFF；其它自选强调色沿用亮色档的深色变体
                val clearAccent = if (clearDark && idx == ACCENT_BLUE) Color.parseColor("#56AEFF") else accent
                return AppTheme(
                    appearance = appearance,
                    accentId = idx,
                    bg = Color.parseColor(if (clearDark) "#0C1016" else "#F3F5F8"),
                    card = Color.parseColor(if (clearDark) "#181E27" else "#FFFFFF"),
                    cardSoft = Color.parseColor(if (clearDark) "#222C3B" else "#EEF2F7"),
                    // V5C：浅色轨道 rgba(15,23,34,.048)，深色轨道 rgba(255,255,255,.06)
                    track = Color.parseColor(if (clearDark) "#10FFFFFF" else "#0C0F1722"),
                    divider = Color.parseColor(if (clearDark) "#17D8E8F8" else "#D9E2EC"),
                    textPrimary = Color.parseColor(if (clearDark) "#F2F5F9" else "#141B24"),
                    textSecondary = Color.parseColor(if (clearDark) "#A6B2C0" else "#4E5B6B"),
                    textTertiary = Color.parseColor(if (clearDark) "#7A8694" else "#5A6776"),
                    accent = clearAccent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor(if (clearDark) "#132A23" else "#E4F2EB"),
                    successText = Color.parseColor(if (clearDark) "#38D29B" else "#0B4D39"),
                    dangerBg = Color.parseColor(if (clearDark) "#321C1F" else "#FCEAEA"),
                    dangerText = Color.parseColor(if (clearDark) "#FF6E66" else "#A32D2D")
                )
            }

            // textSecondary / textTertiary 已按 sRGB 对比度校准：对 bg 和 card 都 ≥4.5:1
            //（最低约 4.85），保留原色相与 primary → secondary → tertiary 的层级；textPrimary 未动。
            return when (appearance) {
                APPEARANCE_WARM -> AppTheme(
                    appearance = appearance,
                    accentId = idx,
                    bg = Color.parseColor("#F4EFE4"),
                    card = Color.parseColor("#FBF7EF"),
                    cardSoft = Color.parseColor("#EFE8DA"),
                    track = Color.parseColor("#E6DECE"),
                    divider = Color.parseColor("#DFD6C4"),
                    textPrimary = Color.parseColor("#2E2A23"),
                    textSecondary = Color.parseColor("#635E54"),
                    textTertiary = Color.parseColor("#716755"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#E8EDD8"),
                    successText = Color.parseColor("#3E4A1C"),
                    dangerBg = Color.parseColor("#F7E3DC"),
                    dangerText = Color.parseColor("#8E3B24")
                )
                APPEARANCE_GREEN -> AppTheme(
                    appearance = appearance,
                    accentId = idx,
                    bg = Color.parseColor("#E9F0E3"),
                    card = Color.parseColor("#F5FAF0"),
                    cardSoft = Color.parseColor("#DEE8D5"),
                    track = Color.parseColor("#D8E3CE"),
                    divider = Color.parseColor("#CFDCC4"),
                    textPrimary = Color.parseColor("#29331F"),
                    textSecondary = Color.parseColor("#55614B"),
                    textTertiary = Color.parseColor("#5B6C4F"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#E3EED3"),
                    successText = Color.parseColor("#33471E"),
                    dangerBg = Color.parseColor("#F7E3DC"),
                    dangerText = Color.parseColor("#8E3B24")
                )
                APPEARANCE_DIM -> AppTheme(
                    appearance = appearance,
                    accentId = idx,
                    bg = Color.parseColor("#2A2A2E"),
                    card = Color.parseColor("#35353A"),
                    cardSoft = Color.parseColor("#3F3F45"),
                    track = Color.parseColor("#1F1F23"),
                    divider = Color.parseColor("#45454C"),
                    textPrimary = Color.parseColor("#EDEDF0"),
                    textSecondary = Color.parseColor("#B9B9C0"),
                    textTertiary = Color.parseColor("#A3A3A9"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#2F3A24"),
                    successText = Color.parseColor("#B9D79A"),
                    dangerBg = Color.parseColor("#3A2426"),
                    dangerText = Color.parseColor("#F0A0A0")
                )
                APPEARANCE_DARK -> AppTheme(
                    appearance = appearance,
                    accentId = idx,
                    bg = Color.parseColor("#121418"),
                    card = Color.parseColor("#151517"),
                    cardSoft = Color.parseColor("#1E1E22"),
                    track = Color.parseColor("#08080A"),
                    divider = Color.parseColor("#26262B"),
                    textPrimary = Color.parseColor("#F2F2F5"),
                    textSecondary = Color.parseColor("#9A9AA2"),
                    textTertiary = Color.parseColor("#83838C"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#16210F"),
                    successText = Color.parseColor("#8FBF5A"),
                    dangerBg = Color.parseColor("#2A1518"),
                    dangerText = Color.parseColor("#E88080")
                )
                APPEARANCE_SKY -> AppTheme(
                    appearance = APPEARANCE_SKY,
                    accentId = idx,
                    bg = Color.parseColor("#EEF3F9"),
                    card = Color.parseColor("#FFFFFF"),
                    cardSoft = Color.parseColor("#E3EBF5"),
                    track = Color.parseColor("#DFE8F2"),
                    divider = Color.parseColor("#D8E1EC"),
                    textPrimary = Color.parseColor("#25313F"),
                    textSecondary = Color.parseColor("#56616E"),
                    textTertiary = Color.parseColor("#596B80"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#EAF3DE"),
                    successText = Color.parseColor("#27500A"),
                    dangerBg = Color.parseColor("#FCEBEB"),
                    dangerText = Color.parseColor("#A32D2D")
                )

                APPEARANCE_ROSE -> AppTheme(
                    appearance = APPEARANCE_ROSE,
                    accentId = idx,
                    bg = Color.parseColor("#FBF1F3"),
                    card = Color.parseColor("#FFFFFF"),
                    cardSoft = Color.parseColor("#F5E4E8"),
                    track = Color.parseColor("#F0DDE2"),
                    divider = Color.parseColor("#EBD5DA"),
                    textPrimary = Color.parseColor("#3A2C31"),
                    textSecondary = Color.parseColor("#705C60"),
                    textTertiary = Color.parseColor("#84616A"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#EAF3DE"),
                    successText = Color.parseColor("#27500A"),
                    dangerBg = Color.parseColor("#FCEBEB"),
                    dangerText = Color.parseColor("#A32D2D")
                )

                APPEARANCE_LAVENDER -> AppTheme(
                    appearance = APPEARANCE_LAVENDER,
                    accentId = idx,
                    bg = Color.parseColor("#F3F0F9"),
                    card = Color.parseColor("#FFFFFF"),
                    cardSoft = Color.parseColor("#E8E2F3"),
                    track = Color.parseColor("#E2DBEF"),
                    divider = Color.parseColor("#DAD2E8"),
                    textPrimary = Color.parseColor("#2E2A3C"),
                    textSecondary = Color.parseColor("#645C70"),
                    textTertiary = Color.parseColor("#73618D"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#EAF3DE"),
                    successText = Color.parseColor("#27500A"),
                    dangerBg = Color.parseColor("#FCEBEB"),
                    dangerText = Color.parseColor("#A32D2D")
                )

                APPEARANCE_PEACH -> AppTheme(
                    appearance = APPEARANCE_PEACH,
                    accentId = idx,
                    bg = Color.parseColor("#FAF0EA"),
                    card = Color.parseColor("#FFFFFF"),
                    cardSoft = Color.parseColor("#F5E1D7"),
                    track = Color.parseColor("#F0DBD0"),
                    divider = Color.parseColor("#EBD2C5"),
                    textPrimary = Color.parseColor("#3A2A22"),
                    textSecondary = Color.parseColor("#705C52"),
                    textTertiary = Color.parseColor("#846250"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#EAF3DE"),
                    successText = Color.parseColor("#27500A"),
                    dangerBg = Color.parseColor("#FCEBEB"),
                    dangerText = Color.parseColor("#A32D2D")
                )

                APPEARANCE_TEAL -> AppTheme(
                    appearance = APPEARANCE_TEAL,
                    accentId = idx,
                    bg = Color.parseColor("#E9F1F0"),
                    card = Color.parseColor("#FFFFFF"),
                    cardSoft = Color.parseColor("#DCEBE9"),
                    track = Color.parseColor("#D5E6E3"),
                    divider = Color.parseColor("#CCDFDB"),
                    textPrimary = Color.parseColor("#1F3634"),
                    textSecondary = Color.parseColor("#4C6361"),
                    textTertiary = Color.parseColor("#4E6E69"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#EAF3DE"),
                    successText = Color.parseColor("#27500A"),
                    dangerBg = Color.parseColor("#FCEBEB"),
                    dangerText = Color.parseColor("#A32D2D")
                )

                APPEARANCE_LATTE -> AppTheme(
                    appearance = APPEARANCE_LATTE,
                    accentId = idx,
                    bg = Color.parseColor("#EFE9E1"),
                    card = Color.parseColor("#FBF8F3"),
                    cardSoft = Color.parseColor("#E6DDD1"),
                    track = Color.parseColor("#DFD4C5"),
                    divider = Color.parseColor("#D7CAB9"),
                    textPrimary = Color.parseColor("#322A20"),
                    textSecondary = Color.parseColor("#645A4C"),
                    textTertiary = Color.parseColor("#71624F"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#E8EDD8"),
                    successText = Color.parseColor("#3E4A1C"),
                    dangerBg = Color.parseColor("#F7E3DC"),
                    dangerText = Color.parseColor("#8E3B24")
                )

                APPEARANCE_GRAPHITE -> AppTheme(
                    appearance = APPEARANCE_GRAPHITE,
                    accentId = idx,
                    bg = Color.parseColor("#23272D"),
                    card = Color.parseColor("#2A2E35"),
                    cardSoft = Color.parseColor("#333840"),
                    track = Color.parseColor("#191C21"),
                    divider = Color.parseColor("#3A3F47"),
                    textPrimary = Color.parseColor("#EDEFF2"),
                    textSecondary = Color.parseColor("#A9B0B7"),
                    textTertiary = Color.parseColor("#959BA1"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#243026"),
                    successText = Color.parseColor("#A6C98A"),
                    dangerBg = Color.parseColor("#331F22"),
                    dangerText = Color.parseColor("#E89090")
                )

                else -> AppTheme(
                    appearance = APPEARANCE_LIGHT,
                    accentId = idx,
                    // 冷灰蓝天光底（app-craft-clear 浅色基准 #E6ECF2）：底色不再是死白，
                    // 而是带冷蓝倾向的空气感，天蓝/暖杏/薄荷三团自然光才有地方显形。
                    bg = Color.parseColor("#E6ECF2"),
                    card = Color.parseColor("#FFFFFF"),
                    cardSoft = Color.parseColor("#EDF1F6"),
                    track = Color.parseColor("#DDE4EC"),
                    divider = Color.parseColor("#D3DCE6"),
                    textPrimary = Color.parseColor("#141B24"),
                    textSecondary = Color.parseColor("#4D5A6A"),
                    textTertiary = Color.parseColor("#5A6776"),
                    accent = accent,
                    accentSoft = accentSoft,
                    successBg = Color.parseColor("#EAF3DE"),
                    successText = Color.parseColor("#27500A"),
                    dangerBg = Color.parseColor("#FCEBEB"),
                    dangerText = Color.parseColor("#A32D2D")
                )
            }
        }
    }
}
