package dev.savar.rivedi

import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import java.io.File

/**
 * The body font: **DM Sans, fixed** (0.93.6, the owner's call: the Font setting is gone). Bundled as Google Fonts'
 * variable file in `assets/fonts/DMSans.ttf` (SIL OFL 1.1, licence beside it), so there's nothing to download and it
 * works offline from the first launch. Each weight is the same file at a `wght` setting. Only the sans: Rivedi's serif
 * (`QuoteFont`) is fixed too. 0.52–0.93.5 offered a short list of Google Fonts downloaded on demand; that code and its
 * files (`files/fonts`) are gone.
 */
object Fonts {
    private const val ASSET = "fonts/DMSans.ttf"

    var fontFamily by mutableStateOf<FontFamily?>(null)
        private set
    private var loaded = false
    private val faces = HashMap<Int, Typeface?>()

    @OptIn(ExperimentalTextApi::class)
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val assets = ctx.applicationContext.assets
        fontFamily = runCatching {
            FontFamily((300..800 step 100).map { w ->
                Font(ASSET, assets, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
            })
        }.getOrNull()
        // The old downloaded fonts (0.52–0.93.5) and the pick, once.
        val prefs = ctx.getSharedPreferences("fonts", Context.MODE_PRIVATE)
        if (prefs.contains("family")) {
            Thread { File(ctx.filesDir, "fonts").deleteRecursively() }.start()
            prefs.edit().clear().apply()
        }
    }

    private val between = HashMap<Int, FontFamily?>()

    /** DM Sans at any weight between the named ones, for a word that thickens as you watch (1.1.0, the tab bar). */
    fun at(ctx: Context, weight: Int): FontFamily? = between.getOrPut(weight) {
        typeface(ctx, weight)?.let { FontFamily(androidx.compose.ui.text.font.Typeface(it)) }
    }

    /** DM Sans as a platform Typeface at [weight], for drawing the story cards. Null only if the file won't load. */
    fun typeface(ctx: Context, weight: Int): Typeface? = synchronized(faces) {
        faces.getOrPut(weight) {
            runCatching {
                Typeface.Builder(ctx.applicationContext.assets, ASSET)
                    .setFontVariationSettings("'wght' $weight")
                    .setWeight(weight)
                    .build()
            }.getOrNull()
        }
    }
}

/**
 * The Diary's logged facts (1.1.0, the owner's pick): months, days, years, counts and scores, never a name or your words.
 * Fragment Mono (SIL OFL 1.1, licence in `assets/fonts/FragmentMono-OFL.txt`), cut to Latin, its plain zero in place of
 * the slashed one (every year has a zero). It comes only in regular, so the medium is that one with thicker strokes.
 * Other scripts fall back to the system font.
 */
internal val MonoFont = FontFamily(
    Font(R.font.mono_regular, FontWeight.Normal),
    Font(R.font.mono_medium, FontWeight.Medium),
)
