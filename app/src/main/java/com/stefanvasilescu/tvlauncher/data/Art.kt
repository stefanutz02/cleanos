package com.stefanvasilescu.tvlauncher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.ColorUtils
import com.stefanvasilescu.tvlauncher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** What to draw. Every kind decodes to roughly the size it is shown at on a 1080p UI. */
sealed interface ArtKey {
    data class Remote(val path: String, val size: String) : ArtKey
    /** 16:9 tile: the TV banner, or the icon on a coloured tile. */
    data class Tile(val app: AppEntry, val large: Boolean = false) : ArtKey
    /** 2:3 card: the icon on a coloured tile. */
    data class Poster(val app: AppEntry) : ArtKey
    /** Tiny, heavily blurred copy for the background. Blurred once, on the CPU, then only stretched. */
    data class Ambient(val source: ArtKey) : ArtKey
}

fun backdrop(title: Title) = (title.backdrop ?: title.poster)?.let { ArtKey.Remote(it, "w780") }
fun poster(title: Title) = (title.poster ?: title.backdrop)?.let { ArtKey.Remote(it, "w342") }

class Art(context: Context, private val apps: Apps) {
    private val disk = File(context.cacheDir, "img").apply { mkdirs() }
    private val gate = Semaphore(3)
    private val memory = object : LruCache<ArtKey, ImageBitmap>(MEMORY_BYTES) {
        override fun sizeOf(key: ArtKey, value: ImageBitmap) = value.width * value.height * 4
    }

    fun peek(key: ArtKey): ImageBitmap? = memory.get(key)

    suspend fun load(key: ArtKey): ImageBitmap? = memory.get(key) ?: withContext(Dispatchers.IO) {
        val software = gate.withPermit { runCatching { render(key) }.getOrNull() }
        // Hardware bitmaps live in GPU memory: no upload hitch on first draw.
        software?.let { it.copy(Bitmap.Config.HARDWARE, false) ?: it }?.asImageBitmap()
            ?.also { memory.put(key, it) }
    }

    fun clear() = memory.evictAll()

    fun trimDisk() {
        var total = 0L
        disk.listFiles()?.sortedByDescending { it.lastModified() }?.forEach {
            total += it.length()
            if (total > DISK_BYTES) it.delete()
        }
    }

    private fun render(key: ArtKey): Bitmap? = when (key) {
        is ArtKey.Remote -> remote(key)
        is ArtKey.Tile -> {
            val scale = if (key.large) 2 else 1
            apps.banner(key.app)?.let { fill(it, 384 * scale, 216 * scale) }
                ?: iconTile(key.app, 384 * scale, 216 * scale, 112 * scale)
        }
        is ArtKey.Poster -> iconTile(key.app, 288, 432, 144)
        is ArtKey.Ambient -> render(key.source)?.let(::ambient)
    }

    /** Downloads without decoding, so the whole row is there when the network is not. */
    suspend fun prefetch(keys: List<ArtKey.Remote>) = withContext(Dispatchers.IO) {
        for (key in keys) gate.withPermit { runCatching { file(key) } }
    }

    private fun file(key: ArtKey.Remote): File {
        val file = File(disk, key.size + key.path.replace('/', '_'))
        if (file.exists()) {
            file.setLastModified(System.currentTimeMillis())
        } else {
            file.writeAtomically(httpGet("${BuildConfig.TMDB_IMG}/${key.size}${key.path}"))
        }
        return file
    }

    private fun remote(key: ArtKey.Remote): Bitmap? {
        val file = file(key)
        return BitmapFactory.decodeFile(file.path) ?: null.also { file.delete() }
    }

    private fun fill(drawable: Drawable, w: Int, h: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val iw = drawable.intrinsicWidth.takeIf { it > 0 } ?: w
        val ih = drawable.intrinsicHeight.takeIf { it > 0 } ?: h
        // Real banners are 16:9 and fill the tile. Squarer artwork is fitted, not cropped.
        val squarish = iw / ih.toFloat() < 1.5f
        val scale = if (squarish) minOf(w / iw.toFloat(), h / ih.toFloat()) else maxOf(w / iw.toFloat(), h / ih.toFloat())
        val dw = (iw * scale).toInt()
        val dh = (ih * scale).toInt()
        val left = (w - dw) / 2
        val top = (h - dh) / 2
        val canvas = Canvas(bitmap)
        canvas.drawColor(TILE)
        drawable.setBounds(left, top, left + dw, top + dh)
        drawable.draw(canvas)
        if (squarish) {
            // Continue the artwork's own edge colour to the sides.
            val edge = bitmap.getPixel(left + 2, h / 2)
            if (Color.alpha(edge) == 255) {
                canvas.drawColor(edge)
                drawable.draw(canvas)
            }
        }
        return bitmap
    }

    private fun iconTile(app: AppEntry, w: Int, h: Int, iconSize: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val drawable = apps.icon(app) ?: return bitmap.also { canvas.drawColor(TILE) }
        val icon = Bitmap.createBitmap(iconSize, iconSize, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, iconSize, iconSize)
        drawable.draw(Canvas(icon))
        val hsl = FloatArray(3).also { ColorUtils.colorToHSL(dominant(icon), it) }
        hsl[1] = hsl[1].coerceAtMost(0.55f)
        hsl[2] = 0.26f
        val top = ColorUtils.HSLToColor(hsl)
        hsl[2] = 0.12f
        val bottom = ColorUtils.HSLToColor(hsl)
        val paint = Paint().apply {
            isDither = true
            shader = android.graphics.LinearGradient(
                0f, 0f, w * 0.4f, h.toFloat(), top, bottom, android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPaint(paint)
        canvas.drawBitmap(icon, (w - iconSize) / 2f, (h - iconSize) / 2f, null)
        return bitmap
    }

    /** Average colour, weighted towards saturated pixels so white and black artwork does not win. */
    private fun dominant(source: Bitmap): Int {
        val small = Bitmap.createScaledBitmap(source, 16, 16, true)
        val pixels = IntArray(256).also { small.getPixels(it, 0, 16, 0, 0, 16, 16) }
        var r = 0f; var g = 0f; var b = 0f; var sum = 0f
        val hsv = FloatArray(3)
        for (p in pixels) {
            Color.colorToHSV(p, hsv)
            val weight = Color.alpha(p) / 255f * (0.02f + hsv[1] * hsv[2])
            r += Color.red(p) * weight; g += Color.green(p) * weight; b += Color.blue(p) * weight
            sum += weight
        }
        return if (sum == 0f) TILE else Color.rgb((r / sum).toInt(), (g / sum).toInt(), (b / sum).toInt())
    }

    private fun ambient(source: Bitmap): Bitmap {
        val tiny = Bitmap.createScaledBitmap(source, 16, 9, true)
            .copy(Bitmap.Config.ARGB_8888, true)
        // Keep colour, drop glare: white artwork must not turn the screen grey.
        val hsv = FloatArray(3)
        for (y in 0 until 9) for (x in 0 until 16) {
            Color.colorToHSV(tiny.getPixel(x, y), hsv)
            hsv[2] = 0.10f + hsv[2] * (0.12f + 0.46f * hsv[1])
            hsv[1] = (hsv[1] * 1.15f).coerceAtMost(0.9f)
            tiny.setPixel(x, y, Color.HSVToColor(hsv))
        }
        val out = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(tiny, null, Rect(0, 0, 160, 90), Paint(Paint.FILTER_BITMAP_FLAG))
        val pixels = IntArray(160 * 90).also { out.getPixels(it, 0, 160, 0, 0, 160, 90) }
        repeat(3) { boxBlur(pixels, 160, 90, 1, 160, 7); boxBlur(pixels, 90, 160, 160, 1, 7) }
        // Darken towards the bottom here, so the screen needs one opaque draw and no scrim on top.
        for (y in 0 until 90) {
            val keep = 0.88f - 0.62f * (y / 89f) * (y / 89f)
            for (x in 0 until 160) {
                val c = pixels[y * 160 + x]
                pixels[y * 160 + x] = Color.rgb(
                    (Color.red(c) * keep + 7 * (1 - keep)).toInt(),
                    (Color.green(c) * keep + 9 * (1 - keep)).toInt(),
                    (Color.blue(c) * keep + 14 * (1 - keep)).toInt(),
                )
            }
        }
        out.setPixels(pixels, 0, 160, 0, 0, 160, 90)
        out.setHasAlpha(false)
        return out
    }

    /** One running-sum pass over [lines] lines of [length] pixels, edges clamped. */
    private fun boxBlur(px: IntArray, length: Int, lines: Int, step: Int, stride: Int, radius: Int) {
        val line = IntArray(length)
        val n = radius * 2 + 1
        for (l in 0 until lines) {
            val start = l * stride
            for (i in 0 until length) line[i] = px[start + i * step]
            var r = 0; var g = 0; var b = 0
            for (i in -radius..radius) {
                val c = line[i.coerceIn(0, length - 1)]
                r += c shr 16 and 255; g += c shr 8 and 255; b += c and 255
            }
            for (i in 0 until length) {
                px[start + i * step] = Color.rgb(r / n, g / n, b / n)
                val add = line[(i + radius + 1).coerceAtMost(length - 1)]
                val sub = line[(i - radius).coerceAtLeast(0)]
                r += (add shr 16 and 255) - (sub shr 16 and 255)
                g += (add shr 8 and 255) - (sub shr 8 and 255)
                b += (add and 255) - (sub and 255)
            }
        }
    }

    private companion object {
        const val MEMORY_BYTES = 40 * 1024 * 1024
        const val DISK_BYTES = 40L * 1024 * 1024
        const val TILE = 0xFF1C2230.toInt()
    }
}
