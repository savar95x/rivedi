@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ready-made notes for Share with friends (1.0.1), quiet on purpose. "Rewatch?" only for something you've seen. */
private val NotePicks = listOf("Thought of you", "Watch with me?")

/**
 * Title page ⋮ → Share with friends: the card in two looks to swipe through (Poster, and an Admit two ticket since
 * 1.0.1), an optional note that goes on the card and with the message, what else goes on it, and where it goes.
 * The note starts empty: the card says nothing about you unless you add it. A full page since 0.81, not a bottom sheet.
 */
@Composable
fun InvitePage(t: Title, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val activity = ctx as? Activity
    val prefs = remember { ctx.getSharedPreferences("invite", android.content.Context.MODE_PRIVATE) }
    val looks = InviteStyle.entries
    val pager = rememberPagerState(
        initialPage = looks.indexOfFirst { it.name == prefs.getString("style", null) }.coerceAtLeast(0),
        pageCount = { looks.size },
    )
    val seen = remember(t.id) { Store.watchesOf(t.id).isNotEmpty() }
    val myScore = remember(t.id) { Store.watchesOf(t.id).firstNotNullOfOrNull { Store.settings.headlineOf(it) }?.let(Scores::text) }
    val picks = NotePicks + if (seen) listOf("Rewatch?") else emptyList()

    var note by remember { mutableStateOf("") }
    var showScore by remember { mutableStateOf(prefs.getBoolean("score", false)) }
    var ratings by remember { mutableStateOf(prefs.getBoolean("ratings", true)) }
    val opt = InviteOptions(note = note.trim(), score = myScore?.takeIf { showScore }, ratings = ratings)

    val bmps = remember { mutableStateMapOf<InviteStyle, Bitmap>() }
    LaunchedEffect(pager.settledPage) { prefs.edit().putString("style", looks[pager.settledPage].name).apply() }
    LaunchedEffect(opt) {
        prefs.edit().putBoolean("score", showScore).putBoolean("ratings", ratings).apply()
        if (bmps.isNotEmpty()) delay(250) // while you type
        val here = pager.currentPage
        looks.indices.sortedBy { kotlin.math.abs(it - here) }.forEach { i -> bmps[looks[i]] = Story.invite(ctx, t, opt.copy(style = looks[i])) }
    }
    val bmp = bmps[looks[pager.currentPage]]
    val text = listOfNotNull(opt.note.takeIf { it.isNotBlank() }, t.name + (t.year?.let { " ($it)" } ?: "")).joinToString("\n")

    androidx.activity.compose.BackHandler { onDismiss() }
    Page("Share with friends", onBack = onDismiss, small = true) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp)) {
            CardPager(pager, 360.dp, 4f / 5f, looks.map { it.label }, "Card for ${t.name}") { bmps[looks[it]] }
            Spacer(Modifier.height(24.dp))
            Column(Modifier.padding(horizontal = 24.dp)) {
                ShareLabel("A note, if you like")
                val noteStyle = TextStyle(fontFamily = QuoteFont, fontStyle = FontStyle.Italic, fontSize = 19.sp, color = MaterialTheme.colorScheme.onSurface)
                BasicTextField(
                    value = note,
                    onValueChange = { note = it.replace("\n", " ").take(60) },
                    singleLine = true,
                    textStyle = noteStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                        ) {
                            if (note.isEmpty()) Text("Add a note", style = noteStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                            inner()
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    picks.forEach { p -> Chip(note == p, { note = if (note == p) "" else p }) { Text(p) } }
                }
                Spacer(Modifier.height(20.dp))
                ShareLabel("On the card")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (myScore != null) Chip(showScore, { showScore = !showScore }) { Text("My score $myScore") }
                    Chip(ratings, { ratings = !ratings }) { Text("Ratings") }
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                ShareTarget("Send", primary = true, enabled = bmp != null && activity != null, onClick = {
                    val b = bmp; if (b != null && activity != null) scope.launch { Story.send(activity, b, text) }
                }) { TargetIcon(Icons.Rounded.Send, it) }
                ShareTarget("Story", primary = false, enabled = bmp != null && activity != null, onClick = {
                    val b = bmp; if (b != null && activity != null) scope.launch { Story.toInstagram(activity, b) }
                }) { InstagramGlyph(it) }
                ShareTarget("Save", primary = false, enabled = bmp != null, onClick = {
                    val b = bmp; if (b != null) scope.launch { nav.toast(if (Story.save(ctx, b, t.name)) "Saved to Pictures/Rivedi" else "Couldn't save") }
                }) { TargetIcon(Icons.Rounded.Download, it) }
            }
        }
    }
}
