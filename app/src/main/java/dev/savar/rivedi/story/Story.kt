package dev.savar.rivedi

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.DashPathEffect
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.MetricAffectingSpan
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.DateTimeFormatter
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random

/**
 * The card's look. Poster: the film on its blurred self. Glow (1.0.1): the poster lit by its own colour, the name in the
 * serif. Ticket: a cream stub. Placard: a print on a gallery wall. The share page swipes through them in this order.
 */
enum class StoryTemplate(val label: String) { POSTER("Poster"), GLOW("Glow"), TICKET("Ticket"), PLACARD("Placard") }

/**
 * Share with friends' looks (1.0.3). Lobby card: the poster beside the film's facts, the ratings in a band under them.
 * Ticket: an Admit two stub with the film's name in the serif and its facts on the stub.
 */
enum class InviteStyle(val label: String) { LOBBY("Lobby card"), TICKET("Ticket") }

/** What goes on a Share with friends card besides the film: your score if you chose to show it, and the critics' ratings. */
data class InviteOptions(
    val style: InviteStyle = InviteStyle.LOBBY,
    val score: String? = null,
    val ratings: Boolean = true,
)

/** What goes on the card besides the film itself. The review never does, unless you write a line for it. */
data class StoryOptions(
    val template: StoryTemplate = StoryTemplate.POSTER,
    val count: Boolean = true,
    val score: Boolean = false,
    val how: Boolean = true,
    val line: Boolean = true,
)

/**
 * The Instagram story card (1080×1920), in three looks. Drawn with the platform canvas so it's identical on every
 * phone, in the family's colours (cream + coral + near-black) and the app font. Everything sits between Instagram's
 * top bar (~200 px) and its reply bar (~260 px).
 */
object Story {
    const val W = 1080
    const val H = 1920
    private const val CREAM = 0xFFEEE7DC.toInt()
    private const val PAPER = 0xFFF6F1E9.toInt()
    private const val CORAL = 0xFFE2957A.toInt()
    private const val CORAL_DEEP = 0xFFC8664A.toInt()
    private const val INK = 0xFF0F0F11.toInt()

    /** Everything a template might print, worked out once. */
    private class Facts(
        val name: String,
        val year: String?,
        val credit: String,
        val status: String, // WATCHED, REWATCHED, WATCHING
        val scope: String, // "Season 2" for shows
        val number: Int, // nth film/show of the year, 0 = don't show
        val kind: String,
        val date: String,
        val dateYear: Int,
        val how: Pair<WatchPlace?, WatchCompany?>, // Where / With (0.93.16); (null, null) for none
        val score: String?, // headline score, "8.5"
        val scoreLabel: String, // "Engagement"
        val line: String,
        val seed: Int,
    )

    private class Fonts3(
        val regular: Typeface, val medium: Typeface, val bold: Typeface, val serif: Typeface, val serifItalic: Typeface,
        /** The bundled Newsreader (the system serif is sans on OxygenOS), for Glow. */
        val news: Typeface = serif, val newsItalic: Typeface = serifItalic,
    )

    private fun newsreader(ctx: Context): Pair<Typeface, Typeface> =
        (runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.quote_regular) }.getOrNull() ?: Typeface.SERIF) to
            (runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.quote_italic) }.getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC))

    suspend fun render(ctx: Context, title: Title, watch: Watch, opt: StoryOptions): Bitmap = withContext(Dispatchers.IO) {
        // Wikipedia posters are small (about 250 px wide): decode at full size and draw them a little larger. Fetched
        // into memory only (0.94.48): the disk keeps the 600 px copy, the card gets the original.
        val poster = Images.load(ctx, title.poster, 2000, persist = false)
        val f = Fonts3(
            Fonts.typeface(ctx, 400) ?: Typeface.create(Typeface.DEFAULT, 400, false),
            Fonts.typeface(ctx, 500) ?: Typeface.create(Typeface.DEFAULT, 500, false),
            Fonts.typeface(ctx, 700) ?: Typeface.create(Typeface.DEFAULT, 700, false),
            Typeface.create(Typeface.SERIF, Typeface.NORMAL),
            Typeface.create(Typeface.SERIF, Typeface.ITALIC),
        ).let { base -> newsreader(ctx).let { (n, ni) -> Fonts3(base.regular, base.medium, base.bold, base.serif, base.serifItalic, n, ni) } }
        val n = if (opt.count) Store.yearNumber(watch) else 0
        val facts = Facts(
            name = title.name,
            year = Fmt.years(title), // a show's run: "2022–present"
            credit = title.credit.split(", ").filter { it.isNotBlank() }.take(2).joinToString(" & "),
            status = when {
                watch.watching -> "WATCHING"
                Store.isRewatch(watch) -> "REWATCHED"
                else -> "WATCHED"
            },
            scope = if (title.kind == Kind.TV) Shows.part(watch, title) else "", // "S2"; nothing for the whole show (0.80)
            number = if (watch.precision == Precision.UNKNOWN) 0 else n,
            kind = title.kind.label,
            date = when (watch.precision) {
                Precision.DAY -> DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).format(watch.date)
                Precision.YEAR -> watch.date.year.toString()
                Precision.UNKNOWN -> ""
            },
            dateYear = watch.date.year,
            how = if (opt.how) HowWatched.place(watch) to HowWatched.company(watch) else null to null,
            score = Store.settings.headlineOf(watch)?.takeIf { opt.score }?.let(Scores::text),
            scoreLabel = Store.settings.headline?.label.orEmpty(),
            line = if (opt.line) watch.line.trim() else "",
            seed = (title.id + watch.id).hashCode(),
        )
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        when (opt.template) {
            StoryTemplate.POSTER -> poster(c, facts, poster, f)
            StoryTemplate.GLOW -> glow(c, facts, poster, f, title.glow.firstOrNull())
            StoryTemplate.TICKET -> ticket(c, facts, poster, f)
            StoryTemplate.PLACARD -> placard(c, facts, poster, f)
        }
        bmp
    }

    // ---------- Poster ----------

    private fun poster(c: Canvas, x: Facts, poster: Bitmap?, f: Fonts3) {
        backdrop(c, poster, intArrayOf(0xA60F0F11.toInt(), 0xCC0F0F11.toInt(), 0xF20F0F11.toInt()))

        val pw = 520f
        val ph = 780f
        val px = (W - pw) / 2
        val rect = RectF(px, 270f, px + pw, 270f + ph)
        drawPoster(c, poster, rect, 30f, x.name, f.bold)

        val label = x.status + if (x.scope.isNotBlank()) " · " + x.scope.uppercase(Locale.ENGLISH) else ""
        var y = rect.bottom + 96f
        c.drawText(label, W / 2f, y, paint(f.bold, 30f, CORAL).apply { letterSpacing = 0.3f; textAlign = Paint.Align.CENTER })
        y += 36f
        y += text(c, x.name, f.bold, if (x.name.length > 22) 66f else 82f, CREAM, 90f, y, W - 180, 2, Layout.Alignment.ALIGN_CENTER)
        val meta = listOfNotNull(x.year, x.credit.takeIf { it.isNotBlank() }).joinToString("  ·  ")
        if (meta.isNotBlank()) {
            y += 14f
            y += text(c, meta, f.regular, 36f, withAlpha(CREAM, 0.7f), 90f, y, W - 180, 1, Layout.Alignment.ALIGN_CENTER)
        }
        x.score?.let { pillText ->
            y += 40f
            val p = paint(f.medium, 32f, CORAL)
            val tw = p.measureText(pillText)
            val pill = RectF(W / 2f - tw / 2 - 30, y, W / 2f + tw / 2 + 30, y + 62)
            c.drawRoundRect(pill, 31f, 31f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = CORAL })
            c.drawText(pillText, pill.left + 30, pill.centerY() - (p.descent() + p.ascent()) / 2, p)
            y += 62f
        }

        // Footer, anchored above Instagram's reply bar: number and date, and how you watched above it.
        val footer = listOfNotNull(
            "${x.kind} #${x.number} of ${x.dateYear}".takeIf { x.number > 0 },
            x.date.takeIf { it.isNotBlank() },
        ).joinToString("   ·   ")
        var fy = H - 250f
        val fp = paint(f.medium, 34f, CREAM).apply { textAlign = Paint.Align.CENTER }
        if (footer.isNotEmpty()) c.drawText(footer, W / 2f, fy, fp) else fy += 40f
        val how = howLine(x.how.first, x.how.second)
        if (how.isNotBlank()) {
            fy -= 58f
            val sp = paint(f.regular, 30f, withAlpha(CREAM, 0.6f)).apply { textAlign = Paint.Align.CENTER }
            c.drawText(TextUtils.ellipsize(how, sp, W - 160f, TextUtils.TruncateAt.END).toString(), W / 2f, fy, sp)
        }
        val ruleY = fy - 76f
        c.drawRoundRect(RectF(W / 2f - 28, ruleY, W / 2f + 28, ruleY + 5), 3f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CORAL })

        if (x.line.isNotBlank()) {
            val room = ruleY - 44f - (y + 50f)
            if (room > 56f) {
                text(c, "“${x.line}”", f.serifItalic, 44f, withAlpha(CREAM, 0.92f), 110f, y + 50f, W - 220, (room / 58f).toInt().coerceIn(1, 4), Layout.Alignment.ALIGN_CENTER)
            }
        }
    }

    // ---------- Glow (1.0.1) ----------

    /**
     * The poster on stage, lit from behind by its own colour (the title's glow, else the poster's average), the name in
     * Newsreader, the score as the solid coral pill, your line in the italic serif, and one quiet footer line.
     */
    private fun glow(c: Canvas, x: Facts, poster: Bitmap?, f: Fonts3, tint: Int?) {
        backdrop(c, poster, intArrayOf(0x8C0F0F11.toInt(), 0xC70F0F11.toInt(), 0xF50F0F11.toInt()))
        val light = tint ?: poster?.let { Bitmap.createScaledBitmap(it, 1, 1, true).getPixel(0, 0) }
        if (light != null) {
            c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
                shader = RadialGradient(W / 2f, 640f, 760f, intArrayOf(withAlpha(light, 0.38f), withAlpha(light, 0f)), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            })
        }
        val pw = 540f
        val ph = 810f
        val px = (W - pw) / 2
        val rect = RectF(px, 250f, px + pw, 250f + ph)
        drawPoster(c, poster, rect, 30f, x.name, f.bold)

        val label = x.status + if (x.scope.isNotBlank()) " · " + x.scope.uppercase(Locale.ENGLISH) else ""
        var y = rect.bottom + 92f
        c.drawText(label, W / 2f, y, paint(f.bold, 28f, CORAL).apply { letterSpacing = 0.32f; textAlign = Paint.Align.CENTER })
        y += 30f
        y += text(c, x.name, f.news, if (x.name.length > 22) 78f else 100f, CREAM, 90f, y, W - 180, 2, Layout.Alignment.ALIGN_CENTER)
        val meta = listOfNotNull(x.year, x.credit.takeIf { it.isNotBlank() }).joinToString("  ·  ")
        if (meta.isNotBlank()) {
            y += 12f
            y += text(c, meta, f.regular, 36f, withAlpha(CREAM, 0.68f), 90f, y, W - 180, 1, Layout.Alignment.ALIGN_CENTER)
        }
        x.score?.let { s ->
            y += 36f
            val p = paint(f.medium, 44f, INK)
            val tw = p.measureText(s)
            val pill = RectF(W / 2f - tw / 2 - 28, y, W / 2f + tw / 2 + 28, y + 68)
            c.drawRoundRect(pill, 34f, 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CORAL })
            c.drawText(s, pill.left + 28, pill.centerY() - (p.descent() + p.ascent()) / 2, p)
            y += 68f
        }

        // One footer line above Instagram's reply bar: how you watched, the number, the date.
        val footer = listOfNotNull(
            howLine(x.how.first, x.how.second).takeIf { it.isNotBlank() },
            "${x.kind} #${x.number} of ${x.dateYear}".takeIf { x.number > 0 },
            x.date.takeIf { it.isNotBlank() },
        ).joinToString("   ·   ")
        val fy = H - 250f
        if (footer.isNotEmpty()) {
            val fp = paint(f.medium, 32f, withAlpha(CREAM, 0.62f)).apply { textAlign = Paint.Align.CENTER }
            c.drawText(TextUtils.ellipsize(footer, fp, W - 160f, TextUtils.TruncateAt.END).toString(), W / 2f, fy, fp)
        }
        if (x.line.isNotBlank()) {
            val top = y + 52f
            val room = fy - 90f - top
            if (room > 60f) {
                text(c, "\u201c${x.line}\u201d", f.newsItalic, 52f, withAlpha(CREAM, 0.92f), 120f, top, W - 240, (room / 62f).toInt().coerceIn(1, 3), Layout.Alignment.ALIGN_CENTER)
            }
        }
    }

    // ---------- Ticket ----------

    private const val TW = 860
    private const val TPAD = 44f

    private fun ticket(c: Canvas, x: Facts, poster: Bitmap?, f: Fonts3) {
        backdrop(c, poster, intArrayOf(0xB30F0F11.toInt(), 0xD90F0F11.toInt(), 0xF20F0F11.toInt()))

        // Draw the ticket on its own layer (so the notches can be punched out), shrinking the picture if it's long.
        val maxH = 1440
        var art = 540f
        var stub: Pair<Bitmap, Int>
        while (true) {
            stub = drawTicket(x, poster, f, art)
            if (stub.second <= maxH || art <= 340f) break
            art -= 40f
        }
        val (tb, th) = stub
        val top = 200f + (maxH - th).coerceAtLeast(0) / 2f
        val left = (W - TW) / 2f
        c.save()
        c.rotate(-2.2f, W / 2f, top + th / 2f)
        // Soft shadow from the ticket's own shape.
        val shadow = tb.extractAlpha()
        c.drawBitmap(shadow, left, top + 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xB0000000.toInt()
            maskFilter = BlurMaskFilter(36f, BlurMaskFilter.Blur.NORMAL)
        })
        c.drawBitmap(tb, Rect(0, 0, TW, th), RectF(left, top, left + TW, top + th), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        c.restore()
    }

    /** The ticket on a transparent bitmap and its used height. */
    private fun drawTicket(x: Facts, poster: Bitmap?, f: Fonts3, artH: Float): Pair<Bitmap, Int> {
        val b = Bitmap.createBitmap(TW, 1700, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val inner = TW - 2 * TPAD
        val ink = INK
        val soft = withAlpha(INK, 0.5f)

        // Content first (on a full-height cream card), then trim to what was used.
        c.drawRoundRect(RectF(0f, 0f, TW.toFloat(), 1700f), 34f, 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PAPER })
        grain(c, RectF(0f, 0f, TW.toFloat(), 1700f), x.seed, 0x0F)

        val art = RectF(TPAD, TPAD, TW - TPAD, TPAD + artH)
        drawPoster(c, poster, art, 18f, x.name, f.bold, crop = 0.32f, shadow = false)
        if (poster != null) grain(c, art, x.seed + 1, 0x16)

        var y = art.bottom + 62f
        val small = paint(f.bold, 25f, CORAL_DEEP).apply { letterSpacing = 0.32f }
        c.drawText("ADMIT ONE", TPAD, y, small)
        val status = x.status + if (x.scope.isNotBlank()) " · " + x.scope.uppercase(Locale.ENGLISH) else ""
        c.drawText(status, TW - TPAD, y, paint(f.bold, 25f, soft).apply { letterSpacing = 0.32f; textAlign = Paint.Align.RIGHT })
        y += 26f
        y += text(c, x.name, f.bold, if (x.name.length > 20) 64f else 78f, ink, TPAD, y, inner.toInt(), 2, Layout.Alignment.ALIGN_NORMAL)
        val meta = listOfNotNull(x.year, x.credit.takeIf { it.isNotBlank() }).joinToString("  ·  ")
        if (meta.isNotBlank()) {
            y += 6f
            y += text(c, meta, f.regular, 34f, withAlpha(INK, 0.62f), TPAD, y, inner.toInt(), 1, Layout.Alignment.ALIGN_NORMAL)
        }

        // Perforation, with a notch either side.
        y += 54f
        val perf = y
        c.drawLine(TPAD, perf, TW - TPAD, perf, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(INK, 0.28f); strokeWidth = 4f; pathEffect = DashPathEffect(floatArrayOf(16f, 14f), 0f)
        })
        y += 58f

        // The stub: a little grid of fields, like a real ticket (the score as RATING, no score name).
        val fields = buildList {
            x.score?.let { add("RATING" to "$it / 10") }
            if (x.date.isNotBlank()) add("DATE" to x.date)
            if (x.number > 0) add("NO." to "${x.kind} ${x.number} of ${x.dateYear}")
            x.how.first?.let { add("ON" to it.label) }
            x.how.second?.let { add("WITH" to when (it) { WatchCompany.ALONE -> "Just me"; WatchCompany.SOMEONE -> "Someone"; WatchCompany.GROUP -> "A group" }) }
        }.take(6)
        val col = inner / 2
        fields.chunked(2).forEach { row ->
            var rowH = 0f
            row.forEachIndexed { i, (k, v) ->
                val fx = TPAD + i * col
                c.drawText(k, fx, y + 22f, paint(f.bold, 22f, soft).apply { letterSpacing = 0.28f })
                rowH = maxOf(rowH, 34f + text(c, v, f.medium, 36f, ink, fx, y + 34f, (col - 24).toInt(), 2, Layout.Alignment.ALIGN_NORMAL))
            }
            y += rowH + 30f
        }

        if (x.line.isNotBlank()) {
            y += 6f
            y += text(c, "“${x.line}”", f.serifItalic, 42f, withAlpha(INK, 0.86f), TPAD, y, inner.toInt(), 3, Layout.Alignment.ALIGN_NORMAL)
            y += 34f
        }

        // Barcode, made from the title and the watch so every ticket is its own.
        y += 8f
        val rnd = Random(x.seed)
        var bx = TPAD
        val bar = Paint().apply { color = ink }
        while (bx < TW - TPAD - 10) {
            val w = 2f * (1 + rnd.nextInt(4))
            c.drawRect(bx, y, bx + w, y + 84f, bar)
            bx += w + 2f * (1 + rnd.nextInt(3))
        }
        y += 84f + TPAD
        val h = y.toInt()

        // Trim: clear everything below the ticket and re-round its bottom corners, then punch the notches.
        val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        c.drawRect(0f, h.toFloat(), TW.toFloat(), 1700f, clear)
        val corner = Path().apply {
            addRect(0f, h - 34f, TW.toFloat(), h.toFloat(), Path.Direction.CW)
            val keep = Path().apply { addRoundRect(RectF(0f, 0f, TW.toFloat(), h.toFloat()), 34f, 34f, Path.Direction.CW) }
            op(keep, Path.Op.DIFFERENCE)
        }
        c.drawPath(corner, clear)
        c.drawCircle(0f, perf, 30f, clear)
        c.drawCircle(TW.toFloat(), perf, 30f, clear)

        return b to h
    }

    // ---------- Placard ----------

    private fun placard(c: Canvas, x: Facts, poster: Bitmap?, f: Fonts3) {
        // Warm paper wall, a little darker at the edges, with a fine grain.
        c.drawColor(CREAM)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = RadialGradient(W / 2f, H * 0.4f, H * 0.75f, intArrayOf(0x00000000, 0x22000000), floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP)
        })
        grain(c, RectF(0f, 0f, W.toFloat(), H.toFloat()), x.seed, 0x12)

        // The print: thin black frame, white mat, the poster.
        val pw = 580f
        val ph = 870f
        val mat = 44f
        val frame = 12f
        val fw = pw + 2 * (mat + frame)
        val fh = ph + 2 * (mat + frame)
        val fx = (W - fw) / 2
        val fy = 236f
        val outer = RectF(fx, fy, fx + fw, fy + fh)
        c.drawRect(outer, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; setShadowLayer(40f, 0f, 26f, 0x66000000) })
        c.drawRect(RectF(outer.left + frame, outer.top + frame, outer.right - frame, outer.bottom - frame), Paint().apply { color = 0xFFFBF9F5.toInt() })
        // A faint bevel where the mat is cut.
        val inner = RectF(outer.left + frame + mat, outer.top + frame + mat, outer.right - frame - mat, outer.bottom - frame - mat)
        c.drawRect(RectF(inner.left - 3, inner.top - 3, inner.right + 3, inner.bottom + 3), Paint().apply { color = 0xFFE4DED4.toInt() })
        drawPoster(c, poster, inner, 0f, x.name, f.bold, shadow = false)
        if (poster != null) grain(c, inner, x.seed + 1, 0x14)

        // The wall label, left-aligned under the frame, like a museum's.
        val lx = outer.left
        val lw = fw.toInt()
        var y = outer.bottom + 88f
        x.score?.let {
                c.drawText(it, lx, y, paint(f.bold, 24f, CORAL_DEEP).apply { letterSpacing = 0.3f })
                y += 26f
            }
        if (x.credit.isNotBlank()) {
            y += text(c, x.credit, f.bold, 34f, INK, lx, y, lw, 1, Layout.Alignment.ALIGN_NORMAL) + 4f
        }
        val t = SpannableStringBuilder(x.name).apply {
            setSpan(TypefaceSpanCompat(f.serifItalic), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (x.year != null) append(", ${x.year}")
        }
        y += text(c, t, f.serif, if (x.name.length > 22) 50f else 60f, INK, lx, y, lw, 2, Layout.Alignment.ALIGN_NORMAL)
        val how = howLine(x.how.first, x.how.second)
        if (how.isNotBlank()) {
            y += 10f
            y += text(c, how, f.regular, 30f, withAlpha(INK, 0.6f), lx, y, lw, 2, Layout.Alignment.ALIGN_NORMAL)
        }
        if (x.line.isNotBlank()) {
            y += 30f
            y += text(c, x.line, f.serif, 36f, withAlpha(INK, 0.84f), lx, y, lw, 3, Layout.Alignment.ALIGN_NORMAL)
        }
        val acc = listOfNotNull(
            x.status.takeIf { it != "WATCHED" },
            x.scope.uppercase(Locale.ENGLISH).takeIf { it.isNotBlank() },
            x.date.uppercase(Locale.ENGLISH).takeIf { it.isNotBlank() },
            "NO. ${x.number} OF ${x.dateYear}".takeIf { x.number > 0 },
        ).joinToString("   ")
        y += 36f
        val ap = paint(f.medium, 22f, withAlpha(INK, 0.48f)).apply { letterSpacing = 0.22f }
        c.drawText(TextUtils.ellipsize(acc, ap, lw.toFloat(), TextUtils.TruncateAt.END).toString(), lx, minOf(y + 22f, H - 250f), ap)
    }

    // ---------- Invite (title page → Share with friends) ----------

    const val IW = 1080
    const val IH = 1350

    /**
     * A 4:5 card to send to friends: "let's watch this". Only the film (poster, genres, title, director, runtime,
     * release date, critics' scores), and your score only if you turn it on. Never a note or your review (1.0.1's note
     * on top read as cringe to the owner; 1.0.3 took it out). 4:5 because WhatsApp shows that whole in a chat, where
     * taller images get cut until tapped.
     */
    suspend fun invite(ctx: Context, title: Title, opt: InviteOptions = InviteOptions()): Bitmap = withContext(Dispatchers.IO) {
        val poster = Images.load(ctx, title.poster, 2000, persist = false)
        val bold = Fonts.typeface(ctx, 700) ?: Typeface.create(Typeface.DEFAULT, 700, false)
        val medium = Fonts.typeface(ctx, 500) ?: Typeface.create(Typeface.DEFAULT, 500, false)
        val regular = Fonts.typeface(ctx, 400) ?: Typeface.create(Typeface.DEFAULT, 400, false)
        val news = newsreader(ctx).first
        val bmp = Bitmap.createBitmap(IW, IH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        inviteBackdrop(c, poster)
        when (opt.style) {
            InviteStyle.LOBBY -> lobby(c, title, opt, poster, bold, medium, regular)
            InviteStyle.TICKET -> inviteTicket(c, title, opt, poster, bold, medium, regular, news)
        }
        bmp
    }

    /** The poster blurred to the whole card (shrunk and stretched), under ink that deepens downwards. */
    private fun inviteBackdrop(c: Canvas, poster: Bitmap?) {
        c.drawColor(INK)
        if (poster == null) return
        val small = Bitmap.createScaledBitmap(poster, (poster.width / 14).coerceAtLeast(2), (poster.height / 14).coerceAtLeast(2), true)
        drawCover(c, small, RectF(0f, 0f, IW.toFloat(), IH.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        c.drawRect(0f, 0f, IW.toFloat(), IH.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, IH.toFloat(), intArrayOf(0xA60F0F11.toInt(), 0xD40F0F11.toInt(), 0xF50F0F11.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        })
    }

    private fun runtimeOf(title: Title): String? =
        if (title.kind == Kind.TV) title.seasons?.let { "$it season" + if (it == 1) "" else "s" } else Fmt.runtime(title.runtime)

    private fun inviteScores(title: Title, opt: InviteOptions): List<Score> =
        (listOfNotNull(opt.score?.let { Score("My score", it) }) +
            if (opt.ratings) listOfNotNull(Imdb.rating(title.imdb)?.let { Score("IMDb", it) }) + title.scores else emptyList()).take(3)

    /**
     * Lobby card (1.0.3): the poster on the left, the film's facts beside it (genres in caps, the name large, who made
     * it, the year and runtime, the release in coral), and the ratings in a soft band across the bottom.
     */
    private fun lobby(c: Canvas, title: Title, opt: InviteOptions, poster: Bitmap?, bold: Typeface, medium: Typeface, regular: Typeface) {
        val m = 72f
        val pw = 440f
        val ph = pw * 1.5f
        val gap = 48f
        val tx = m + pw + gap
        val tw = (IW - m - tx).toInt()
        val scores = inviteScores(title, opt)
        val band = 156f
        val total = ph + if (scores.isNotEmpty()) 64f + band else 0f
        val top = (IH - total) / 2

        drawPoster(c, poster, RectF(m, top, m + pw, top + ph), 24f, title.name, bold)

        // The words, measured first so they sit centred against the poster.
        val genres = title.genres.take(2).joinToString("  ·  ").uppercase(Locale.ENGLISH)
        val nameSize = when { title.name.length > 30 -> 50f; title.name.length > 16 -> 58f; else -> 68f }
        val credit = title.credit.split(", ").filter { it.isNotBlank() }.take(2).joinToString(" & ")
        val meta = listOfNotNull(title.year?.toString(), runtimeOf(title)).joinToString("  ·  ")
        val date = releaseLine(title).takeIf { title.year == null || !it.matches(Regex("\\d{4}")) }.orEmpty()
        fun h(text: String, tf: Typeface, size: Float, lines: Int) =
            StaticLayout.Builder.obtain(text, 0, text.length, paint(tf, size, 0), tw).setMaxLines(lines).setLineSpacing(0f, 1.08f).build().height.toFloat()
        val textH = (if (genres.isNotBlank()) paint(medium, 24f, 0).let { it.descent() - it.ascent() } + 22f else 0f) +
            h(title.name, bold, nameSize, 4) +
            (if (credit.isNotBlank()) 22f + h(credit, regular, 31f, 2) else 0f) +
            (if (meta.isNotBlank()) 8f + h(meta, regular, 31f, 1) else 0f) +
            (if (date.isNotBlank()) 22f + h(date, medium, 30f, 2) else 0f)
        var y = top + maxOf(0f, (ph - textH) / 2)
        if (genres.isNotBlank()) {
            val gp = paint(medium, 24f, withAlpha(CREAM, 0.6f)).apply { letterSpacing = 0.16f }
            c.drawText(TextUtils.ellipsize(genres, gp, tw.toFloat(), TextUtils.TruncateAt.END).toString(), tx, y - gp.ascent(), gp)
            y += gp.descent() - gp.ascent() + 22f
        }
        y += text(c, title.name, bold, nameSize, CREAM, tx, y, tw, 4, Layout.Alignment.ALIGN_NORMAL)
        if (credit.isNotBlank()) { y += 22f; y += text(c, credit, regular, 31f, withAlpha(CREAM, 0.74f), tx, y, tw, 2, Layout.Alignment.ALIGN_NORMAL) }
        if (meta.isNotBlank()) { y += 8f; y += text(c, meta, regular, 31f, withAlpha(CREAM, 0.74f), tx, y, tw, 1, Layout.Alignment.ALIGN_NORMAL) }
        if (date.isNotBlank()) { y += 22f; text(c, date, medium, 30f, CORAL, tx, y, tw, 2, Layout.Alignment.ALIGN_NORMAL) }

        // The ratings band: even columns, your score (if shown) first in coral.
        if (scores.isNotEmpty()) {
            val bt = top + ph + 64f
            val r = RectF(m, bt, IW - m, bt + band)
            c.drawRoundRect(r, 30f, 30f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(CREAM, 0.08f) })
            val colW = r.width() / scores.size
            scores.forEachIndexed { i, sc ->
                val cx = r.left + colW * i + colW / 2
                val mine = sc.source == "My score" && i == 0 && opt.score != null
                c.drawText(sc.value, cx, bt + 78f, paint(bold, 54f, if (mine) CORAL else CREAM).apply { textAlign = Paint.Align.CENTER })
                c.drawText(sc.source, cx, bt + 118f, paint(regular, 25f, withAlpha(CREAM, 0.6f)).apply { textAlign = Paint.Align.CENTER })
                if (i > 0) c.drawRect(r.left + colW * i - 1f, bt + 36f, r.left + colW * i + 1f, bt + band - 36f, Paint().apply { color = withAlpha(CREAM, 0.16f) })
            }
        }
    }

    /**
     * Ticket (1.0.3): a cream Admit two stub, tilted on the poster's blur. The poster's art across the top, the film's
     * name in the serif, who made it, then the stub: year, runtime, and your score or IMDb's.
     */
    private fun inviteTicket(c: Canvas, title: Title, opt: InviteOptions, poster: Bitmap?, bold: Typeface, medium: Typeface, regular: Typeface, serif: Typeface) {
        val tw = 860
        val inner = (tw - 2 * TPAD).toInt()
        val seed = title.id.hashCode()
        val credit = title.credit.split(", ").filter { it.isNotBlank() }.take(2).joinToString(" & ")
        val genres = title.genres.take(2).joinToString("  ·  ")
        val by = listOf(credit, genres).filter { it.isNotBlank() }.joinToString("  ·  ")
        val fields = listOfNotNull(
            title.year?.let { "YEAR" to it.toString() },
            runtimeOf(title)?.takeIf { it.isNotBlank() }?.let { (if (title.kind == Kind.TV) "SEASONS" else "RUNTIME") to it },
            opt.score?.let { "MY SCORE" to it } ?: Imdb.rating(title.imdb)?.takeIf { opt.ratings }?.let { "IMDB" to it },
        )
        fun draw(artH: Float): Pair<Bitmap, Int> {
            val b = Bitmap.createBitmap(tw, 1300, Bitmap.Config.ARGB_8888)
            val t = Canvas(b)
            t.drawRoundRect(RectF(0f, 0f, tw.toFloat(), 1300f), 34f, 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PAPER })
            grain(t, RectF(0f, 0f, tw.toFloat(), 1300f), seed, 0x0F)
            val art = RectF(TPAD, TPAD, tw - TPAD, TPAD + artH)
            drawPoster(t, poster, art, 18f, title.name, bold, crop = 0.36f, shadow = false)
            if (poster != null) grain(t, art, seed + 1, 0x16)
            var y = art.bottom + 60f
            t.drawText("ADMIT TWO", TPAD, y, paint(bold, 25f, CORAL_DEEP).apply { letterSpacing = 0.32f })
            y += 24f
            y += text(t, title.name, serif, if (title.name.length > 22) 64f else 84f, INK, TPAD, y, inner, 2, Layout.Alignment.ALIGN_NORMAL)
            if (by.isNotBlank()) {
                y += 10f
                y += text(t, by, regular, 31f, withAlpha(INK, 0.62f), TPAD, y, inner, 1, Layout.Alignment.ALIGN_NORMAL)
            }
            y += 50f
            val perf = y
            t.drawLine(TPAD, perf, tw - TPAD, perf, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(INK, 0.28f); strokeWidth = 4f; pathEffect = DashPathEffect(floatArrayOf(16f, 14f), 0f)
            })
            y += 54f
            if (fields.isNotEmpty()) {
                val col = inner / fields.size
                fields.forEachIndexed { i, (k, v) ->
                    val fx = TPAD + i * col
                    t.drawText(k, fx, y + 22f, paint(bold, 22f, withAlpha(INK, 0.5f)).apply { letterSpacing = 0.28f })
                    t.drawText(v, fx, y + 76f, paint(medium, 40f, if (k == "MY SCORE") CORAL_DEEP else INK))
                }
                y += 96f
            }
            y += TPAD
            val h = y.toInt().coerceAtMost(1300)
            val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
            t.drawRect(0f, h.toFloat(), tw.toFloat(), 1300f, clear)
            val corner = Path().apply {
                addRect(0f, h - 34f, tw.toFloat(), h.toFloat(), Path.Direction.CW)
                op(Path().apply { addRoundRect(RectF(0f, 0f, tw.toFloat(), h.toFloat()), 34f, 34f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
            }
            t.drawPath(corner, clear)
            t.drawCircle(0f, perf, 30f, clear)
            t.drawCircle(tw.toFloat(), perf, 30f, clear)
            return b to h
        }
        var artH = 440f
        var drawn = draw(artH)
        while (drawn.second > 1180 && artH > 260f) { artH -= 40f; drawn = draw(artH) }
        val (tb, th) = drawn
        val top = (IH - th) / 2f
        val left = (IW - tw) / 2f
        c.save()
        c.rotate(-2.2f, IW / 2f, top + th / 2f)
        c.drawBitmap(tb.extractAlpha(), left, top + 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xB0000000.toInt()
            maskFilter = BlurMaskFilter(36f, BlurMaskFilter.Blur.NORMAL)
        })
        c.drawBitmap(tb, Rect(0, 0, tw, th), RectF(left, top, left + tw, top + th), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        c.restore()
    }

    /** "Out 26 Nov 2026", "Released 14 Nov 2025", "First aired Jan 2008"; or just the year. */
    /**
     * How you watched, as one plain line for the card (0.93.16: Where / With only): "At the cinema with a group",
     * "At home, alone", "On the go"; "With someone" when only that's known; "" when neither is.
     */
    internal fun howLine(place: WatchPlace?, company: WatchCompany?): String {
        val where = when (place) {
            WatchPlace.CINEMA -> "At the cinema"
            WatchPlace.HOME_THEATRE -> "In the home theatre"
            WatchPlace.TV_LAPTOP -> "At home"
            WatchPlace.PHONE -> "On my phone"
            null -> null
        }
        val with = when (company) {
            WatchCompany.ALONE -> "alone"
            WatchCompany.SOMEONE -> "with someone"
            WatchCompany.GROUP -> "with a group"
            null -> null
        }
        return when {
            where != null && with != null -> if (company == WatchCompany.ALONE) "$where, alone" else "$where $with"
            where != null -> where
            with != null -> with.replaceFirstChar { it.uppercase() }
            else -> ""
        }
    }

    fun releaseLine(t: Title, today: LocalDate = LocalDate.now()): String {
        val r = t.released
        val (text, start) = when (r.length) {
            10 -> runCatching { LocalDate.parse(r) }.getOrNull()?.let { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).format(it) to it }
            7 -> runCatching { java.time.YearMonth.parse(r) }.getOrNull()?.let { DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH).format(it) to it.atDay(1) }
            4 -> r.toIntOrNull()?.let { r to LocalDate.of(it, 1, 1) }
            else -> null
        } ?: return t.year?.toString().orEmpty()
        val future = start.isAfter(today)
        return when {
            t.kind == Kind.TV && future -> "Premieres $text"
            t.kind == Kind.TV -> "First aired $text"
            future -> "Out $text"
            else -> "Released $text"
        }
    }

    /** The image with a line of text (the title and year), through the share sheet. */
    suspend fun send(activity: Activity, bmp: Bitmap, text: String) {
        val uri = withContext(Dispatchers.IO) {
            val dir = File(activity.cacheDir, "share").apply { mkdirs() }
            val f = File(dir, "rivedi-invite.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(activity, activity.packageName + ".files", f)
        }
        val send = Intent(Intent.ACTION_SEND).setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, text)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { activity.startActivity(Intent.createChooser(send, null)) }
    }

    // ---------- Year in film (0.46) ----------

    /**
     * The year in film: a print on the gallery wall like the Placard, in the bundled serif (Newsreader: the system
     * serif is sans on OxygenOS). Counts, hours, your top-rated title with its poster, and up to three short notes: a
     * hot take, what grew on you, your most-used word. Never review text.
     */
    suspend fun yearCard(ctx: Context, r: Insights.YearRecap): Bitmap = withContext(Dispatchers.IO) {
        val poster = r.top?.first?.poster?.takeIf { it.isNotBlank() }?.let { Images.load(ctx, it, 2000, persist = false) }
        val bold = Fonts.typeface(ctx, 700) ?: Typeface.create(Typeface.DEFAULT, 700, false)
        val medium = Fonts.typeface(ctx, 500) ?: Typeface.create(Typeface.DEFAULT, 500, false)
        val serif = runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.quote_regular) }.getOrNull() ?: Typeface.SERIF
        val italic = runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.quote_italic) }.getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val seed = r.year * 31
        c.drawColor(CREAM)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = RadialGradient(W / 2f, H * 0.4f, H * 0.75f, intArrayOf(0x00000000, 0x22000000), floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP)
        })
        grain(c, RectF(0f, 0f, W.toFloat(), H.toFloat()), seed, 0x12)

        val lx = 110f
        val lw = W - 220
        var y = 250f
        c.drawText("RIVEDI  ·  ${r.year}", lx, y, paint(bold, 26f, CORAL_DEEP).apply { letterSpacing = 0.32f })
        y += 30f
        y += text(c, "My year in film", italic, 96f, INK, lx, y, lw, 2, Layout.Alignment.ALIGN_NORMAL)
        y += 44f

        // Three figures across, like a ticket's printed fields, with a hairline above.
        c.drawRect(lx, y, lx + lw, y + 3f, Paint().apply { color = withAlpha(INK, 0.85f) })
        y += 34f
        val figures = listOf(
            r.films.toString() to if (r.films == 1) "FILM" else "FILMS",
            r.shows.toString() to if (r.shows == 1) "SHOW" else "SHOWS",
            r.hours.toString() to if (r.hours == 1) "HOUR OF FILM" else "HOURS OF FILM",
        )
        val cw = lw / 3f
        figures.forEachIndexed { k, (v, l) ->
            val x = lx + k * cw
            c.drawText(v, x, y + 96f, paint(serif, 112f, INK))
            c.drawText(l, x, y + 142f, paint(medium, 22f, withAlpha(INK, 0.55f)).apply { letterSpacing = 0.2f })
        }
        y += 190f
        c.drawRect(lx, y, lx + lw, y + 2f, Paint().apply { color = withAlpha(INK, 0.25f) })
        y += 56f

        // Top rated: the print in its frame on the left, the words beside it.
        r.top?.let { (t, score) ->
            val pw = 300f
            val ph = 450f
            val frame = RectF(lx, y, lx + pw + 24f, y + ph + 24f)
            c.drawRect(frame, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; setShadowLayer(30f, 0f, 18f, 0x55000000) })
            val inner = RectF(frame.left + 12f, frame.top + 12f, frame.right - 12f, frame.bottom - 12f)
            drawPoster(c, poster, inner, 0f, t.name, bold, shadow = false)
            if (poster != null) grain(c, inner, seed + 1, 0x14)
            val tx = frame.right + 48f
            val tw = (lx + lw - tx).toInt()
            var ty = y + 8f
            c.drawText("TOP RATED", tx, ty + 24f, paint(bold, 24f, CORAL_DEEP).apply { letterSpacing = 0.3f })
            ty += 46f
            ty += text(c, t.name, italic, if (t.name.length > 18) 52f else 64f, INK, tx, ty, tw, 4, Layout.Alignment.ALIGN_NORMAL)
            ty += 14f
            c.drawText(Insights.f1(score), tx, ty + 76f, paint(serif, 88f, CORAL_DEEP))
            y = frame.bottom + 70f
        }

        // Up to three short notes, museum-label style.
        val notes = listOfNotNull(
            r.hotTake?.let { "HOT TAKE" to "${it.label}: ${Insights.f1(it.me)}, IMDb ${Insights.f1(it.crowd)}" },
            r.grew?.let { "GREW ON ME" to "${it.label}: ${Insights.f1(it.from)} → ${Insights.f1(it.to)}" },
            r.word?.let { "MOST-USED WORD" to "\u201c$it\u201d" },
        )
        notes.forEach { (head, body) ->
            if (y > H - 330f) return@forEach
            c.drawText(head, lx, y, paint(bold, 22f, withAlpha(INK, 0.5f)).apply { letterSpacing = 0.28f })
            y += 12f
            y += text(c, body, serif, 42f, INK, lx, y, lw, 2, Layout.Alignment.ALIGN_NORMAL) + 34f
        }
        bmp
    }

    // ---------- A line you kept (0.94.51) ----------

    /**
     * A line you kept as a story card, in the Placard's look: the warm paper wall, the line large in the serif's
     * italic, then the film as a small framed print with who said it, the film and the day you kept it. Only the line
     * itself: never a review, a score or a note.
     */
    suspend fun lineCard(ctx: Context, t: Title, line: Line): Bitmap = withContext(Dispatchers.IO) {
        val poster = t.poster.takeIf { it.isNotBlank() }?.let { Images.load(ctx, it, 2000, persist = false) }
        val bold = Fonts.typeface(ctx, 700) ?: Typeface.create(Typeface.DEFAULT, 700, false)
        val medium = Fonts.typeface(ctx, 500) ?: Typeface.create(Typeface.DEFAULT, 500, false)
        val serif = runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.quote_regular) }.getOrNull() ?: Typeface.SERIF
        val italic = runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.quote_italic) }.getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val seed = (t.id + line.id).hashCode()
        c.drawColor(CREAM)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = RadialGradient(W / 2f, H * 0.4f, H * 0.75f, intArrayOf(0x00000000, 0x22000000), floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP)
        })
        grain(c, RectF(0f, 0f, W.toFloat(), H.toFloat()), seed, 0x12)

        val lx = 110f
        val lw = W - 220
        val quote = "\u201c" + line.text.trim() + "\u201d"
        val size = when {
            quote.length <= 70 -> 88f
            quote.length <= 140 -> 70f
            quote.length <= 240 -> 56f
            else -> 46f
        }
        // The whole block (label, line, rule, print) sits a little above the middle of the card, never higher than 300.
        val qh = text(Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)), quote, italic, size, INK, lx, 0f, lw, 12, Layout.Alignment.ALIGN_NORMAL)
        val block = 60f + qh + 70f + 3f + 60f + 320f
        var y = maxOf(300f, (H - block) / 2f - 60f)
        c.drawText("RIVEDI  \u00b7  A LINE I KEPT", lx, y, paint(bold, 26f, CORAL_DEEP).apply { letterSpacing = 0.32f })
        y += 60f
        y += text(c, quote, italic, size, INK, lx, y, lw, 12, Layout.Alignment.ALIGN_NORMAL)
        y += 70f
        c.drawRect(lx, y, lx + 120f, y + 3f, Paint().apply { color = withAlpha(INK, 0.85f) })
        y += 60f

        // The film as a small print in its frame, and the wall label beside it.
        val pw = 200f
        val ph = 300f
        val frame = RectF(lx, y, lx + pw + 20f, y + ph + 20f)
        c.drawRect(frame, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; setShadowLayer(26f, 0f, 14f, 0x55000000) })
        val inner = RectF(frame.left + 10f, frame.top + 10f, frame.right - 10f, frame.bottom - 10f)
        drawPoster(c, poster, inner, 0f, t.name, bold, shadow = false)
        if (poster != null) grain(c, inner, seed + 1, 0x14)
        val tx = frame.right + 44f
        val tw = (lx + lw - tx).toInt()
        var ty = y + 10f
        if (line.who.isNotBlank()) ty += text(c, line.who.trim(), bold, 36f, INK, tx, ty, tw, 2, Layout.Alignment.ALIGN_NORMAL) + 8f
        val name = SpannableStringBuilder(t.name).apply {
            setSpan(TypefaceSpanCompat(italic), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            t.year?.let { append(", $it") }
        }
        ty += text(c, name, serif, if (t.name.length > 22) 44f else 52f, INK, tx, ty, tw, 3, Layout.Alignment.ALIGN_NORMAL) + 22f
        val kept = "KEPT " + DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).format(
            java.time.Instant.ofEpochMilli(line.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(),
        ).uppercase(Locale.ENGLISH)
        c.drawText(kept, tx, ty + 22f, paint(medium, 22f, withAlpha(INK, 0.5f)).apply { letterSpacing = 0.22f })
        bmp
    }

    // ---------- A Rewind detail page (0.94.60) ----------

    /**
     * A detail page as a story card, in the Placard's look: the page's name and period in coral caps, its sentence
     * in the serif, then its first rows (a title in italic with its score, or a count). Never review text or notes.
     */
    suspend fun detailCard(ctx: Context, d: RewindDetails.Detail, period: String): Bitmap = withContext(Dispatchers.IO) {
        val bold = Fonts.typeface(ctx, 700) ?: Typeface.create(Typeface.DEFAULT, 700, false)
        val medium = Fonts.typeface(ctx, 500) ?: Typeface.create(Typeface.DEFAULT, 500, false)
        val serif = runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.quote_regular) }.getOrNull() ?: Typeface.SERIF
        val italic = runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.quote_italic) }.getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(CREAM)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = RadialGradient(W / 2f, H * 0.4f, H * 0.75f, intArrayOf(0x00000000, 0x22000000), floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP)
        })
        grain(c, RectF(0f, 0f, W.toFloat(), H.toFloat()), d.id.hashCode(), 0x12)
        val lx = 110f
        val lw = W - 220
        var y = 260f
        c.drawText("RIVEDI  \u00b7  " + d.title.uppercase(Locale.ENGLISH) + "  \u00b7  " + period.uppercase(Locale.ENGLISH), lx, y, paint(bold, 26f, CORAL_DEEP).apply { letterSpacing = 0.28f })
        y += 56f
        d.phrase?.let { p ->
            val s = SpannableStringBuilder(p.before)
            if (p.word.isNotEmpty()) {
                val a = s.length
                s.append(p.word)
                s.setSpan(TypefaceSpanCompat(italic), a, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            s.append(p.after)
            y += text(c, s, serif, if (s.length > 90) 58f else 70f, INK, lx, y, lw, 6, Layout.Alignment.ALIGN_NORMAL) + 60f
        }
        c.drawRect(lx, y, lx + 120f, y + 3f, Paint().apply { color = withAlpha(INK, 0.85f) })
        y += 64f
        var left = 11
        for (g in d.groups) {
            if (left <= 1 || y > H - 260f) break
            c.drawText(g.heading.uppercase(Locale.ENGLISH), lx, y + 22f, paint(medium, 22f, withAlpha(INK, 0.5f)).apply { letterSpacing = 0.22f })
            y += 58f
            for (r in g.rows.take(minOf(left, 5))) {
                if (y > H - 200f) break
                val right = listOfNotNull(r.delta, r.score?.let { Scores.text(it) }, r.value).joinToString("   ")
                val rp = paint(medium, 34f, INK)
                val rw = if (right.isEmpty()) 0f else rp.measureText(right)
                val name = if (r.titleId != null) SpannableStringBuilder(r.label).apply { setSpan(TypefaceSpanCompat(italic), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } else r.label
                text(c, name, serif, 42f, INK, lx, y, (lw - rw - 30f).toInt(), 1, Layout.Alignment.ALIGN_NORMAL)
                if (right.isNotEmpty()) c.drawText(right, lx + lw - rw, y + 40f, rp)
                y += 66f
                left--
            }
            y += 30f
        }
        bmp
    }

    // ---------- shared ----------

    /** The poster blurred (shrunk and stretched back) to fill the card, darkened with [shade] top to bottom. */
    private fun backdrop(c: Canvas, poster: Bitmap?, shade: IntArray) {
        c.drawColor(INK)
        if (poster == null) return
        val small = Bitmap.createScaledBitmap(poster, (poster.width / 14).coerceAtLeast(2), (poster.height / 14).coerceAtLeast(2), true)
        val tiny = Bitmap.createScaledBitmap(small, (small.width / 2).coerceAtLeast(2), (small.height / 2).coerceAtLeast(2), true)
        drawCover(c, tiny, RectF(0f, 0f, W.toFloat(), H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), shade, floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        })
    }

    /** The poster cropped to [rect] ([crop] = where the crop centres vertically), or the title on a dark card. */
    private fun drawPoster(c: Canvas, poster: Bitmap?, rect: RectF, radius: Float, name: String, bold: Typeface, crop: Float = 0.5f, shadow: Boolean = true) {
        if (shadow) {
            c.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; setShadowLayer(48f, 0f, 18f, 0x99000000.toInt()) })
        }
        if (poster != null) {
            val sh = BitmapShader(poster, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = maxOf(rect.width() / poster.width, rect.height() / poster.height)
            val dy = (rect.height() - poster.height * scale) * crop
            sh.setLocalMatrix(Matrix().apply {
                setScale(scale, scale)
                postTranslate(rect.left + (rect.width() - poster.width * scale) / 2, rect.top + dy)
            })
            c.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = sh })
        } else {
            c.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF26262A.toInt() })
            val h = StaticLayout.Builder.obtain(name, 0, name.length, paint(bold, 64f, CREAM), (rect.width() - 96).toInt()).setMaxLines(4).build().height
            text(c, name, bold, 64f, CREAM, rect.left + 48, rect.centerY() - h / 2f, (rect.width() - 96).toInt(), 4, Layout.Alignment.ALIGN_CENTER)
        }
    }

    /** Fine paper grain, the same for the same film. */
    private fun grain(c: Canvas, r: RectF, seed: Int, alpha: Int) {
        val rnd = Random(seed)
        val dark = Paint().apply { color = Color.argb(alpha, 60, 40, 20) }
        val light = Paint().apply { color = Color.argb(alpha, 255, 255, 255) }
        repeat((r.width() * r.height() / 90).toInt()) {
            val px = r.left + rnd.nextFloat() * r.width()
            val py = r.top + rnd.nextFloat() * r.height()
            c.drawRect(px, py, px + 2f, py + 2f, if (it % 2 == 0) dark else light)
        }
    }

    private fun paint(tf: Typeface, size: Float, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = size; this.color = color }

    /** Draws wrapped text at (x, top) and returns its height. */
    private fun text(c: Canvas, s: CharSequence, tf: Typeface, size: Float, color: Int, x: Float, top: Float, width: Int, maxLines: Int, align: Layout.Alignment): Float {
        val p = paint(tf, size, color)
        val layout = StaticLayout.Builder.obtain(s, 0, s.length, p, width)
            .setAlignment(align)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setLineSpacing(0f, 1.08f)
            .build()
        c.save()
        c.translate(x, top)
        layout.draw(c)
        c.restore()
        return layout.height.toFloat()
    }

    private fun drawCover(c: Canvas, b: Bitmap, dst: RectF, paint: Paint) {
        val scale = maxOf(dst.width() / b.width, dst.height() / b.height)
        val w = b.width * scale
        val h = b.height * scale
        c.drawBitmap(b, null, RectF(dst.centerX() - w / 2, dst.centerY() - h / 2, dst.centerX() + w / 2, dst.centerY() + h / 2), paint)
    }

    private fun withAlpha(color: Int, a: Float) = Color.argb((a * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))

    /** TypefaceSpan(Typeface) is API 28+; minSdk is 29, but keep it explicit. */
    private class TypefaceSpanCompat(private val tf: Typeface) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) { tp.typeface = tf }
        override fun updateMeasureState(tp: TextPaint) { tp.typeface = tf }
    }

    // ---------- out ----------

    private fun shareFile(ctx: Context, bmp: Bitmap): Uri {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "rivedi-story.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }

    /** Straight into an Instagram story when Instagram accepts it, otherwise the share sheet. */
    suspend fun toInstagram(activity: Activity, bmp: Bitmap) {
        val uri = withContext(Dispatchers.IO) { shareFile(activity, bmp) }
        val ig = "com.instagram.android"
        val intent = Intent("com.instagram.share.ADD_TO_STORY")
            .setDataAndType(uri, "image/png")
            .setPackage(ig)
            .putExtra("source_application", activity.packageName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        activity.grantUriPermission(ig, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val ok = activity.packageManager.resolveActivity(intent, 0) != null &&
            runCatching { activity.startActivity(intent) }.isSuccess
        if (!ok) share(activity, uri)
    }

    suspend fun share(activity: Activity, bmp: Bitmap) {
        val uri = withContext(Dispatchers.IO) { shareFile(activity, bmp) }
        share(activity, uri)
    }

    private fun share(activity: Activity, uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { activity.startActivity(Intent.createChooser(send, null)) }
    }

    /** Saves to Pictures/Rivedi. */
    suspend fun save(ctx: Context, bmp: Bitmap, name: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "Rivedi" } + ".png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Rivedi")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            ctx.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        }.getOrDefault(false)
    }
}
