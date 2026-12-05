package dev.kinetic.feature.log

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import dev.kinetic.analytics.Fix
import dev.kinetic.analytics.Geo
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** What goes on a share card. [legs] are drawn together; with [dayColors] each leg gets its own colour (a trip). */
data class ShareCardData(
    val eyebrow: String,
    val title: String,
    val subtitle: String,
    val hero: Pair<String, String>,
    val stats: List<Pair<String, String>>,
    val legs: List<List<Fix>>,
    /** Per leg, per point speed (m/s) for colouring, or null to colour by leg. */
    val speeds: List<DoubleArray?>,
    val dayColors: Boolean = false,
    /** (distance m, altitude m) along the whole thing, for the profile strip. */
    val profile: List<Pair<Double, Double>> = emptyList(),
    /** With [dayColors]: the day (0-based) of each leg, so a day's rides share a colour. */
    val legDays: List<Int>? = null,
)

enum class CardFormat(val w: Int, val h: Int, val label: String) { STORY(1080, 1920, "Story"), SQUARE(1080, 1350, "Post"), STICKER(1080, 1350, "Sticker") }

object ShareCard {
    private const val BASE = 0xFF060607.toInt()
    private const val INK = 0xFFF6F2EA.toInt()
    private const val DIM = 0xFFA8A49C.toInt()
    private const val FAINT = 0xFF77746E.toInt()
    private const val ACCENT = 0xFFE6CF9F.toInt()
    private val pace = intArrayOf(0xFF5C6383.toInt(), 0xFF9AA0BE.toInt(), 0xFFE6CF9F.toInt(), 0xFFF2D9A6.toInt(), 0xFFD9867B.toInt())
    /** One colour per day of a trip, distinct on dark and on a photo. */
    private val days = intArrayOf(0xFFE6CF9F.toInt(), 0xFF8FB39C.toInt(), 0xFF9AA0BE.toInt(), 0xFFD9867B.toInt(), 0xFFC9A27E.toInt(), 0xFFAEB3CC.toInt(), 0xFFF2D9A6.toInt(), 0xFF6FA3A8.toInt())

    /** The colour of day [i] of a trip (0-based), as ARGB. */
    fun dayColor(i: Int): Int = days[i % days.size]

    private fun face(weight: Int): Typeface = Typeface.create(Typeface.create("google-sans-flex", Typeface.NORMAL), weight, false)

    /**
     * Hides the first and last [m] metres of each leg, so the card never shows where you live or stayed. Legs shorter
     * than twice that are dropped from the drawing (their numbers still count).
     */
    fun trimEnds(legs: List<List<Fix>>, speeds: List<DoubleArray?>, m: Double): Pair<List<List<Fix>>, List<DoubleArray?>> {
        if (m <= 0) return legs to speeds
        val outL = ArrayList<List<Fix>>(); val outS = ArrayList<DoubleArray?>()
        legs.forEachIndexed { k, pts ->
            if (pts.size < 2) return@forEachIndexed
            val cum = DoubleArray(pts.size); for (i in 1 until pts.size) cum[i] = cum[i - 1] + Geo.distance(pts[i - 1], pts[i])
            val total = cum.last()
            if (total < 2 * m + 50) return@forEachIndexed
            val a = cum.indexOfFirst { it >= m }; val b = cum.indexOfLast { it <= total - m }
            if (b - a < 2) return@forEachIndexed
            outL += pts.subList(a, b + 1); outS += speeds.getOrNull(k)?.copyOfRange(a, b + 1)
        }
        return outL to outS
    }

    fun render(d: ShareCardData, format: CardFormat): Bitmap {
        val bmp = Bitmap.createBitmap(format.w, format.h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val w = format.w.toFloat(); val h = format.h.toFloat()
        val clear = format == CardFormat.STICKER
        val pad = 84f
        if (!clear) {
            cv.drawColor(BASE)
            // A warm glow behind the route, like the app's ambient backdrop.
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(w * 0.5f, h * 0.42f, w * 0.85f, 0x33E6CF9F, 0x00060607, Shader.TileMode.CLAMP) }
            cv.drawRect(0f, 0f, w, h, glow)
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK }
        if (clear) text.setShadowLayer(10f, 0f, 2f, 0x99000000.toInt())

        // Header.
        var y = pad + 20f
        text.typeface = face(600); text.textSize = 30f; text.letterSpacing = 0.22f; text.color = ACCENT
        cv.drawText(d.eyebrow.uppercase(), pad, y, text)
        y += 78f
        text.typeface = face(400); text.textSize = 66f; text.letterSpacing = -0.02f; text.color = INK
        cv.drawText(ellipsize(d.title, text, w - 2 * pad), pad, y, text)
        y += 52f
        text.typeface = face(400); text.textSize = 32f; text.letterSpacing = 0f; text.color = if (clear) INK else DIM
        cv.drawText(ellipsize(d.subtitle, text, w - 2 * pad), pad, y, text)

        // Bottom block sizes, so the route gets everything in between.
        val statRows = (d.stats.size + 2) / 3
        val bottomH = 250f + statRows * 132f + (if (d.profile.size > 5) 150f else 0f)
        val routeTop = y + 50f; val routeBottom = h - bottomH
        drawRoutes(cv, d, pad, routeTop, w - pad, routeBottom)

        // Hero number.
        var by = routeBottom + 150f
        text.typeface = face(250); text.textSize = 150f; text.letterSpacing = -0.04f; text.color = INK
        cv.drawText(d.hero.first, pad - 6f, by, text)
        val heroW = text.measureText(d.hero.first)
        text.typeface = face(500); text.textSize = 40f; text.letterSpacing = 0.02f; text.color = ACCENT
        cv.drawText(d.hero.second, pad + heroW + 18f, by, text)
        by += 40f

        // Stats grid, three across.
        val colW = (w - 2 * pad) / 3
        d.stats.take(9).forEachIndexed { i, (k, v) ->
            val cx = pad + (i % 3) * colW; val cy = by + 60f + (i / 3) * 132f
            text.typeface = face(500); text.textSize = 25f; text.letterSpacing = 0.16f; text.color = if (clear) INK else FAINT
            cv.drawText(k.uppercase(), cx, cy, text)
            text.typeface = face(400); text.textSize = 52f; text.letterSpacing = -0.02f; text.color = INK
            cv.drawText(ellipsize(v, text, colW - 16f), cx, cy + 60f, text)
        }
        by += 60f + statRows * 132f

        // Elevation strip.
        if (d.profile.size > 5) {
            val top = by; val bottom = by + 110f
            val total = d.profile.last().first.coerceAtLeast(1.0)
            val lo = d.profile.minOf { it.second }; val span = (d.profile.maxOf { it.second } - lo).coerceAtLeast(20.0)
            val path = Path(); path.moveTo(pad, bottom)
            d.profile.forEach { (x, a) -> path.lineTo(pad + (x / total * (w - 2 * pad)).toFloat(), (bottom - (a - lo) / span * (bottom - top)).toFloat()) }
            path.lineTo(w - pad, bottom); path.close()
            cv.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, top, 0f, bottom, 0x88E6CF9F.toInt(), 0x08E6CF9F, Shader.TileMode.CLAMP) })
            text.typeface = face(500); text.textSize = 24f; text.letterSpacing = 0.14f; text.color = if (clear) INK else FAINT
            cv.drawText("${"%,d".format(lo.toInt())} – ${"%,d".format((lo + span).toInt())} M", pad, bottom + 36f, text)
        }

        // Wordmark.
        text.typeface = face(600); text.textSize = 28f; text.letterSpacing = 0.4f; text.color = if (clear) INK else DIM
        val mark = "KINETIC"
        cv.drawText(mark, w - pad - text.measureText(mark), h - pad + 10f, text)
        return bmp
    }

    private fun drawRoutes(cv: Canvas, d: ShareCardData, l: Float, t: Float, r: Float, b: Float) {
        val all = d.legs.flatten()
        if (all.size < 2) return
        val lat0 = all.sumOf { it.lat } / all.size; val lon0 = all.sumOf { it.lon } / all.size
        val k = Math.toRadians(1.0) * Geo.EARTH_M; val cx = cos(Math.toRadians(lat0))
        fun x(f: Fix) = (f.lon - lon0) * k * cx
        fun y(f: Fix) = (f.lat - lat0) * k
        val minX = all.minOf(::x); val maxX = all.maxOf(::x); val minY = all.minOf(::y); val maxY = all.maxOf(::y)
        val sw = max(maxX - minX, 50.0); val sh = max(maxY - minY, 50.0)
        val scale = min((r - l) / sw, (b - t) / sh)
        val ox = (l + r) / 2 - ((minX + maxX) / 2 * scale).toFloat(); val oy = (t + b) / 2 + ((minY + maxY) / 2 * scale).toFloat()
        fun px(f: Fix) = ox + (x(f) * scale).toFloat()
        fun py(f: Fix) = oy - (y(f) * scale).toFloat()

        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 26f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = 0x26E6CF9F }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 9f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val shadow = Paint(line).apply { color = 0x66000000; strokeWidth = 14f }
        d.legs.forEach { pts ->
            if (pts.size < 2) return@forEach
            val p = Path(); p.moveTo(px(pts[0]), py(pts[0])); for (i in 1 until pts.size) if (pts[i].brk) p.moveTo(px(pts[i]), py(pts[i])) else p.lineTo(px(pts[i]), py(pts[i]))
            cv.drawPath(p, shadow); cv.drawPath(p, glow)
        }
        d.legs.forEachIndexed { li, pts ->
            if (pts.size < 2) return@forEachIndexed
            val sp = d.speeds.getOrNull(li)
            if (d.dayColors || sp == null) {
                line.color = days[(d.legDays?.getOrNull(li) ?: li) % days.size]
                val p = Path(); p.moveTo(px(pts[0]), py(pts[0])); for (i in 1 until pts.size) if (pts[i].brk) p.moveTo(px(pts[i]), py(pts[i])) else p.lineTo(px(pts[i]), py(pts[i]))
                cv.drawPath(p, line)
            } else {
                val moving = sp.filter { it > 0.5 }.sorted()
                val lo = moving.getOrNull((moving.size * 0.1).toInt()) ?: 0.0
                val hi = (moving.getOrNull((moving.size * 0.9).toInt()) ?: (lo + 1)).coerceAtLeast(lo + 0.1)
                for (i in 1 until pts.size) {
                    if (pts[i].brk) continue
                    line.color = ramp(((sp[i] - lo) / (hi - lo)).toFloat())
                    cv.drawLine(px(pts[i - 1]), py(pts[i - 1]), px(pts[i]), py(pts[i]), line)
                }
            }
        }
        // Start ring and finish dot.
        val first = d.legs.firstOrNull { it.size >= 2 }?.first() ?: return; val last = d.legs.last { it.size >= 2 }.last()
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        dot.color = BASE; cv.drawCircle(px(first), py(first), 16f, dot)
        dot.style = Paint.Style.STROKE; dot.strokeWidth = 7f; dot.color = 0xFF8FB39C.toInt(); cv.drawCircle(px(first), py(first), 16f, dot)
        dot.style = Paint.Style.FILL; dot.color = BASE; cv.drawCircle(px(last), py(last), 18f, dot)
        dot.color = INK; cv.drawCircle(px(last), py(last), 11f, dot)
    }

    private fun ramp(t: Float): Int {
        val x = t.coerceIn(0f, 1f) * (pace.size - 1); val i = x.toInt().coerceAtMost(pace.size - 2); val f = x - i
        val a = pace[i]; val b = pace[i + 1]
        fun ch(s: Int) = (((a shr s) and 0xFF) + (((b shr s) and 0xFF) - ((a shr s) and 0xFF)) * f).toInt()
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun ellipsize(s: String, p: Paint, maxW: Float): String {
        if (p.measureText(s) <= maxW) return s
        var e = s; while (e.isNotEmpty() && p.measureText("$e…") > maxW) e = e.dropLast(1)
        return "$e…"
    }
}

/** GPX 1.1 of one or more legs (a trip is one track per leg), for other apps and maps. */
object Gpx {
    private val iso = DateTimeFormatter.ISO_INSTANT

    fun of(name: String, legs: List<Pair<String, List<Fix>>>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<gpx version="1.1" creator="Kinetic" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        append("  <metadata><name>").append(esc(name)).append("</name></metadata>\n")
        legs.forEach { (legName, pts) ->
            append("  <trk><name>").append(esc(legName)).append("</name><trkseg>\n")
            pts.forEachIndexed { i, f ->
                if (i > 0 && f.brk) append("  </trkseg><trkseg>\n")
                append("    <trkpt lat=\"").append("%.6f".format(java.util.Locale.ROOT, f.lat)).append("\" lon=\"").append("%.6f".format(java.util.Locale.ROOT, f.lon)).append("\">")
                f.alt?.let { append("<ele>").append("%.1f".format(java.util.Locale.ROOT, it)).append("</ele>") }
                append("<time>").append(iso.format(Instant.ofEpochMilli(f.t))).append("</time></trkpt>\n")
            }
            append("  </trkseg></trk>\n")
        }
        append("</gpx>\n")
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

/** Hands a card, a GPX file or text to the share sheet (WhatsApp, Instagram, anywhere). Files go through cache only. */
object Sharing {
    private fun dir(ctx: Context) = File(ctx.cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 86_400_000L) it.delete() } }
    private fun uri(ctx: Context, f: File) = FileProvider.getUriForFile(ctx, ctx.packageName + ".photos", f)

    fun image(ctx: Context, bmp: Bitmap, text: String?, name: String) {
        val f = File(dir(ctx), "$name.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val u = uri(ctx, f)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u)
            .apply { text?.let { putExtra(Intent.EXTRA_TEXT, it) }; clipData = ClipData.newRawUri(name, u) }
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun gpx(ctx: Context, gpx: String, name: String) {
        val f = File(dir(ctx), "$name.gpx"); f.writeText(gpx)
        val u = uri(ctx, f)
        val send = Intent(Intent.ACTION_SEND).setType("application/gpx+xml").putExtra(Intent.EXTRA_STREAM, u)
            .apply { clipData = ClipData.newRawUri(name, u) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Export route").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun text(ctx: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        ctx.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun fileName(title: String, atMs: Long): String =
        (title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).ifEmpty { "kinetic" }) + "-" +
            Instant.ofEpochMilli(atMs).atZone(ZoneId.systemDefault()).toLocalDate()
}
