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
import androidx.compose.foundation.pager.rememberPagerState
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
 * Share a review: the story card in each look side by side to swipe through (1.0.1; it was a row of segments), what's
 * on it as chips, and the round targets it goes to. A full page over whatever screen you're on since 0.81 (it was a
 * bottom sheet; the owner finds sheets jittery): Back closes it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun StoryPage(t: Title, w: Watch, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("story", android.content.Context.MODE_PRIVATE) }
    val looks = StoryTemplate.entries
    val pager = rememberPagerState(
        initialPage = looks.indexOfFirst { it.name == prefs.getString("template", null) }.coerceAtLeast(0),
        pageCount = { looks.size },
    )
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
    LaunchedEffect(pager.settledPage) { prefs.edit().putString("template", looks[pager.settledPage].name).apply() }
    LaunchedEffect(opt) {
        prefs.edit().putBoolean("count", opt.count).putBoolean("score", opt.score).putBoolean("setup", opt.how).putBoolean("line", opt.line).apply()
        // The card you're looking at first, then its neighbours, then the rest.
        val here = pager.currentPage
        looks.indices.sortedBy { kotlin.math.abs(it - here) }.forEach { i -> bmps[looks[i]] = Story.render(ctx, t, w, opt.copy(template = looks[i])) }
    }

    androidx.activity.compose.BackHandler { onDismiss() }
    Page("Share to your story", onBack = onDismiss, small = true) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp)) {
            CardPager(pager, 430.dp, 9f / 16f, looks.map { it.label }, "Story card") { bmps[looks[it]] }
            Spacer(Modifier.height(24.dp))
            Column(Modifier.padding(horizontal = 24.dp)) {
                ShareLabel("On the card")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(opt.count, { opt = opt.copy(count = !opt.count) }) { Text("${t.kind.label} number") }
                    Store.settings.headline?.takeIf { it.id in w.scores }?.let { h -> Chip(opt.score, { opt = opt.copy(score = !opt.score) }) { Text(h.label) } }
                    if (HowWatched.line(w) != null) Chip(opt.how, { opt = opt.copy(how = !opt.how) }) { Text("How you watched") }
                    if (w.line.isNotBlank()) Chip(opt.line, { opt = opt.copy(line = !opt.line) }) { Text("Your line") }
                }
            }
            Spacer(Modifier.height(24.dp))
            StoryActions(bmps[looks[pager.currentPage]], "${t.name} ${if (w.dated) w.date.toString() else ""}")
        }
    }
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
 * A story card as a page of its own (no sheet): the card at full height, drawn by [render] whenever [key] changes,
 * and the three ways out: Instagram story, share, save (as [saveName]).
 */
@Composable
internal fun CardPage(title: String, description: String, saveName: String, key: Any?, render: suspend () -> Bitmap?) {
    val nav = LocalNav.current
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(key) { bmp = render() }
    Page(title, onBack = { nav.back() }) { pad ->
        Column(
            Modifier.fillMaxWidth().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.height(480.dp).aspectRatio(9f / 16f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val b = bmp
                    if (b == null) LoadingIndicator()
                    else Image(b.asImageBitmap(), contentDescription = description, contentScale = ContentScale.Fit, modifier = Modifier.clip(RoundedCornerShape(20.dp)))
                }
            }
            Spacer(Modifier.height(20.dp))
            StoryActions(bmp, saveName)
        }
    }
}

/** The three ways out of a card, as round targets (1.0.1): Instagram story, send, save to Pictures (as [saveName]). */
@Composable
private fun StoryActions(bmp: Bitmap?, saveName: String) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val activity = ctx as? Activity
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        ShareTarget("Story", primary = true, enabled = bmp != null && activity != null, onClick = {
            val b = bmp; if (b != null && activity != null) scope.launch { Story.toInstagram(activity, b) }
        }) { InstagramGlyph(it) }
        ShareTarget("Send", primary = false, enabled = bmp != null && activity != null, onClick = {
            val b = bmp; if (b != null && activity != null) scope.launch { Story.share(activity, b) }
        }) { TargetIcon(Icons.Rounded.Share, it) }
        ShareTarget("Save", primary = false, enabled = bmp != null, onClick = {
            val b = bmp; if (b != null) scope.launch { nav.toast(if (Story.save(ctx, b, saveName)) "Saved to Pictures/Rivedi" else "Couldn't save") }
        }) { TargetIcon(Icons.Rounded.Download, it) }
    }
}
