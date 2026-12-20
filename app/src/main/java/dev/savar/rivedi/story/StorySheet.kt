@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Share a review. Since 1.0.3 the card is the screen ([SharePage]): the card large on its own colours, swipe it or tap a
 * thumbnail for another look, one line of toggles for what's on it, and the dock: Instagram story, send, save. A full
 * page over whatever screen you're on since 0.81 (it was a bottom sheet; the owner finds sheets jittery).
 */
@Composable
fun StoryPage(t: Title, w: Watch, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("story", android.content.Context.MODE_PRIVATE) }
    val looks = StoryTemplate.entries
    var look by remember { mutableIntStateOf(looks.indexOfFirst { it.name == prefs.getString("template", null) }.coerceAtLeast(0)) }
    var opt by remember {
        mutableStateOf(
            StoryOptions(
                count = prefs.getBoolean("count", true),
                score = prefs.getBoolean("score", false),
                how = prefs.getBoolean("setup", true),
                line = prefs.getBoolean("line", true),
            ),
        )
    }
    val bmps = remember { mutableStateMapOf<StoryTemplate, Bitmap>() }
    LaunchedEffect(look) { prefs.edit().putString("template", looks[look].name).apply() }
    LaunchedEffect(opt) {
        prefs.edit().putBoolean("count", opt.count).putBoolean("score", opt.score).putBoolean("setup", opt.how).putBoolean("line", opt.line).apply()
        // The card you're looking at first, then the rest (they're the thumbnails).
        val here = look
        looks.indices.sortedBy { kotlin.math.abs(it - here) }.forEach { i -> bmps[looks[i]] = Story.render(ctx, t, w, opt.copy(template = looks[i])) }
    }
    val toggles = buildList {
        add(ShareToggle("${t.kind.label} number", opt.count) { opt = opt.copy(count = !opt.count) })
        Store.settings.headline?.takeIf { it.id in w.scores }?.let { h -> add(ShareToggle(h.label, opt.score) { opt = opt.copy(score = !opt.score) }) }
        if (HowWatched.line(w) != null) add(ShareToggle("How you watched", opt.how) { opt = opt.copy(how = !opt.how) })
        if (w.line.isNotBlank()) add(ShareToggle("Your line", opt.line) { opt = opt.copy(line = !opt.line) })
    }

    androidx.activity.compose.BackHandler { onDismiss() }
    val (main, others) = storyActions(bmps[looks[look]], "${t.name} ${if (w.dated) w.date.toString() else ""}")
    SharePage(
        title = "Share to your story",
        onBack = onDismiss,
        ratio = 9f / 16f,
        looks = looks.map { it.label },
        look = look,
        onLook = { look = it },
        description = "Story card",
        image = { bmps[looks[it]] },
        toggles = toggles,
        main = main,
        others = others,
    )
}

/**
 * Your year in film (0.46): the card as a page of its own (no sheet), the year's card at full height, and the same
 * three ways out as the story card: Instagram story, share, save.
 */
@Composable
fun YearCardPage(year: Int) {
    val ctx = LocalContext.current
    CardPage("Your $year", "Your year in film", "My year in film $year", year to Store.watches) {
        val r = Insights.recap(Store.diary(), Store.titles, Store.settings.headline?.id, { t -> Critics.imdb(t) }, year)
        Story.yearCard(ctx, r)
    }
}

/** A line you kept as a story card (0.94.51), opened from Rewind's line card. */
@Composable
fun LineCardPage(titleId: String, lineId: String) {
    val ctx = LocalContext.current
    val t = Store.title(titleId)
    val line = t?.lines?.firstOrNull { it.id == lineId }
    CardPage("Share a line", "A line you kept", "A line from ${t?.name.orEmpty()}", line) {
        if (t == null || line == null) null else Story.lineCard(ctx, t, line)
    }
}

/**
 * A story card as a page of its own (the year and line cards): the same [SharePage] as Share to your story, with one
 * look and nothing to toggle, drawn by [render] whenever [key] changes.
 */
@Composable
internal fun CardPage(title: String, description: String, saveName: String, key: Any?, render: suspend () -> Bitmap?) {
    val nav = LocalNav.current
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(key) { bmp = render() }
    val (main, others) = storyActions(bmp, saveName)
    SharePage(
        title = title,
        onBack = { nav.back() },
        ratio = 9f / 16f,
        looks = listOf(description),
        look = 0,
        onLook = {},
        description = description,
        image = { bmp },
        toggles = emptyList(),
        main = main,
        others = others,
    )
}

/** The ways out of a story card: Instagram story (the wide one), send through the share sheet, save to Pictures. */
@Composable
private fun storyActions(bmp: Bitmap?, saveName: String): Pair<ShareAction, List<ShareAction>> {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val activity = ctx as? Activity
    val ready = bmp != null && activity != null
    return ShareAction("Instagram story", ready, { val b = bmp; if (b != null && activity != null) scope.launch { Story.toInstagram(activity, b) } }) { InstagramGlyph(it) } to listOf(
        ShareAction("Send", ready, { val b = bmp; if (b != null && activity != null) scope.launch { Story.share(activity, b) } }) { TargetIcon(Icons.Rounded.Share, it) },
        ShareAction("Save", bmp != null, { val b = bmp; if (b != null) scope.launch { nav.toast(if (Story.save(ctx, b, saveName)) "Saved to Pictures/Rivedi" else "Couldn't save") } }) { TargetIcon(Icons.Rounded.Download, it) },
    )
}
