package dev.savar.rivedi

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.time.LocalDate

// Chapters v1: see Chapters.kt for how to take it out.

private val INSET = 24.dp

/** Dates and counts, as everywhere. */
@Composable
private fun mono(): TextStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFont, fontSize = 13.5.sp, letterSpacing = (-0.3).sp)

@Composable
private fun words(): TextStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 25.sp, letterSpacing = 0.sp)

private fun films(ws: List<Watch>): String {
    val shows = ws.count { Store.title(it.titleId)?.kind == Kind.TV }
    val films = ws.size - shows
    return listOfNotNull(
        "$films ${if (films == 1) "film" else "films"}".takeIf { films > 0 || shows == 0 },
        "$shows ${if (shows == 1) "show" else "shows"}".takeIf { shows > 0 },
    ).joinToString(" · ")
}

/** Diary → ⋮ → Chapters. */
@Composable
fun ChaptersPage() {
    val nav = LocalNav.current
    val list = Chapters.list()
    val diary = Store.diary()
    Page(
        "Chapters", onBack = { nav.back() }, serif = true,
        actions = { if (list.isNotEmpty()) IconButton(onClick = { nav.open(Route.ChapterEdit()) }) { Icon(Icons.Rounded.Add, "New chapter") } },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp)) {
            if (list.isEmpty()) item {
                Empty(
                    Icons.Rounded.AutoStories, "No chapters yet",
                    "Name a stretch of your life, like “Waiting for the offer”. What you watch in those days belongs to it, so you never have to explain it film by film.",
                    "New chapter", { nav.open(Route.ChapterEdit()) },
                )
            }
            items(list, key = { it.id }) { c ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { nav.open(Route.ChapterPage(c.id)) }.padding(horizontal = 8.dp, vertical = 14.dp),
                ) {
                    Text(c.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface)
                    Text(Chapters.dates(c), style = mono(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
                    val n = remember(diary, c) { Chapters.watches(c, diary) }
                    Text(films(n), style = mono(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** One chapter: when, what was going on, what you watched, and how it ended. */
@Composable
fun ChapterPage(id: String) {
    val nav = LocalNav.current
    val c = Chapters.get(id)
    if (c == null) { BackWhenGone(); return }
    val scheme = MaterialTheme.colorScheme
    val diary = Store.diary()
    val ws = remember(diary, c) { Chapters.watches(c, diary) }
    var delete by remember { mutableStateOf(false) }
    Page(
        c.name, onBack = { nav.back() }, serif = true,
        actions = {
            IconButton(onClick = { nav.open(Route.ChapterEdit(c.id)) }) { Icon(Icons.Rounded.Edit, "Edit") }
            MoreMenu { close ->
                DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { close(); delete = true })
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
            item("when") {
                Column(Modifier.padding(horizontal = 8.dp).padding(top = 4.dp)) {
                    Text(Chapters.dates(c), style = mono().copy(fontSize = 15.sp), color = scheme.onSurface)
                    if (c.about.isNotBlank()) Box(Modifier.padding(top = 18.dp)) { ExpandableText(c.about, lines = 8, style = words().copy(color = scheme.onSurface)) }
                    if (c.ending.isNotBlank()) {
                        Text("How it ended", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, letterSpacing = 0.sp), color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 24.dp, bottom = 6.dp))
                        ExpandableText(c.ending, lines = 8, style = words().copy(color = scheme.onSurface))
                    }
                    if (c.open) FilledTonalButton(onClick = { nav.open(Route.ChapterEdit(c.id, ending = true)) }, modifier = Modifier.padding(top = 20.dp)) { Text("It's over") }
                }
            }
            item("films") {
                Text(
                    if (ws.isEmpty()) "Nothing watched in it yet" else films(ws),
                    style = if (ws.isEmpty()) words() else mono().copy(fontSize = 16.sp),
                    color = if (ws.isEmpty()) scheme.onSurfaceVariant else scheme.onSurface, modifier = Modifier.padding(start = 8.dp, top = 32.dp, bottom = 6.dp),
                )
            }
            items(ws, key = { it.id }) { w ->
                val t = Store.title(w.titleId) ?: return@items
                ListRowContent(t, w, fullRail(w), DIARY_SHAPE, best = false, onClick = { nav.open(Route.Entry(w.id)) }, modifier = Modifier, onLongClick = null)
            }
        }
    }
    if (delete) AlertDialog(
        onDismissRequest = { delete = false },
        title = { Text("Delete this chapter?") },
        text = { Text("Its name and what you wrote about it go. Your entries stay as they are.") },
        confirmButton = {
            TextButton(onClick = {
                delete = false
                Chapters.delete(c.id)
                nav.undo("Chapter deleted") { Chapters.save(c) }
            }) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = { delete = false }) { Text("Cancel") } },
    )
}

/** A new chapter, or [id] to change. [from] and [to]: the stretch picked in the Diary. [ending]: it's over, how did it end? */
@Composable
fun ChapterEditPage(id: String?, from: Long?, to: Long?, ending: Boolean) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val today = remember { LocalDate.now() }
    val before = remember { id?.let { Chapters.get(it) } }
    if (id != null && before == null) { BackWhenGone(); return }
    val start = remember { before ?: Chapter(name = "", from = from ?: today.toEpochDay(), to = to) }
    var c by remember { mutableStateOf(if (ending && start.open) start.copy(to = today.toEpochDay()) else start) }
    var picking by remember { mutableStateOf<Boolean?>(null) } // true: its start, false: its end
    var discard by remember { mutableStateOf(false) }
    val opened = remember { c }
    val dirty = c != opened
    // Which words the mic writes.
    var toEnding by remember { mutableStateOf(ending) }

    var listening by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val canSpeak = remember { HoldToSay.available(ctx) }
    val speech = remember {
        HoldToSay(
            ctx, Store.settings.speechLang,
            onPartial = {},
            onFinal = { said -> c = if (toEnding && !c.open) c.copy(ending = Said.join(c.ending, said)) else c.copy(about = Said.join(c.about, said)) },
            onEnd = { err -> listening = false; note = err },
        )
    }
    DisposableEffect(Unit) { onDispose { speech.destroy() } }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        note = if (ok) "Now hold the mic and say it" else "Rivedi needs the microphone for this"
    }
    fun listen() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { mic.launch(Manifest.permission.RECORD_AUDIO); return }
        note = null
        listening = speech.start()
        if (!listening) note = "Speech isn't available on this phone"
    }
    fun leave() { if (dirty) discard = true else nav.back() }

    BackHandler(enabled = dirty && picking == null) { discard = true }
    OverPage(open = picking != null, onBack = { picking = null }, over = {
        val first = remember { picking != false }
        DayPage(if (first) "When did it start?" else "When did it end?", if (first) c.from else c.to ?: today.toEpochDay(), today, { picking = null }) { d ->
            // An end is never before its start: the other one moves along.
            c = if (first) c.copy(from = d, to = c.to?.let { maxOf(it, d) }) else c.copy(to = d, from = minOf(c.from, d))
            picking = null
        }
    }) {
        Page(if (before == null) "New chapter" else "Edit chapter", onBack = { leave() }, serif = true, small = true) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(26.dp),
                ) {
                    PageField(c.name, { c = c.copy(name = it.take(60)) }, "Name", "Waiting for the offer", singleLine = true)
                    Column {
                        DayRow("Started", Chapters.day(c.from)) { picking = true }
                        DayRow("Ended", c.to?.let(Chapters::day) ?: "Still going") { picking = false }
                        if (!c.open) Text(
                            "It's still going",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { c = c.copy(to = null) }.padding(horizontal = DIARY_INSET, vertical = 10.dp),
                        )
                    }
                    PageField(c.about, { c = c.copy(about = it) }, "What was going on", "How life was, in a line or two", Modifier.onFocusChanged { if (it.isFocused) toEnding = false })
                    if (!c.open) PageField(c.ending, { c = c.copy(ending = it) }, "How did it end?", "How it turned out, and how that felt", Modifier.onFocusChanged { if (it.isFocused) toEnding = true })
                }
                val hint = note ?: if (listening) "Let go when you're done" else if (canSpeak) (if (toEnding && !c.open) "Hold the mic to say how it ended" else "Hold the mic to say what was going on") else null
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (canSpeak) {
                        val grow by animateFloatAsState(if (listening) 1.12f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "mic")
                        Box(
                            Modifier.size(58.dp).scale(grow).clip(CircleShape).background(Brand.Coral)
                                .pointerInput(Unit) { detectTapGestures(onPress = { listen(); tryAwaitRelease(); if (listening) speech.stop() }) },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Mic, "Hold to say it", tint = Brand.Ink) }
                    }
                    Button(
                        onClick = {
                            val saved = c.copy(name = c.name.trim(), about = c.about.trim(), ending = c.ending.trim())
                            Chapters.save(saved)
                            nav.back()
                            if (before == null) nav.offer("Chapter saved", "Open") { nav.open(Route.ChapterPage(saved.id)) }
                        },
                        enabled = c.name.isNotBlank() && !listening, shape = CircleShape, modifier = Modifier.weight(1f).height(58.dp),
                    ) { Text("Save", style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text(if (before == null) "Discard this chapter?" else "Discard changes?") },
        confirmButton = { TextButton(onClick = { discard = false; nav.back() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } },
    )
}

@Composable
private fun DayRow(label: String, value: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = DIARY_INSET, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, letterSpacing = 0.sp), color = scheme.onSurface, modifier = Modifier.width(92.dp))
        val date = value.any { it.isDigit() }
        Text(value, style = if (date) mono().copy(fontSize = 15.sp) else words(), color = if (date) scheme.onSurface else scheme.onSurfaceVariant)
    }
}

/** One day, on the log's calendar. */
@Composable
private fun DayPage(title: String, day: Long, today: LocalDate, onBack: () -> Unit, onPick: (Long) -> Unit) {
    var picked by remember { mutableStateOf(LocalDate.ofEpochDay(day)) }
    Page(title, onBack = onBack, serif = true, small = true) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp)) {
            Box(Modifier.weight(1f).verticalScroll(rememberScrollState())) { MonthCalendar(picked, today) { picked = it } }
            Button(onClick = { onPick(picked.toEpochDay()) }, shape = CircleShape, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(58.dp)) { Text("Done", style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** "During Waiting on TransUnion" on an entry: a tap opens the chapter. Nothing when it falls in none. */
@Composable
fun DuringLines(w: Watch, style: TextStyle) {
    val nav = LocalNav.current
    Chapters.of(w).forEach { c ->
        Text(
            "During ${c.name}  ›", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp).padding(horizontal = INSET - 8.dp).clip(RoundedCornerShape(12.dp)).clickable { nav.open(Route.ChapterPage(c.id)) }.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

/** The same in the log, so you know it doesn't need saying again. */
@Composable
fun DuringNote(w: Watch) {
    val names = Chapters.of(w).map { it.name }
    if (names.isNotEmpty()) Text(
        "During " + names.joinToString(" and ") + ". No need to explain it again.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = DIARY_INSET),
    )
}

/** The Diary's card slot, about once a month: is it still going? */
@Composable
fun ChapterAsk(c: Chapter, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = { nav.open(Route.ChapterPage(c.id)) }, color = scheme.surfaceContainer, contentColor = scheme.onSurface, shape = RoundedCornerShape(24.dp), modifier = modifier.fillMaxWidth().height(HERO_HEIGHT)) {
        Column(Modifier.fillMaxSize().padding(horizontal = CONTENT_INSET, vertical = 16.dp), verticalArrangement = Arrangement.Center) {
            HeroLabel("Is this still going?")
            HeroTitle(c.name)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = { Chapters.stillGoing(c.id) }, contentPadding = PaddingValues(horizontal = 16.dp), modifier = Modifier.height(36.dp)) { Text("Yes") }
                Button(onClick = { nav.open(Route.ChapterEdit(c.id, ending = true)) }, contentPadding = PaddingValues(horizontal = 16.dp), modifier = Modifier.height(36.dp)) { Text("It's over") }
            }
        }
    }
}
