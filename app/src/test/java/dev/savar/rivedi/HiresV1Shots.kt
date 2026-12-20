package dev.savar.rivedi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.URLEncoder

/**
 * Not a real test (hires v1, 1.0.3): with the network CI has, fetches a few films' real posters from Wikipedia (as
 * Rivedi always did) and from IMDb (hires v1), and draws them side by side at the title page's poster size on the
 * owner's phone, so the difference can be seen without a phone. Writes nothing, and passes, when offline.
 * Delete with HiresV1.kt.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class HiresV1Shots {
    private val out = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }

    private val films = listOf(
        Triple("interstellar", "Interstellar (film)", "tt0816692"),
        Triple("dunkirk", "Dunkirk (2017 film)", "tt5013056"),
        Triple("3_idiots", "3 Idiots", "tt1187043"),
        Triple("oppenheimer", "Oppenheimer (film)", "tt15398776"),
    )

    /** The title page's poster, 146 dp, on a phone at about 3.5× (OnePlus 13s). */
    private val shown = 511

    private fun wikipedia(page: String): String? {
        val q = "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&redirects=1" +
            "&prop=pageimages&piprop=original&pilicense=any&titles=" + URLEncoder.encode(page, "UTF-8")
        val p = JSONObject(Http.get(q)).getJSONObject("query").getJSONArray("pages").getJSONObject(0)
        return p.optJSONObject("original")?.optString("source")?.takeIf { it.isNotBlank() }
    }

    private fun imdb(tconst: String): String? =
        HiresV1.parse(Http.get("${HiresV1.SUGGEST}$tconst.json"), tconst)?.let { HiresV1.sized(it, Images.STORED_PX) }


    @Test fun compare() {
        films.forEach { (name, page, tconst) ->
            val result = runCatching {
                val w = wikipedia(page)?.let { u -> Http.bytes(u).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
                val h = imdb(tconst)?.let { u -> Http.bytes(u).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
                if (w == null || h == null) error("wikipedia=${w?.width} imdb=${h?.width}")
                draw(name, w, h)
            }
            println("HiresV1Shots $name: " + (result.exceptionOrNull()?.let { "skipped (${it.javaClass.simpleName}: ${it.message})" } ?: "ok"))
        }
    }

    private fun draw(name: String, wiki: Bitmap, hires: Bitmap) {
        val gap = 24
        val head = 70
        val h = shown * 3 / 2
        val outBmp = Bitmap.createBitmap(shown * 2 + gap * 3, h + head + gap, Bitmap.Config.ARGB_8888)
        val c = Canvas(outBmp)
        c.drawColor(Color.rgb(18, 18, 18))
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 30f }
        listOf("Before: Wikipedia, ${wiki.width} px" to wiki, "Hires v1: IMDb, ${hires.width} px" to hires).forEachIndexed { k, (label, b) ->
            val x = gap + k * (shown + gap)
            c.drawText(label, x.toFloat(), 46f, text)
            // Stretched or squeezed to the shown width with filtering, as the phone draws it; cropped to 2:3.
            val s = Bitmap.createScaledBitmap(b, shown, (b.height * shown.toFloat() / b.width).toInt().coerceAtLeast(1), true)
            val top = ((s.height - h) / 2).coerceAtLeast(0)
            c.drawBitmap(Bitmap.createBitmap(s, 0, top, shown, minOf(h, s.height - top)), x.toFloat(), head.toFloat(), null)
        }
        File(out, "hires_v1_$name.png").outputStream().use { outBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
