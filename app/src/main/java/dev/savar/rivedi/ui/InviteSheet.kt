@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.savar.rivedi

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Send
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

/**
 * Title page ⋮ → Share with friends: the film's card in two looks (Lobby card and Ticket, 1.0.3) on the same
 * [SharePage] as Share to your story. Only the film goes on the card, plus your score if you turn it on; no notes
 * (1.0.1 had a note on top; the owner found it cringe, so 1.0.3 took it out). A full page since 0.81.
 */
@Composable
fun InvitePage(t: Title, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val activity = ctx as? Activity
    val prefs = remember { ctx.getSharedPreferences("invite", android.content.Context.MODE_PRIVATE) }
    val looks = InviteStyle.entries
    var look by remember { mutableIntStateOf(looks.indexOfFirst { it.name == prefs.getString("style", null) }.coerceAtLeast(0)) }
    val myScore = remember(t.id) { Store.watchesOf(t.id).firstNotNullOfOrNull { Store.settings.headlineOf(it) }?.let(Scores::text) }
    var showScore by remember { mutableStateOf(prefs.getBoolean("score", false)) }
    var ratings by remember { mutableStateOf(prefs.getBoolean("ratings", true)) }
    val opt = InviteOptions(score = myScore?.takeIf { showScore }, ratings = ratings)

    val bmps = remember { mutableStateMapOf<InviteStyle, Bitmap>() }
    LaunchedEffect(look) { prefs.edit().putString("style", looks[look].name).apply() }
    LaunchedEffect(opt) {
        prefs.edit().putBoolean("score", showScore).putBoolean("ratings", ratings).apply()
        val here = look
        looks.indices.sortedBy { kotlin.math.abs(it - here) }.forEach { i -> bmps[looks[i]] = Story.invite(ctx, t, opt.copy(style = looks[i])) }
    }
    val bmp = bmps[looks[look]]
    val ready = bmp != null && activity != null
    val text = t.name + (t.year?.let { " ($it)" } ?: "")

    androidx.activity.compose.BackHandler { onDismiss() }
    SharePage(
        title = "Share with friends",
        onBack = onDismiss,
        ratio = 4f / 5f,
        looks = looks.map { it.label },
        look = look,
        onLook = { look = it },
        description = "Card for ${t.name}",
        image = { bmps[looks[it]] },
        toggles = buildList {
            if (myScore != null) add(ShareToggle("My score $myScore", showScore) { showScore = !showScore })
            add(ShareToggle("Ratings", ratings) { ratings = !ratings })
        },
        main = ShareAction("Send", ready, { val b = bmp; if (b != null && activity != null) scope.launch { Story.send(activity, b, text) } }) { TargetIcon(Icons.Rounded.Send, it) },
        others = listOf(
            ShareAction("Instagram story", ready, { val b = bmp; if (b != null && activity != null) scope.launch { Story.toInstagram(activity, b) } }) { InstagramGlyph(it) },
            ShareAction("Save", bmp != null, { val b = bmp; if (b != null) scope.launch { nav.toast(if (Story.save(ctx, b, t.name)) "Saved to Pictures/Rivedi" else "Couldn't save") } }) { TargetIcon(Icons.Rounded.Download, it) },
        ),
    )
}
