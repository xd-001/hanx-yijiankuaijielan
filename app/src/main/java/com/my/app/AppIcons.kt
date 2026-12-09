package com.my.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import java.io.File

/**
 * 图标覆盖层。
 *
 * 三种来源：借用别的 App 的图标、相册选图、恢复系统图标。
 * 存的是「包名 → 来源」，实际加载时再取。
 * 相册选图会落盘到 filesDir/icons，文件名用包名的哈希，避免包名里的点号出问题。
 *
 * 图标包（icon_pack 一条 pref 搞定三态）：
 *   ""              原生系统图标
 *   "cat"           猫猫包（内置 assets/cat_icons，按包名映射）
 *   "custom:<uri>"  自定义包（SAF 选的文件夹，文件名去掉扩展名 = 包名，配不上保持原图）
 */
object AppIcons {

    private const val PREFS = "QuickPrefs"
    private const val KEY_PREFIX = "icon_src_"
    private const val KEY_PACK = "icon_pack"
    private const val PACK_CAT = "cat"
    private const val CUSTOM_TAG = "custom:"
    private const val BORROW_TAG = "borrow:"
    private const val FILE_TAG = "file:"
    private const val FAV_DIR = "favicons"
    private const val CAT_ASSET_DIR = "cat_icons"

    /** 0 = 原生 / 1 = 猫猫 / 2 = 自定义 */
    fun iconPackMode(context: Context): Int {
        val v = prefs(context).getString(KEY_PACK, "") ?: ""
        return when {
            v.startsWith(CUSTOM_TAG) && v.length > CUSTOM_TAG.length -> 2
            v == PACK_CAT -> 1
            else -> 0
        }
    }

    fun setIconPackNative(context: Context) {
        prefs(context).edit().putString(KEY_PACK, "").apply()
    }

    fun setIconPackCat(context: Context) {
        prefs(context).edit().putString(KEY_PACK, PACK_CAT).apply()
    }

    fun setIconPackCustom(context: Context, uri: Uri) {
        prefs(context).edit().putString(KEY_PACK, CUSTOM_TAG + uri.toString()).apply()
    }

    /** 自定义包选过的文件夹；没选过返回 null（选「自定义」时要先去 SAF 挑） */
    fun customPackUri(context: Context): Uri? {
        val v = prefs(context).getString(KEY_PACK, "") ?: return null
        if (!v.startsWith(CUSTOM_TAG) || v.length <= CUSTOM_TAG.length) return null
        return runCatching { Uri.parse(v.removePrefix(CUSTOM_TAG)) }.getOrNull()
    }

    fun isCustomPack(context: Context): Boolean = iconPackMode(context) == 2

    /** 换了文件夹（或换回别的包）后清索引和位图缓存 */
    fun invalidateCustomPack() {
        customIndex = null
        customBitmaps.evictAll()
    }

    /** 这个包有没有对应的猫猫图标（设置页判断能不能开、预览判断能不能用） */
    fun hasCatIcon(context: Context, pkg: String): Boolean {
        if (iconPackMode(context) != 1) return false
        return runCatching { context.assets.list(CAT_ASSET_DIR)?.contains("$pkg.png") == true }.getOrDefault(false)
    }

    private val catBitmaps = object : android.util.LruCache<String, Bitmap>(32) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    private fun catDrawable(context: Context, pkg: String): Drawable? {
        catBitmaps.get(pkg)?.let { return BitmapDrawable(context.resources, it) }
        return runCatching {
            context.assets.open("$CAT_ASSET_DIR/$pkg.png").use {
                BitmapFactory.decodeStream(it)
            }
        }.getOrNull()?.let { bmp ->
            catBitmaps.put(pkg, bmp)
            BitmapDrawable(context.resources, bmp)
        }
    }

    // ---- 自定义图标包（SAF 文件夹，文件名 = 包名.png/webp/jpg） ----

    /** 包名小写 → 文件 Uri。列一次文件夹存住，换文件夹才重建 */
    private var customIndex: MutableMap<String, Uri>? = null
    private val customBitmaps = object : android.util.LruCache<String, Bitmap>(64) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    private fun buildCustomIndex(context: Context, root: Uri): MutableMap<String, Uri>? {
        return runCatching {
            val dir = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, root)
                ?: return null
            val map = mutableMapOf<String, Uri>()
            for (f in dir.listFiles()) {
                val name = f.name ?: continue
                val low = name.lowercase()
                val ext = when {
                    low.endsWith(".png") -> 4
                    low.endsWith(".webp") -> 5
                    low.endsWith(".jpg") || low.endsWith(".jpeg") -> 4
                    else -> 0
                }
                if (ext == 0 || name.length <= ext) continue
                map[name.substring(0, name.length - ext).lowercase()] = f.uri
            }
            map
        }.getOrNull()
    }

    private fun customPackDrawable(context: Context, pkg: String): Drawable? {
        val root = customPackUri(context) ?: return null
        if (customIndex == null) customIndex = buildCustomIndex(context, root)
        val uri = customIndex?.get(pkg.lowercase()) ?: return null
        customBitmaps.get(pkg)?.let { return BitmapDrawable(context.resources, it) }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        }.getOrNull()?.let { bmp ->
            customBitmaps.put(pkg, bmp)
            BitmapDrawable(context.resources, bmp)
        }
    }

    /**
     * 收藏图标：把「当前显示的」图标拍成一张 PNG 存本地。
     *
     * 和「借用」的本质差别：借用只记源包名，源 App 换主题就跟着变；
     * 收藏是留快照，之后换主题、卸载源 App 都不影响，还能套给任何 App。
     */
    fun saveFavorite(context: Context, sourcePkg: String): File? {
        val src = drawable(context, sourcePkg) ?: runCatching {
            context.packageManager.getApplicationIcon(sourcePkg)
        }.getOrNull() ?: return null

        return runCatching {
            val size = 192
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            src.setBounds(0, 0, size, size)
            src.draw(canvas)

            val dir = File(context.filesDir, FAV_DIR).apply { mkdirs() }
            // 同名多次收藏会留下不同时间戳，取最近的那张
            val file = File(dir, "${sourcePkg.hashCode()}_${System.currentTimeMillis()}.png")
            java.io.FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            file
        }.getOrNull()
    }

    /** 从相册导入一张图存进收藏夹（不套给谁，先存着） */
    fun importToFavorites(context: Context, uri: Uri): File? = runCatching {
        val bmp = loadBitmap(context, uri) ?: return null
        val size = 192
        val square = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(square)
        val scale = size.toFloat() / maxOf(bmp.width, bmp.height)
        val w = bmp.width * scale
        val h = bmp.height * scale
        canvas.drawBitmap(bmp, (size - w) / 2f, (size - h) / 2f, null)
        val dir = File(context.filesDir, FAV_DIR).apply { mkdirs() }
        val file = File(dir, "import_${System.currentTimeMillis()}.png")
        java.io.FileOutputStream(file).use { square.compress(Bitmap.CompressFormat.PNG, 100, it) }
        file
    }.getOrNull()

    /** 已收藏的图标，按时间倒序 */
    fun favorites(context: Context): List<File> =
        File(context.filesDir, FAV_DIR).listFiles()?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    /** 把一张本地图标套到目标 App 上（收藏夹和相册共用） */
    fun applyFile(context: Context, targetPkg: String, file: File) {
        prefs(context).edit().putString(KEY_PREFIX + targetPkg, FILE_TAG + file.absolutePath).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 记下「借谁家的图标」 */
    /**
     * 借用图标：直接读源 App 的图标存成快照，只记包名是不够的 ——
     * 万一源 App 被卸载，实时借用就抓空了。存图之后与源 App 完全脱钩。
     */
    fun saveBorrowed(context: Context, targetPkg: String, sourcePkg: String) {
        val src = runCatching {
            context.packageManager.getApplicationIcon(sourcePkg)
        }.getOrNull()
        if (src == null) {
            // 读不到就退回记包名，至少还能显示
            prefs(context).edit().putString(KEY_PREFIX + targetPkg, BORROW_TAG + sourcePkg).apply()
            return
        }
        runCatching {
            val size = 192
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            src.setBounds(0, 0, size, size)
            src.draw(canvas)
            val dir = File(context.filesDir, FAV_DIR).apply { mkdirs() }
            val file = File(dir, "borrow_${sourcePkg.hashCode()}_${System.currentTimeMillis()}.png")
            java.io.FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            prefs(context).edit().putString(KEY_PREFIX + targetPkg, FILE_TAG + file.absolutePath).apply()
        }.onFailure {
            prefs(context).edit().putString(KEY_PREFIX + targetPkg, BORROW_TAG + sourcePkg).apply()
        }
    }

    /** 记下「用本地这张图」 */
    fun saveFromFile(context: Context, targetPkg: String, uri: Uri): Boolean {
        return runCatching {
            val bmp = loadBitmap(context, uri) ?: return false
            val dir = File(context.filesDir, "icons").apply { mkdirs() }
            val file = File(dir, targetPkg.hashCode().toString() + ".png")
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            prefs(context).edit().putString(KEY_PREFIX + targetPkg, FILE_TAG + file.absolutePath).apply()
            true
        }.getOrDefault(false)
    }

    /** 清掉这个应用的覆盖，回到系统图标 */
    fun clear(context: Context, pkg: String) {
        val p = prefs(context)
        val old = p.getString(KEY_PREFIX + pkg, null)
        if (old != null && old.startsWith(FILE_TAG)) {
            runCatching { File(old.removePrefix(FILE_TAG)).delete() }
        }
        p.edit().remove(KEY_PREFIX + pkg).apply()
    }

    /**
     * 取这个应用「应该显示的图标」。
     * 优先级：用户对单个 App 的自定义覆盖 > 猫猫图标包 > null（调用方回落系统图标）。
     */
    fun drawable(context: Context, pkg: String): Drawable? {
        val src = prefs(context).getString(KEY_PREFIX + pkg, null)
        if (src != null) {
            val d = runCatching {
                when {
                    src.startsWith(BORROW_TAG) -> {
                        val from = src.removePrefix(BORROW_TAG)
                        context.packageManager.getApplicationIcon(from)
                    }
                    src.startsWith(FILE_TAG) -> {
                        val file = File(src.removePrefix(FILE_TAG))
                        if (!file.exists()) null else BitmapDrawable(context.resources, BitmapFactory.decodeFile(file.absolutePath))
                    }
                    else -> null
                }
            }.getOrNull()
            if (d != null) return d
        }
        if (iconPackMode(context) == 1) return catDrawable(context, pkg)
        if (isCustomPack(context)) return customPackDrawable(context, pkg)
        return null
    }

    /** 取图标并统一转成 Bitmap（通知栏 RemoteViews 需要位图） */
    fun bitmap(context: Context, pkg: String, size: Int = 64): Bitmap? {
        val d = drawable(context, pkg) ?: runCatching {
            context.packageManager.getApplicationIcon(pkg)
        }.getOrNull() ?: return null
        return runCatching {
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            d.setBounds(0, 0, size, size)
            d.draw(canvas)
            bmp
        }.getOrNull()
    }

    private fun loadBitmap(context: Context, uri: Uri): Bitmap? {
        // 先量一下原图尺寸，避免超大图直接把内存打爆
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
        var sample = 1
        while (opts.outWidth / sample > 256 || opts.outHeight / sample > 256) {
            sample *= 2
        }
        val real = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, real)
        } ?: return null
        // 居中裁成正方形，图标才不会是扁的
        val side = minOf(raw.width, raw.height)
        val x = (raw.width - side) / 2
        val y = (raw.height - side) / 2
        return Bitmap.createBitmap(raw, x, y, side, side)
    }
}
