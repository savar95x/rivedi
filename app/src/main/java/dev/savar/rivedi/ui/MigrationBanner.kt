package dev.savar.rivedi

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Force migration v1 (0.94.56, the owner's ask, temporary): a big banner over the top of every screen while old
 * memos are downloaded, converted and uploaded, then what it did, until Close. Goes with [OldMemos]; remove both.
 */
@Composable
fun MigrationBanner() {
    val phase = OldMemos.phase
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            visible = phase != OldMemos.Phase.IDLE,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
        ) {
            Surface(
                modifier = Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, Brand.Coral.copy(alpha = 0.5f)),
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Force migration v2", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Brand.Coral)
                    if (phase == OldMemos.Phase.RUNNING) {
                        Text(OldMemos.step, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        val total = OldMemos.total.coerceAtLeast(1)
                        LinearProgressIndicator(
                            progress = { OldMemos.done.toFloat() / total },
                            modifier = Modifier.fillMaxWidth().padding(end = 8.dp).height(6.dp),
                            color = Brand.Coral,
                            trackColor = Brand.Coral.copy(alpha = 0.18f),
                        )
                        Text(
                            "Packing your voice memos so they take less space. They sound exactly the same. Keep Rivedi open until it finishes.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(OldMemos.result, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { OldMemos.close() }) { Text("Close", color = Color.Unspecified) }
                        }
                    }
                }
            }
        }
    }
}
