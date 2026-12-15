@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.savar.rivedi

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Title page ⋮ → Share with friends: the invite card, then Android's share sheet (WhatsApp and the rest). A full page
 * since 0.81, not a bottom sheet.
 */
@Composable
fun InvitePage(t: Title, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(t.id) { bmp = Story.invite(ctx, t) }
    val activity = ctx as? Activity
    val text = t.name + (t.year?.let { " ($it)" } ?: "")

    androidx.activity.compose.BackHandler { onDismiss() }
    Page("Share with friends", onBack = onDismiss, small = true) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp)) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.align(Alignment.CenterHorizontally).height(400.dp).aspectRatio(4f / 5f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val b = bmp
                    if (b == null) LoadingIndicator()
                    else Image(b.asImageBitmap(), contentDescription = "Card for ${t.name}", contentScale = ContentScale.Fit, modifier = Modifier.clip(RoundedCornerShape(20.dp)))
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { val b = bmp; if (b != null && activity != null) scope.launch { Story.send(activity, b, text) } },
                    enabled = bmp != null && activity != null,
                    modifier = Modifier.weight(1f).height(52.dp),
                ) {
                    Icon(Icons.Rounded.Send, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Send")
                }
                FilledTonalButton(
                    onClick = { val b = bmp; if (b != null) scope.launch { nav.toast(if (Story.save(ctx, b, t.name)) "Saved to Pictures/Rivedi" else "Couldn't save") } },
                    enabled = bmp != null,
                    modifier = Modifier.height(52.dp),
                ) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Save")
                }
            }
        }
    }
}
