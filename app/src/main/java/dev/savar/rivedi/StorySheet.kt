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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
 * Preview of the story card, what's on it, and where it goes. A full page over whatever screen you're on since 0.81
 * (it was a bottom sheet; the owner finds sheets jittery): Back closes it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun StoryPage(t: Title, w: Watch, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("story", android.content.Context.MODE_PRIVATE) }
    var opt by remember {
        mutableStateOf(
            StoryOptions(
                template = StoryTemplate.entries.firstOrNull { it.name == prefs.getString("template", null) } ?: StoryTemplate.POSTER,
                count = prefs.getBoolean("count", true),
                score = prefs.getBoolean("score", false),
                how = prefs.getBoolean("setup", true),
                line = prefs.getBoolean("line", true),
            ),
        )
    }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(opt) {
        prefs.edit().putString("template", opt.template.name).putBoolean("count", opt.count).putBoolean("score", opt.score)
            .putBoolean("setup", opt.how).putBoolean("line", opt.line).apply()
        bmp = Story.render(ctx, t, w, opt)
    }

    androidx.activity.compose.BackHandler { onDismiss() }
    Page("Share to your story", onBack = onDismiss, small = true) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp)) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.align(Alignment.CenterHorizontally).height(460.dp).aspectRatio(9f / 16f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val b = bmp
                    if (b == null) LoadingIndicator()
                    else Image(b.asImageBitmap(), contentDescription = "Story card", contentScale = ContentScale.Fit, modifier = Modifier.clip(RoundedCornerShape(20.dp)))
                }
            }
            Spacer(Modifier.height(16.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                StoryTemplate.entries.forEachIndexed { i, tpl ->
                    SegmentedButton(
                        selected = opt.template == tpl,
                        onClick = { opt = opt.copy(template = tpl) },
                        shape = SegmentedButtonDefaults.itemShape(i, StoryTemplate.entries.size),
                        colors = segmentColors(),
                    ) { Text(tpl.label) }
                }
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Chip(opt.count, { opt = opt.copy(count = !opt.count) }) { Text("${t.kind.label} number") }
                Store.settings.headline?.takeIf { it.id in w.scores }?.let { h -> Chip(opt.score, { opt = opt.copy(score = !opt.score) }) { Text(h.label) } }
                if (HowWatched.line(w) != null) Chip(opt.how, { opt = opt.copy(how = !opt.how) }) { Text("How you watched") }
                if (w.line.isNotBlank()) Chip(opt.line, { opt = opt.copy(line = !opt.line) }) { Text("Your line") }
            }
            Spacer(Modifier.height(16.dp))
            val activity = ctx as? Activity
            Button(
                onClick = { val b = bmp; if (b != null && activity != null) scope.launch { Story.toInstagram(activity, b) } },
                enabled = bmp != null && activity != null,
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("Instagram story") }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { val b = bmp; if (b != null && activity != null) scope.launch { Story.share(activity, b) } },
                    enabled = bmp != null && activity != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Share")
                }
                FilledTonalButton(
                    onClick = {
                        val b = bmp
                        if (b != null) scope.launch { nav.toast(if (Story.save(ctx, b, "${t.name} ${if (w.dated) w.date.toString() else ""}")) "Saved to Pictures/Rivedi" else "Couldn't save") }
                    },
                    enabled = bmp != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Save")
                }
            }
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
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(year, Store.watches) {
        val r = Insights.recap(Store.diary(), Store.titles, Store.settings.headline?.id, { t -> Critics.imdb(t) }, year)
        bmp = Story.yearCard(ctx, r)
    }
    val activity = ctx as? Activity
    Page("Your $year", onBack = { nav.back() }) { pad ->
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
                    else Image(b.asImageBitmap(), contentDescription = "Your year in film", contentScale = ContentScale.Fit, modifier = Modifier.clip(RoundedCornerShape(20.dp)))
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { val b = bmp; if (b != null && activity != null) scope.launch { Story.toInstagram(activity, b) } },
                enabled = bmp != null && activity != null,
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("Instagram story") }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { val b = bmp; if (b != null && activity != null) scope.launch { Story.share(activity, b) } },
                    enabled = bmp != null && activity != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Share")
                }
                FilledTonalButton(
                    onClick = { val b = bmp; if (b != null) scope.launch { nav.toast(if (Story.save(ctx, b, "My year in film $year")) "Saved to Pictures/Rivedi" else "Couldn't save") } },
                    enabled = bmp != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Save")
                }
            }
        }
    }
}

