@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.Manifest
import android.content.Context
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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Keeping a line (0.94.47), pure and tested in ModelTest: which film you most likely mean, which watch the line goes
 * with, who might have said it, and how lines kept before you log find their watch.
 */
object KeepLine {
    /** The lines that belong on [w]'s entry: those kept with it, and any kept with no watch when it's [t]'s only one. */
    fun of(w: Watch, t: Title, only: Boolean = Store.watchesOf(t.id).size == 1): List<Line> =
        t.lines.filter { it.watchId == w.id || (only && it.watchId.isBlank()) }.sortedBy { it.createdAt }

    /** How far back a title you opened, moved on or logged still counts as "what you're watching". */
    const val GUESS_WINDOW = 12 * 60 * 60 * 1000L

    /** Lines kept on their own this long before you log the film go with that watch. */
    const val ADOPT_WINDOW = 24 * 60 * 60 * 1000L

    /**
     * The film you're most likely keeping a line from: of the title page you opened last, the shows you moved on and
     * the watches you logged, whichever happened most recently in the last [GUESS_WINDOW]. Null: ask.
     */
    fun guess(now: Long, opened: Pair<String, Long>?, shelf: List<Watch>, logged: List<Watch>, exists: (String) -> Boolean): String? {
        val seen = buildList {
            opened?.let { add(it) }
            shelf.forEach { add(it.titleId to it.updatedAt) }
            logged.filter { !it.watching }.forEach { add(it.titleId to it.createdAt) }
        }
        return seen.filter { (id, at) -> now - at in 0..GUESS_WINDOW && exists(id) }.maxByOrNull { it.second }?.first
    }

    /** The watch a new line from [titleId] goes with: the show you're in the middle of, else a watch of the last two days. */
    fun watchFor(titleId: String, diary: List<Watch>, today: LocalDate): Watch? {
        val mine = diary.filter { it.titleId == titleId }
        mine.filter { Shows.onShelf(it) }.maxByOrNull { it.updatedAt }?.let { return it }
        return mine.filter { !it.watching && it.dated && it.day >= today.minusDays(2).toEpochDay() && it.day <= today.toEpochDay() }
            .maxWithOrNull(compareBy<Watch> { it.day }.thenBy { it.createdAt })
    }

    /** Who might have said it: names used on this title's lines (latest first), then its cast. */
    fun who(t: Title): List<String> {
        val names = t.lines.sortedByDescending { it.createdAt }.map { it.who.trim() } + t.cast.map { it.trim() }
        return names.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(6)
    }

    /** The words as kept: trimmed, without quote marks around them. */
    fun clean(text: String): String {
        var s = text.trim()
        listOf("\"" to "\"", "“" to "”", "‘" to "’", "'" to "'").forEach { (a, b) ->
            if (s.length >= 2 && s.startsWith(a) && s.endsWith(b)) s = s.substring(a.length, s.length - b.length).trim()
        }
        return s
    }

    /** Lines kept on their own since [since] join [watchId]; every other line is left as it is. */
    fun adopt(lines: List<Line>, watchId: String, since: Long): List<Line> =
        lines.map { if (it.watchId.isBlank() && it.createdAt >= since) it.copy(watchId = watchId) else it }

    /** How many of [lines] a new log would take with it. */
    fun adoptable(lines: List<Line>, since: Long): Int = lines.count { it.watchId.isBlank() && it.createdAt >= since }

    /** "Watching now", "Today", "Yesterday", "Sat 12 Dec". */
    fun label(w: Watch, today: LocalDate): String = when {
        w.watching -> "Watching now"
        w.day == today.toEpochDay() -> "Today"
        w.day == today.minusDays(1).toEpochDay() -> "Yesterday"
        else -> DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()).format(w.date)
    }
}

/** The title page you opened last and when (0.94.47), for [KeepLine.guess]. On this phone only, never synced. */
object LinePrefs {
    var opened by mutableStateOf<Pair<String, Long>?>(null)
        private set
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("lines", Context.MODE_PRIVATE)
        val id = p.getString("opened", null)
        opened = id?.let { it to p.getLong("opened_at", 0L) }
    }

    fun opened(ctx: Context, titleId: String) {
        val now = System.currentTimeMillis()
        opened = titleId to now
        ctx.getSharedPreferences("lines", Context.MODE_PRIVATE).edit().putString("opened", titleId).putLong("opened_at", now).apply()
    }
}

/**
 * Keep a line (0.94.47, the owner's design): one page for every way in. The app shortcut ([quick]: Rivedi guesses the
 * film), the ending page after a log, the title page, the Lines pages, and editing a line ([lineId]). The film card at
 * the top (tap to change it), the words big in the serif, who said it, the moment, which watch it goes with, and at
 * the bottom hold the mic to say it, or Keep it. No dialog and no sheet.
 */
@Composable
fun KeepLinePage(titleId: String?, watchId: String?, lineId: String?, quick: Boolean) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    remember { LinePrefs.load(ctx) }
    val today = remember { LocalDate.now() }
    val editing = remember { lineId?.let { id -> titleId?.let { Store.title(it) }?.lines?.firstOrNull { it.id == id } } }
    var filmId by remember {
        mutableStateOf(
            titleId?.takeIf { Store.title(it) != null }
                ?: KeepLine.guess(System.currentTimeMillis(), LinePrefs.opened, Store.shelf(), Store.diary()) { Store.title(it) != null },
        )
    }
    var picking by remember { mutableStateOf(filmId == null) }
    var text by remember { mutableStateOf(editing?.text.orEmpty()) }
    var who by remember { mutableStateOf(editing?.who.orEmpty()) }
    var note by remember { mutableStateOf(editing?.note.orEmpty()) }
    val t = filmId?.let { Store.title(it) }
    // The watch it goes with: the one it was opened for, the one it already has, else a recent one of this film.
    val candidate = remember(filmId) {
        val id = filmId ?: return@remember null
        watchId?.let { Store.watch(it) }?.takeIf { it.titleId == id }
            ?: editing?.watchId?.takeIf { it.isNotBlank() && titleId == id }?.let { Store.watch(it) }
            ?: KeepLine.watchFor(id, Store.diary(), today)
    }
    var attach by remember(filmId) { mutableStateOf(editing == null || editing.watchId.isNotBlank() || titleId != filmId) }
    var discard by remember { mutableStateOf(false) }
    val dirty = text.trim() != editing?.text.orEmpty().trim() || who.trim() != editing?.who.orEmpty().trim() || note.trim() != editing?.note.orEmpty().trim()

    if (t == null && !picking) {
        BackWhenGone()
        return
    }
    // "Which film?" slides over the line like any page; with no film yet there's nothing under it, so Back leaves.
    OverPage(
        open = picking,
        onBack = { picking = false },
        back = t != null,
        over = { FilmPicker(onBack = { if (t == null) nav.back() else picking = false }) { filmId = it.id; picking = false } },
    ) { if (t != null) {

    // ---------- hold to say it ----------
    var listening by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf("") }
    var before by remember { mutableStateOf("") }
    var speechNote by remember { mutableStateOf<String?>(null) }
    val canSpeak = remember { HoldToSay.available(ctx) }
    val speech = remember {
        HoldToSay(
            ctx, Store.settings.speechLang,
            onPartial = { heard = it },
            onFinal = { said ->
                val s = said.trim().replaceFirstChar { it.uppercase() }
                text = if (before.isBlank()) s else before.trimEnd() + " " + s
                heard = ""
            },
            onEnd = { err -> listening = false; heard = ""; speechNote = err },
        )
    }
    DisposableEffect(Unit) { onDispose { speech.destroy() } }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        speechNote = if (ok) "Now hold the mic and say it" else "Rivedi needs the microphone for this"
    }
    fun startListening() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            mic.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        before = text
        heard = ""
        speechNote = null
        listening = speech.start()
        if (!listening) speechNote = "Speech isn't available on this phone"
    }

    fun close() { nav.back() }
    fun save() {
        val clean = KeepLine.clean(text)
        if (clean.isBlank()) return
        val wid = if (attach && candidate != null) candidate.id else ""
        val line = (editing ?: Line(text = clean)).copy(text = clean, who = who.trim(), note = note.trim(), watchId = wid)
        // A line moved to another film leaves the one it was on.
        if (editing != null && titleId != null && titleId != t.id) Store.deleteLine(titleId, editing.id)
        Store.saveLine(t.id, line)
        close()
        // A line's moment is its card: offered once, right after you keep it.
        if (editing == null) nav.offer("Line kept", "Share") { nav.open(Route.LineCard(t.id, line.id)) }
    }

    BackHandler(enabled = dirty) { discard = true }
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text(if (editing == null) "Discard this line?" else "Discard changes?") },
            confirmButton = { TextButton(onClick = { discard = false; close() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } },
        )
    }

    val scheme = MaterialTheme.colorScheme
    Page(
        if (editing == null) "Keep a line" else "Edit line",
        onBack = { if (dirty) discard = true else close() },
        serif = true,
        small = true,
        actions = {
            if (editing != null && titleId != null) {
                // The card shows the line as it was saved, so an unsaved change waits for Save.
                if (!dirty) IconButton(onClick = { nav.open(Route.LineCard(titleId, editing.id)) }) { Icon(Icons.Rounded.Share, "Share this line") }
                IconButton(onClick = {
                    Store.deleteLine(titleId, editing.id)
                    close()
                    nav.undo("Line deleted") { Store.saveLine(titleId, editing) }
                }) { Icon(Icons.Rounded.Delete, "Delete") }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 24.dp),
            ) {
                LineFilmCard(t) { picking = true }

                // The words, big: they're the point of the page.
                val focus = remember { FocusRequester() }
                if (editing == null && !quick && !picking) FocusWhenIn(focus)
                val big = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = QuoteFont, fontStyle = FontStyle.Italic, fontSize = 27.sp, lineHeight = 36.sp, color = scheme.onSurface,
                )
                val shown = if (listening) listOf(before.trimEnd(), heard).filter { it.isNotBlank() }.joinToString(" ") else text
                Box(Modifier.fillMaxWidth().padding(start = CONTENT_INSET, end = CONTENT_INSET, top = 28.dp)) {
                    BasicTextField(
                        shown,
                        { if (!listening) text = it },
                        readOnly = listening,
                        textStyle = big,
                        cursorBrush = SolidColor(scheme.onSurface),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    if (shown.isEmpty()) {
                        Text(if (listening) "Listening…" else "The line, as you heard it", style = big, color = scheme.onSurfaceVariant.copy(alpha = 0.6f))
                    }
                }

                Heading("Who said it", Modifier.padding(top = 34.dp))
                SoftField(
                    who, { who = it.take(60) },
                    placeholder = { Text("A name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                val names = remember(t.id) { KeepLine.who(t) }
                if (names.isNotEmpty()) {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(top = 10.dp, start = CONTENT_INSET),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        names.forEach { n ->
                            val on = who.trim().equals(n, ignoreCase = true)
                            FilterChip(
                                selected = on,
                                onClick = { who = if (on) "" else n },
                                label = { Text(n, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                shape = CircleShape,
                                colors = chipColors(),
                            )
                        }
                    }
                }

                Heading("The moment", Modifier.padding(top = 26.dp), optional = true)
                SoftField(
                    note, { note = it.take(80) },
                    placeholder = { Text(if (t.kind == Kind.TV) "S2 E3, the trial" else "The docking scene") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (candidate != null) {
                    Row(Modifier.padding(top = 22.dp, start = CONTENT_INSET), verticalAlignment = Alignment.CenterVertically) {
                        Text("Goes with", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        FilterChip(
                            selected = attach,
                            onClick = { attach = !attach },
                            label = { Text("Your watch · " + KeepLine.label(candidate, today)) },
                            shape = CircleShape,
                            colors = chipColors(),
                        )
                    }
                }
            }

            // The bottom: hold to say it, or keep it. Rides above the keyboard.
            val hint = speechNote ?: if (listening) "Let go when you're done" else if (canSpeak && text.isBlank()) "Hold the mic to say it instead" else null
            if (hint != null) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canSpeak) {
                    val grow by animateFloatAsState(if (listening) 1.12f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "mic")
                    Box(
                        Modifier.size(58.dp).scale(grow).clip(CircleShape).background(Brand.Coral)
                            .pointerInput(Unit) {
                                detectTapGestures(onPress = {
                                    startListening()
                                    tryAwaitRelease()
                                    if (listening) speech.stop()
                                })
                            },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Mic, "Hold to say it", tint = Brand.Ink) }
                }
                Button(
                    onClick = { save() },
                    enabled = KeepLine.clean(text).isNotBlank() && !listening,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    modifier = Modifier.weight(1f).height(58.dp),
                ) { Text(if (editing == null) "Keep it" else "Save", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
    } }
}

/** The film at the top, styled like the log's film card (the poster blurred under the card at 84 %), with Change. */
@Composable
private fun LineFilmCard(t: Title, onChange: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val container = scheme.surfaceContainer
    Surface(onClick = onChange, color = container, contentColor = scheme.onSurface, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Box {
            if (t.poster.isNotBlank()) {
                PosterBackdrop(t, Modifier.matchParentSize(), blur = 24.dp, placeholder = false)
                Box(Modifier.matchParentSize().background(container.copy(alpha = 0.84f)))
            }
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Poster(t, 48.dp, corner = 10.dp, showName = false)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    // No runtime here: beside "Change" it never fitted ("2h 4…"), and the year and who made it say which film.
                    Text(
                        listOf(Fmt.years(t, true), t.credit).filterNot { it.isNullOrBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text("Change", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/** A section's heading, the log's (1.0.8; it had the title page's spaced capitals): both are pages you fill in. */
@Composable
private fun Heading(text: String, modifier: Modifier = Modifier, optional: Boolean = false) {
    Row(modifier.padding(start = CONTENT_INSET, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        if (optional) Text("  ·  optional", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Which film is the line from? A show you're watching, then everything you've logged (most recent first), then your
 * watchlist, with a search. Picking one goes back to the line.
 */
@Composable
private fun FilmPicker(onBack: () -> Unit, onPick: (Title) -> Unit) {
    var query by remember { mutableStateOf("") }
    val titles = remember(Store.titles) {
        val shelf = Store.shelf().mapNotNull { Store.title(it.titleId) }
        val logged = Store.diary().sortedByDescending { it.createdAt }.mapNotNull { Store.title(it.titleId) }
        (shelf + logged + Store.watchlist()).distinctBy { it.id }
    }
    val shown = remember(titles, query) { Query(query).let { q -> if (q.blank) titles else titles.filter { q.hits(haystack(titleText(it))) } } }
    Page("Which film?", onBack = onBack, serif = true, small = true) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).imePadding(), state = rememberKeptListState("line-film"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item("search") { SearchField(query, { query = it }, "Search your titles", Modifier.padding(top = 4.dp, bottom = 12.dp)) }
            shown.forEachIndexed { i, t ->
                item(key = t.id) {
                    Box(Modifier.padding(bottom = if (i == shown.lastIndex) 0.dp else ListGap)) {
                        Pill(onClick = { onPick(t) }, shape = groupShape(i, shown.size)) {
                            Poster(t, 40.dp, corner = 6.dp, showName = false)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                YearLine(t)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The quiet "Keep a line" link (the ending page, the title page): a muted line, never a button. */
@Composable
internal fun KeepLineLink(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        "$label  ›",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
    )
}
