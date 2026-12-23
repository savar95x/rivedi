@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.savar.rivedi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Settings → Bin (0.94.39, the owner's ask: deleting shouldn't be unrecoverable). What was deleted from the screens:
 * Diary entries (score, thoughts, memos), titles (with every watch of them) and titles taken off the watchlist. Each
 * row restores in one tap; Delete forever and Empty bin ask first. After [Bin.DAYS] days things go for good by
 * themselves (`Store.purgeBin`, at start).
 */
@Composable
fun BinPage() {
    val nav = LocalNav.current
    // Reads Store's state, so it follows every restore and delete.
    val items = Store.bin()
    var forever by remember { mutableStateOf<Bin.Item?>(null) }
    var empty by remember { mutableStateOf(false) }
    Page("Bin", onBack = { nav.back() }, serif = true, actions = {
        if (items.isNotEmpty()) TextButton(onClick = { empty = true }) { Text("Empty bin", color = MaterialTheme.colorScheme.error) }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
            item {
                Text(
                    if (items.isEmpty()) "Nothing here. What you delete stays here for ${Bin.DAYS} days, so you can bring it back."
                    else "Deleted things stay here for ${Bin.DAYS} days, then go for good.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = CONTENT_INSET, end = CONTENT_INSET, top = 4.dp, bottom = 20.dp),
                )
            }
            itemsIndexed(items, key = { _, it -> key(it) }) { i, it ->
                BinRow(
                    it, groupShape(i, items.size),
                    Modifier.padding(bottom = if (i == items.lastIndex) 0.dp else ListGap),
                    onRestore = { restore(nav, it) },
                    onForever = { forever = it },
                )
            }
        }
    }
    forever?.let { it ->
        AlertDialog(
            onDismissRequest = { forever = null },
            title = { Text("Delete for good?") },
            text = { Text(foreverText(it)) },
            confirmButton = { TextButton(onClick = { forever = null; deleteForever(it) }) { Text("Delete for good", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { forever = null }) { Text("Cancel") } },
        )
    }
    if (empty) {
        AlertDialog(
            onDismissRequest = { empty = false },
            title = { Text("Empty the bin?") },
            text = { Text("Everything in it is deleted for good, voice memos included. This can't be undone.") },
            confirmButton = { TextButton(onClick = { empty = false; Store.emptyBin() }) { Text("Empty bin", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { empty = false }) { Text("Cancel") } },
        )
    }
}

private fun key(it: Bin.Item): String = when (it) {
    is Bin.Item.WatchItem -> "w:" + it.watch.id
    is Bin.Item.TitleItem -> "t:" + it.title.id
    is Bin.Item.Unlisted -> "u:" + it.title.id
}

@Composable
private fun BinRow(it: Bin.Item, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier, onRestore: () -> Unit, onForever: () -> Unit) {
    val left = Bin.daysLeft(it.at)
    // 0.94.41, the owner: no "Diary entry" / "Off your watchlist" labels; just what helps you remember it. A watch:
    // when you watched it and your score. A title: its year and director (or creator), and how many watches went with it.
    val year = listOfNotNull(it.title.year?.toString(), it.title.credit.ifBlank { null })
    val what = when (it) {
        is Bin.Item.WatchItem -> listOfNotNull(
            heroDate(it.watch)?.let { d -> "Watched $d" },
            Store.settings.headlineOf(it.watch)?.let(Scores::text),
        ).ifEmpty { year }.joinToString(" · ")
        is Bin.Item.TitleItem -> (year + listOfNotNull(if (it.watches > 0) "${it.watches} " + (if (it.watches == 1) "watch" else "watches") else null)).joinToString(" · ")
        is Bin.Item.Unlisted -> year.joinToString(" · ")
    }
    // The days first (1.0.7): last, a long director's name cut off the one thing that runs out.
    val days = if (left <= 0) "Goes today" else if (left == 1) "1 day left" else "$left days left"
    Box(modifier) {
        PosterRow(
            it.title, shape, onClick = {},
            title = it.title.name + (if (it is Bin.Item.WatchItem && it.title.kind == Kind.TV) Shows.part(it.watch, it.title).ifBlank { null }?.let { p -> " · $p" } ?: "" else ""),
            line = { Text(listOf(days, what).filter { s -> s.isNotBlank() }.joinToString(" · "), style = rowSub(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRestore) { Icon(Icons.Rounded.RestoreFromTrash, "Restore") }
                    IconButton(onClick = onForever) { // Muted (1.0.7): a coral bin on every row outshouted Restore; the confirm it opens is coral.
                        Icon(Icons.Rounded.DeleteForever, "Delete for good", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            },
        )
    }
}

private fun restore(nav: Nav, it: Bin.Item) {
    when (it) {
        is Bin.Item.WatchItem -> Store.restoreWatch(it.watch.id)
        is Bin.Item.TitleItem -> Store.restoreTitle(it.title.id)
        is Bin.Item.Unlisted -> Store.restoreUnlisted(it.title.id)
    }
    nav.toast(
        when (it) {
            is Bin.Item.WatchItem -> "Back in your diary"
            is Bin.Item.TitleItem -> "${it.title.name} is back"
            is Bin.Item.Unlisted -> "Back on your watchlist"
        },
    )
}

private fun foreverText(it: Bin.Item): String = when (it) {
    is Bin.Item.WatchItem -> "This entry's score, thoughts" + (if (it.watch.memos.isNotEmpty()) " and voice memos" else "") + " will be gone. This can't be undone."
    is Bin.Item.TitleItem -> it.title.name + (if (it.watches > 0) " and every watch of it, voice memos included," else "") + " will be gone. This can't be undone."
    is Bin.Item.Unlisted -> it.title.name + " leaves the bin. You can still add it to your watchlist again from search."
}

private fun deleteForever(it: Bin.Item) {
    when (it) {
        is Bin.Item.WatchItem -> Store.deleteWatch(it.watch.id)
        is Bin.Item.TitleItem -> Store.deleteTitle(it.title.id)
        is Bin.Item.Unlisted -> Store.forgetUnlisted(it.title.id)
    }
}
