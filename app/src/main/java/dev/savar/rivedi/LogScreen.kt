@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.border
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.animation.togetherWith
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.UUID

/**
 * Log (or edit) one watch. The heart of it is "Talk about it": one tap records a voice memo and, on Android 13+,
 * writes what you say into Thoughts as you speak. Everything else is optional.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LogScreen(titleId: String, watchId: String?, finish: Boolean = false, previewRecording: Boolean = false) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val t = Store.title(titleId)
    if (t == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val existing = remember { watchId?.let { Store.watch(it) } }
    var draft by remember {
        mutableStateOf(
            // Finishing a show logs the whole show (0.80, "the show, not seasons"); one season stays a tap away below.
            existing?.let { if (finish) it.copy(watching = false, day = LocalDate.now().toEpochDay(), precision = Precision.DAY, whole = t.kind == Kind.TV || it.whole, seasons = if (t.kind == Kind.TV) emptyList() else it.seasons) else it }
                ?: Watch(titleId = titleId, whole = t.kind == Kind.TV),
        )
    }
    // Lines you kept with this watch (0.40: a field of the log, not a tab). Saved onto the title, tied to this watch.
    val linesBefore = remember { t.lines.filter { it.watchId.isNotBlank() && it.watchId == draft.id } }
    // Only lines with text show as fields (0.61); "+ A line" adds an empty one.
    val lines = remember { mutableStateListOf<Line>().apply { addAll(linesBefore) } }
    // Memos recorded on this screen. Deleting one only takes it out of the draft (0.61): its file stays until Save
    // (deleted then) or Discard (all of these deleted), so Undo and "Discard changes" can always bring it back.
    val recordedHere = remember { mutableStateListOf<Memo>() }
    // Advanced sections open as a page inside this screen (0.61), so the draft stays right here.
    var section by remember { mutableStateOf<AdvancedSection?>(null) }
    // Optional fields shown though still empty (tapped open from their chip), and the one to focus next.
    var revealed by remember { mutableStateOf(emptySet<OptField>()) }
    var focusNext by remember { mutableStateOf<String?>(null) }
    var datePicker by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val settings = Store.settings
    var savePreset by remember { mutableStateOf(false) }
    var addOption by remember { mutableStateOf<Dimension?>(null) }
    // "From memory" follows the date (a year, or more than two weeks ago) until you flip it yourself.
    var backfillSet by remember { mutableStateOf(existing != null) }
    val dirty = draft != (existing ?: Watch(id = draft.id, titleId = titleId, day = draft.day, createdAt = draft.createdAt, updatedAt = draft.updatedAt)) ||
        recordedHere.isNotEmpty() ||
        lines.filter { it.text.isNotBlank() } != linesBefore

    // ---------- voice ----------
    val recorder = remember { Recorder() }
    val view = androidx.compose.ui.platform.LocalView.current
    var transcriber by remember { mutableStateOf<Transcriber?>(null) }
    var partial by remember { mutableStateOf(if (previewRecording) "and the organ in the docking scene" else "") }
    var voiceNote by remember { mutableStateOf<String?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var transcribing by remember { mutableStateOf<String?>(null) } // memo file being transcribed
    val recording = recorder.recording || previewRecording

    /** A line said aloud ("quote, …") lands in the first empty line field, or a new one. */
    fun addSpokenLine(text: String) {
        val tx = text.trim().trim('"', '“', '”').trim().replaceFirstChar { it.uppercase() }
        if (tx.isEmpty()) return
        val i = lines.indexOfFirst { it.text.isBlank() }
        if (i >= 0) lines[i] = lines[i].copy(text = tx) else lines += Line(text = tx, watchId = draft.id)
    }

    /** A new, empty line field, focused. */
    fun addLine() {
        val l = Line(text = "", watchId = draft.id)
        lines += l
        focusNext = "line:${l.id}"
    }

    fun appendThought(seg: String) {
        // Saying "quote" first keeps the rest as a line instead of a thought ("quote, do not go gentle…").
        SPOKEN_LINE.find(seg)?.let { m -> addSpokenLine(m.groupValues[1].replace(END_QUOTE, "")); return }
        val s = seg.trim().replaceFirstChar { it.uppercase() }
        if (s.isEmpty()) return
        val cur = draft.thoughts.trimEnd()
        val joined = when {
            cur.isEmpty() -> s
            cur.endsWith('.') || cur.endsWith('!') || cur.endsWith('?') -> "$cur $s"
            else -> "$cur. $s"
        }
        draft = draft.copy(thoughts = joined)
    }

    // What each memo said (0.44): its own transcript, kept on the memo, as well as landing in Thoughts. Segments can
    // arrive after stop, so they're added to the memo in the draft whenever they come.
    val memoText = remember { androidx.compose.runtime.mutableStateMapOf<String, String>().apply { if (previewRecording) put("preview", "The docking scene is still the best thing Nolan has shot. I'd forgotten how much the silence in space does.") } }
    fun noteSegment(target: String?, seg: String) {
        if (target == null) return
        val s = seg.trim().replaceFirstChar { it.uppercase() }
        if (s.isEmpty()) return
        val cur = memoText[target].orEmpty().trimEnd()
        val joined = when {
            cur.isEmpty() -> s
            cur.endsWith('.') || cur.endsWith('!') || cur.endsWith('?') -> "$cur $s"
            else -> "$cur. $s"
        }
        memoText[target] = joined
        if (draft.memos.any { it.file == target }) draft = draft.copy(memos = draft.memos.map { if (it.file == target) it.copy(transcript = joined) else it })
    }

    /** [intoThoughts]: false when re-transcribing a memo that already had a transcript, so Thoughts don't repeat. */
    fun newTranscriber(target: String?, intoThoughts: Boolean = true, onDone: () -> Unit = {}): Transcriber = Transcriber(
        ctx, Store.settings.speechLang,
        onPartial = { partial = it },
        onSegment = { if (intoThoughts) appendThought(it); noteSegment(target, it) },
        onDone = { err ->
            if (err != null) voiceNote = err
            transcriber = null
            onDone()
        },
    )

    fun startRecording() {
        Player.stop()
        voiceNote = null
        val f = File(Store.memoDir(ctx), UUID.randomUUID().toString() + "." + Recorder.extension)
        memoText[f.name] = ""
        partial = ""
        val tr = if (Transcriber.supported(ctx)) newTranscriber(f.name) else null
        val live = tr?.start() == true
        transcriber = if (live) tr else null
        if (!live) voiceNote = "Live transcript isn't available on this phone. Your memo is still saved."
        if (!recorder.start(f) { b, n -> tr?.feed(b, n) }) {
            tr?.destroy()
            transcriber = null
            voiceNote = "Couldn't open the microphone"
            return
        }
        file = f
        buzz(view, start = true)
    }

    fun stopRecording() {
        val f = file ?: return
        file = null
        buzz(view, start = false)
        scope.launch {
            val ms = withContext(Dispatchers.IO) { recorder.stop() }
            transcriber?.finish()
            partial = ""
            if (ms != null && ms >= 700) {
                val m = Memo(f.name, ms, System.currentTimeMillis(), wave = recorder.wave(), transcript = memoText[f.name].orEmpty())
                recordedHere += m
                draft = draft.copy(memos = draft.memos + m)
            } else {
                f.delete()
                if (ms == null) voiceNote = "Recording failed"
            }
        }
    }

    fun transcribe(m: Memo) {
        if (transcribing != null || recording) return
        // A memo that already has a transcript (live, or an earlier run) only gets its own transcript replaced; its
        // words are in Thoughts already (0.61: they used to be added a second time). One without lands in Thoughts.
        val had = (draft.memos.firstOrNull { it.file == m.file } ?: m).transcript.isNotBlank()
        memoText[m.file] = "" // transcribing again replaces the memo's own transcript
        val tr = newTranscriber(m.file, intoThoughts = !had) { transcribing = null }
        if (!tr.start()) { voiceNote = "Transcription isn't available on this phone"; return }
        transcriber = tr
        transcribing = m.file
        scope.launch(Dispatchers.IO) {
            runCatching { Pcm.decode(Store.memoFile(ctx, m)) { b, n -> tr.feedWaiting(b, n) } }
            tr.finish()
        }
    }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRecording() else voiceNote = "Rivedi needs the microphone to record"
    }

    DisposableEffect(Unit) {
        onDispose {
            if (recorder.recording) {
                val f = file
                Thread { recorder.stop(); if (f != null && f.name !in draft.memos.map { it.file }) f.delete() }.start()
            }
            transcriber?.destroy()
            Player.stop()
        }
    }

    fun close(save: Boolean) {
        if (recorder.recording) stopRecording()
        nav.dropUndo()
        if (save) {
            // Files go only now: every memo recorded here or saved before that's no longer in the draft.
            val keep = draft.memos.map { it.file }.toSet()
            val saved = existing?.memos.orEmpty()
            val gone = (recordedHere + saved).filter { it.file !in keep }.distinctBy { it.file }
            gone.forEach { Store.memoFile(ctx, it).delete() }
            Drive.forget(saved.filter { it.file !in keep }.map { it.file })
            Store.saveWatch(draft)
            val kept = lines.filter { it.text.isNotBlank() }.map { it.copy(text = it.text.trim(), who = it.who.trim(), watchId = draft.id) }
            linesBefore.filter { b -> kept.none { it.id == b.id } }.forEach { Store.deleteLine(titleId, it.id) }
            kept.filter { it !in linesBefore }.forEach { Store.saveLine(titleId, it) }
            Drive.syncSoon(ctx)
            // No banner: the entry is right there on the page you land on. A new log (0.62) closes on a quiet ending
            // page over the title page, where sharing the story is a choice; a backfill opens its story card as before.
            val closing = existing == null && !draft.watching && !draft.backfill
            if (existing == null && !draft.watching && !closing) nav.storyFor = draft.id
            nav.afterSave()
            if (closing) nav.open(Route.Closing(draft.id))
        } else {
            recordedHere.forEach { Store.memoFile(ctx, it).delete() }
            nav.back()
        }
    }

    BackHandler { if (dirty) discard = true else close(false) }

    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
    // The log fades out before a subpage or the recording view comes in, and back after (0.81): never both at once.
    Box(Modifier.fillMaxSize().hiddenWhile(section != null || recording || datePicker)) {
    // A task screen (0.64): a small bar, the plain page (no page glow), content right below. The film's colour lives
    // in the film card at the top, as in the Diary's card slot.
    Page(
        if (existing == null) "Log" else "Edit",
        onBack = { if (dirty) discard = true else close(false) },
        serif = true,
        small = true,
        actions = { TextButton(onClick = { close(true) }, enabled = !recording) { Text("Save") } },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(scroll).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Tonight's film, logged tonight (0.62): no date row or From memory, just the film and "Today", so the next
            // thing is your voice. A date that isn't today (or From memory, Still watching, Edit) brings the rows back.
            val quiet = existing == null && draft.dated && draft.day == LocalDate.now().toEpochDay() && !draft.backfill && !draft.watching
            FilmCard(t, onToday = if (quiet) ({ datePicker = true }) else null)
            // When.
            Group {
                if (!quiet) item { NavRow(Icons.Rounded.CalendarMonth, if (draft.watching) "Started" else "Watched", Fmt.watched(draft)) { datePicker = true } }
                if (!draft.watching && !quiet) {
                    item {
                        // Kept apart in analysis: scores given from memory aren't the same as scores given that night.
                        SwitchRow("From memory", draft.backfill, icon = Icons.Rounded.History) { on ->
                            backfillSet = true
                            draft = draft.copy(backfill = on)
                        }
                    }
                }
                if (t.kind == Kind.TV) {
                    item {
                        Pad {
                            Text("Seasons", style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.height(8.dp))
                            // Wikidata's season count when known; otherwise one more than the highest picked, so
                            // there's always a next one to tap.
                            val count = maxOf(t.seasons ?: ((draft.seasons.maxOrNull() ?: 0) + 1), draft.seasons.maxOrNull() ?: 0, 1)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Chip(draft.whole, { draft = draft.copy(whole = !draft.whole, seasons = emptyList()) }) { Text("Whole show") }
                                (1..count).forEach { n ->
                                    Chip(n in draft.seasons, {
                                        val next = if (n in draft.seasons) draft.seasons - n else (draft.seasons + n).sorted()
                                        draft = draft.copy(seasons = next, whole = false)
                                    }) { Text("$n") }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            SoftField(
                                draft.episodes, { draft = draft.copy(episodes = it) },
                                label = { Text("Episodes · optional") },
                                placeholder = { Text("Ep 1–4, the finale…") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    item {
                        SwitchRow(
                            "Still watching",
                            draft.watching,
                            icon = Icons.Rounded.PlayCircle,
                        ) { on ->
                            // Turning it off means you just finished: that's today.
                            draft = if (on) draft.copy(watching = true) else draft.copy(watching = false, day = LocalDate.now().toEpochDay(), precision = Precision.DAY)
                        }
                    }
                }
            }

            // Three layers (0.40). Quick: what, when, the score and your voice, about ten seconds. Optional: thoughts,
            // state of mind, a line. Advanced (Settings, off by default): the other scores and how you watched.

            // Talk about it (0.44): the signature moment, so it looks like one. Above the score since 0.49: talk
            // first, rate after. The mic opens a full-screen
            // recording view; back here, each memo is a waveform chip.
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp).animateContentSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (draft.memos.isEmpty()) "Talk about it" else "Say more",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic),
                    )
                    Spacer(Modifier.height(16.dp))
                    FilledIconButton(
                        onClick = {
                            when {
                                recording -> stopRecording()
                                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> startRecording()
                                else -> mic.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        enabled = transcribing == null,
                        modifier = Modifier.size(80.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Brand.Coral, contentColor = Brand.Ink),
                    ) {
                        Icon(Icons.Rounded.Mic, "Record", Modifier.size(36.dp))
                    }
                    voiceNote?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (draft.memos.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            draft.memos.forEach { m ->
                                key(m.file) {
                                    MemoChip(
                                        m,
                                        onDelete = if (recording) null else ({
                                            Player.stop()
                                            val at = draft.memos.indexOfFirst { it.file == m.file }
                                            draft = draft.copy(memos = draft.memos.filter { it.file != m.file })
                                            nav.undo("Memo deleted") {
                                                if (draft.memos.none { it.file == m.file }) {
                                                    val ms = draft.memos.toMutableList()
                                                    ms.add(at.coerceIn(0, ms.size), m)
                                                    draft = draft.copy(memos = ms)
                                                }
                                            }
                                        }),
                                        onTranscribe = if (Transcriber.supported(ctx) && !recording) ({ transcribe(m) }) else null,
                                        transcribeEnabled = transcribing == null,
                                        busy = transcribing == m.file,
                                    )
                                }
                            }
                        }
                    }
                }
            }


            // The score: the headline alone, unless Advanced is on (then the others, as chips you tap to add).
            // Scores already given stay out whatever the setting, so nothing saved goes missing while editing.
            val axes = (settings.logAxes + settings.axes.filter { it.id in draft.scores }).distinctBy { it.id }
            if (axes.isNotEmpty()) {
                // Listed from the start: whatever you've rated, the headline, and Engagement (asked while it's fresh).
                // Memorable waits for a few days later; coming back then (the card's link), it's listed too.
                val later = existing != null && draft.dated && java.time.temporal.ChronoUnit.DAYS.between(draft.date, LocalDate.now()) >= 2
                var listed by remember {
                    mutableStateOf(
                        draft.scores.keys + axes.first().id + listOfNotNull(
                            axes.firstOrNull { it.id == "engagement" }?.id,
                            axes.firstOrNull { it.id == "memorable" && later }?.id,
                        ),
                    )
                }
                // One row open at a time (0.61): a new log opens on the headline, Edit opens on none.
                var open by remember { mutableStateOf(if (existing == null) axes.first().id else null) }
                Section(if (axes.size == 1) "Score" else "Scores") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Group {
                            axes.filter { it.id in listed }.forEach { a ->
                                item {
                                    // Your other films on this same score, built once per score while the screen is open.
                                    val ladder = remember(a.id) { Ladder.of(a.id, Store.watches, Store.titles, except = draft.id) }
                                    ScoreRow(
                                        a.label,
                                        draft.scores[a.id],
                                        open = open == a.id,
                                        ladder = ladder,
                                        onToggle = { open = if (open == a.id) null else a.id },
                                        onClear = {
                                            val was = draft.scores[a.id] ?: return@ScoreRow
                                            draft = draft.copy(scores = draft.scores - a.id)
                                            nav.undo("${a.label} cleared") {
                                                if (a.id !in draft.scores) draft = draft.copy(scores = draft.scores + (a.id to was))
                                            }
                                        },
                                    ) { v -> draft = draft.copy(scores = draft.scores + (a.id to v)) }
                                }
                            }
                        }
                        val more = axes.filter { it.id !in listed }
                        if (more.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                more.forEach { a ->
                                    AssistChip(onClick = { listed = listed + a.id; open = a.id }, label = { Text(a.label) }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
                                }
                            }
                        }
                    }
                }
            }

            // Optional: all of it can wait, or never come. Thoughts is always a field; the rest are small "+" chips
            // until they hold something (0.61), and an emptied one folds back into its chip when you leave it.
            Section("If you like") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SoftField(
                        draft.thoughts, { draft = draft.copy(thoughts = it) },
                        label = { Text("Thoughts") },
                        placeholder = { Text("Speak above, or type") },
                        minLines = 4,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (draft.mood.isNotBlank() || OptField.MOOD in revealed) {
                        SoftField(
                            draft.mood, { draft = draft.copy(mood = it) },
                            label = { Text("State of mind") },
                            placeholder = { Text("Wiped out after a long week, wanted something huge") },
                            minLines = 2,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            modifier = Modifier.fillMaxWidth().optional(OptField.MOOD.name, focusNext, { focusNext = null }, { draft.mood.isBlank() }) { revealed = revealed - OptField.MOOD },
                        )
                    }
                    // Lines you liked. Saying "quote" while you record fills one in too.
                    lines.forEach { l ->
                        key(l.id) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Emptying a line and leaving it deletes it, with Undo.
                                var kept by remember { mutableStateOf<Line?>(null) }
                                var had by remember { mutableStateOf(false) }
                                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                                LaunchedEffect(focusNext) { if (focusNext == "line:${l.id}") { runCatching { focus.requestFocus() }; focusNext = null } }
                                SoftField(
                                    l.text, { tx -> lines.indexOfFirst { it.id == l.id }.takeIf { it >= 0 }?.let { lines[it] = lines[it].copy(text = tx) } },
                                    label = { Text("A line you liked") },
                                    placeholder = { Text("Type it, or say \"quote\" and the line") },
                                    leadingIcon = { Icon(Icons.Rounded.FormatQuote, null) },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = QuoteFont),
                                    minLines = 1,
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { f ->
                                        val i = lines.indexOfFirst { it.id == l.id }
                                        if (i < 0) return@onFocusChanged
                                        val now = lines[i]
                                        if (f.isFocused) { had = true; kept = now }
                                        else if (had && now.text.isBlank()) {
                                            had = false
                                            lines.removeAt(i)
                                            val before = kept
                                            if (before != null && before.text.isNotBlank()) {
                                                nav.undo("Line deleted") {
                                                    if (lines.none { it.id == before.id }) lines.add(i.coerceIn(0, lines.size), before)
                                                }
                                            }
                                        }
                                    },
                                )
                                if (l.text.isNotBlank() || l.who.isNotBlank()) {
                                    SoftField(
                                        l.who, { w -> lines.indexOfFirst { it.id == l.id }.takeIf { it >= 0 }?.let { lines[it] = lines[it].copy(who = w) } },
                                        label = { Text("Who said it · optional") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                    if (lines.isNotEmpty() && lines.none { it.text.isBlank() }) {
                        AssistChip(
                            onClick = { addLine() },
                            label = { Text("Another line") },
                            leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                        )
                    }
                    // The reasoning behind the number (0.37, the owner's ask): what earned it, what held it back.
                    if (draft.why.isNotBlank() || OptField.WHY in revealed) {
                        SoftField(
                            draft.why, { draft = draft.copy(why = it) },
                            label = { Text("Why this score") },
                            placeholder = { Text("What earned it, what held it back") },
                            minLines = 2,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            modifier = Modifier.fillMaxWidth().optional(OptField.WHY.name, focusNext, { focusNext = null }, { draft.why.isBlank() }) { revealed = revealed - OptField.WHY },
                        )
                    }
                    if (draft.line.isNotBlank() || OptField.STORY in revealed) {
                        SoftField(
                            draft.line, { draft = draft.copy(line = it.take(120)) },
                            label = { Text("A line for your story") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            modifier = Modifier.fillMaxWidth().optional(OptField.STORY.name, focusNext, { focusNext = null }, { draft.line.isBlank() }) { revealed = revealed - OptField.STORY },
                        )
                    }
                    // What isn't there yet, as small chips in one row.
                    val chips = buildList {
                        if (draft.mood.isBlank() && OptField.MOOD !in revealed) add(OptField.MOOD)
                        if (lines.isEmpty()) add(OptField.LINE)
                        if (draft.why.isBlank() && OptField.WHY !in revealed) add(OptField.WHY)
                        if (draft.line.isBlank() && OptField.STORY !in revealed) add(OptField.STORY)
                    }
                    if (chips.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            chips.forEach { o ->
                                AssistChip(
                                    onClick = {
                                        if (o == OptField.LINE) addLine() else { revealed = revealed + o; focusNext = o.name }
                                    },
                                    label = { Text(o.chip) },
                                    leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                                )
                            }
                        }
                    }
                }
            }

            // Advanced (off by default): going in, how you watched, what it asks of you, as three summary rows that
            // open their page (0.61: their ~40 chips used to sit on this screen). A watch that already has any of
            // these shows them anyway, so editing never hides what you saved.
            val hasAdvanced = draft.wanted.isNotBlank() || draft.energy.isNotBlank() || draft.context.isNotEmpty() ||
                draft.effort.isNotBlank() || draft.bestWith.isNotBlank()
            if (settings.advanced || hasAdvanced) {
                Group {
                    AdvancedSection.entries.forEach { sec ->
                        item { SummaryRow(sec.title, sec.summary(draft, settings.dimensions)) { section = sec } }
                    }
                }
            }

            Button(onClick = { close(true) }, enabled = !recording, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(if (existing == null) "Save to diary" else "Save")
            }
        }
    }
    }

    // Going in / How you watched / What it asks of you, each as a page over the log (0.61). Not a route: the draft
    // lives in this screen. Back and Done both keep what you picked. Fades through (0.81) with the log hidden under it.
    androidx.compose.animation.AnimatedContent(
        section,
        transitionSpec = { Through.transform using null },
        label = "advanced",
    ) { sec ->
        if (sec != null) {
            Page(sec.title, onBack = { section = null }, actions = { TextButton(onClick = { section = null }) { Text("Done") } }) { pad ->
                Column(
                    Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (sec) {
                        AdvancedSection.GOING_IN -> {
                            Pick("Wanted", Watching.WANTED, draft.wanted) { draft = draft.copy(wanted = it) }
                            Pick("Energy", Watching.ENERGY, draft.energy) { draft = draft.copy(energy = it) }
                        }
                        // How you watched: a saved setup in one tap, or each part on its own. Your own options via "+".
                        AdvancedSection.HOW -> {
                            if (settings.presets.isNotEmpty() || draft.context.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    settings.presets.forEach { p ->
                                        Chip(draft.context == p.values, { draft = draft.copy(context = p.values) }) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Rounded.Bookmark, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(p.name)
                                            }
                                        }
                                    }
                                    if (draft.context.isNotEmpty() && settings.presets.none { it.values == draft.context }) {
                                        AssistChip(onClick = { savePreset = true }, label = { Text("Save as setup") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
                                    }
                                }
                            }
                            settings.dimensions.forEach { d ->
                                Pick(d.label, d.options, draft.context[d.id].orEmpty(), onAdd = { addOption = d }) { v ->
                                    draft = draft.copy(context = if (v.isBlank()) draft.context - d.id else draft.context + (d.id to v))
                                }
                            }
                        }
                        // What the film asks of you: notes to your future self.
                        AdvancedSection.ASKS -> {
                            Pick("Effort", Watching.EFFORT, draft.effort) { draft = draft.copy(effort = it) }
                            Pick("Best with", Watching.BEST_WITH, draft.bestWith) { draft = draft.copy(bestWith = it) }
                        }
                    }
                }
            }
        }
    }
    BackHandler(enabled = section != null) { section = null }

    // The recording view, over everything while the mic is open (0.44).
    androidx.compose.animation.AnimatedVisibility(
        recording,
        enter = fadeIn(androidx.compose.animation.core.tween(Through.IN + 100, delayMillis = Through.OUT)) + scaleIn(androidx.compose.animation.core.tween(Through.IN + 160, delayMillis = Through.OUT), initialScale = 0.96f),
        exit = fadeOut(androidx.compose.animation.core.tween(Through.OUT + 40)) + scaleOut(androidx.compose.animation.core.tween(Through.OUT + 40), targetScale = 0.97f),
    ) {
        RecordingView(
            t,
            elapsedMs = if (previewRecording) 83_000 else recorder.elapsedMs,
            level = { recorder.level },
            paused = recorder.paused,
            words = memoText[file?.name ?: "preview"].orEmpty(),
            partial = partial,
            preview = previewRecording,
            onPause = { if (recorder.paused) recorder.resume() else recorder.pause() },
            onStop = { stopRecording() },
        )
    }
    }
    // Back while recording stops (and keeps) the memo rather than leaving the log.
    BackHandler(enabled = recorder.recording) { stopRecording() }

    // "When did you watch it?" is a page over the log since 0.81 (it was a bottom sheet), fading through like the others.
    androidx.compose.animation.AnimatedContent(datePicker, transitionSpec = { Through.transform using null }, label = "when") { open ->
        if (open) {
            WhenPage(draft, onDismiss = { datePicker = false }) { day, precision ->
                draft = draft.copy(day = day, precision = precision).let {
                    if (backfillSet) it else it.copy(backfill = Watch.looksBackfilled(day, precision, System.currentTimeMillis()))
                }
                datePicker = false
            }
        }
    }
    if (savePreset) {
        TextDialog("Save this setup", "Name", "My room", onDismiss = { savePreset = false }) { name ->
            Store.updateSettings(ctx) { st -> st.copy(presets = st.presets.filter { it.name != name } + Preset(name, draft.context)) }
            savePreset = false
        }
    }
    addOption?.let { d ->
        TextDialog("Add to ${d.label}", d.label, "", onDismiss = { addOption = null }) { typed ->
            val v = Opts.key(typed.trim())
            Store.updateSettings(ctx) { st ->
                val cur = st.dimensions.first { it.id == d.id }.options
                st.copy(options = st.options + (d.id to (cur.filter { it != v } + v)))
            }
            draft = draft.copy(context = draft.context + (d.id to v))
            addOption = null
        }
    }
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text("Discard this log?") },
            text = { Text(if (recordedHere.isNotEmpty()) "The voice memos you just recorded will be deleted too." else "Your changes won't be saved.") },
            confirmButton = { TextButton(onClick = { discard = false; close(false) }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } },
        )
    }
}

/** The three Advanced parts of a log, each a summary row that opens its own page (0.61). */
internal enum class AdvancedSection(val title: String) {
    GOING_IN("Going in"), HOW("How you watched"), ASKS("What it asks of you");

    /** What's chosen, joined with " · " ("4K OLED TV · Headphones · Dark · Alone"), or "Add". */
    fun summary(w: Watch, dims: List<Dimension>): String = when (this) {
        GOING_IN -> listOf(w.wanted, w.energy)
        HOW -> dims.map { w.context[it.id].orEmpty() }
        ASKS -> listOf(w.effort, w.bestWith)
    }.filter { it.isNotBlank() }.joinToString(" · ") { Opts.label(it) }.ifEmpty { "Add" }
}

/** The log's optional fields that wait as "+" chips until they hold something (0.61). */
internal enum class OptField(val chip: String) { MOOD("State of mind"), LINE("A line"), WHY("Why this score"), STORY("Story line") }

/**
 * An optional field: focused when [focusNext] names it (just tapped open from its chip); left empty, it calls
 * [onLeftEmpty] so it folds back into its chip.
 */
@Composable
private fun Modifier.optional(key: String, focusNext: String?, onFocusDone: () -> Unit, isEmpty: () -> Boolean, onLeftEmpty: () -> Unit): Modifier {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    var had by remember { mutableStateOf(false) }
    LaunchedEffect(focusNext) { if (focusNext == key) { runCatching { focus.requestFocus() }; onFocusDone() } }
    return focusRequester(focus).onFocusChanged { f ->
        if (f.isFocused) had = true
        else if (had && isEmpty()) { had = false; onLeftEmpty() }
    }
}

/** A row with a name, a muted one-line summary, and a chevron. */
@Composable
private fun SummaryRow(title: String, summary: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
        Box(Modifier.padding(horizontal = 4.dp)) { content() }
    }
}

/** Scores start at 1.0 (10 tenths) when you rate; older data may hold lower ones and still reads fine. */
private const val MIN = 10

/**
 * One score as one row (0.61): its name, and the value in coral on the right ("9.4"), or a muted "Tap to rate".
 * Tapping the row opens it, and only one is open at a time: then the rating control shows under it.
 *
 * The control: 1.0 to 10.0, kept in tenths. The slider snaps to halves for the rough place; − and + move a tenth.
 * Haptics: a light tick per tenth, firmer at each half, firmest at each whole number. Unrated, it's a "Tap to rate"
 * bar (tap position → score). Under it, the films you rated nearest on this same score, so a 7.8 means the same thing
 * next month as it does today. Clear is a quiet text button on the left, away from +.
 */
@Composable
private fun ScoreRow(
    label: String,
    value: Int?,
    open: Boolean,
    ladder: Ladder?,
    onToggle: () -> Unit,
    onClear: () -> Unit,
    onChange: (Int) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    fun set(t: Int) {
        val v = t.coerceIn(MIN, 100)
        if (v != value) {
            haptics.performHapticFeedback(
                when {
                    v % 10 == 0 -> HapticFeedbackType.LongPress
                    v % 5 == 0 -> HapticFeedbackType.SegmentTick
                    else -> HapticFeedbackType.SegmentFrequentTick
                },
            )
        }
        onChange(v)
    }
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).heightIn(min = 56.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (value != null) {
                Text(Scores.text(value), style = MaterialTheme.typography.titleMedium, color = Accent.text)
            } else {
                Text("Tap to rate", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
        if (open) Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            if (value == null) {
                // Unrated (0.44): an invitation. Tap anywhere along it to rate there (left is 1, right is 10, snapped
                // to halves); the slider takes over from that point.
                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp).height(44.dp)
                        .pointerInput(Unit) { detectTapGestures { o -> set(MIN + Math.round(o.x / size.width * (100 - MIN) / 5f) * 5) } },
                ) {
                    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("1", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        Text("Tap to rate", style = MaterialTheme.typography.labelLarge, color = Accent.text)
                        Spacer(Modifier.weight(1f))
                        Text("10", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { set(value - 1) }, enabled = value > MIN, modifier = Modifier.size(40.dp)) { Icon(Icons.Rounded.Remove, "Less", Modifier.size(18.dp)) }
                    Slider(
                        // Halves: 1, 1.5 … 10. A value nudged to a tenth sits between two of them until dragged.
                        value = value.toFloat(),
                        onValueChange = { v -> set(Math.round(v / 5f) * 5) },
                        valueRange = MIN.toFloat()..100f,
                        steps = 17, // 1, 1.5 … 10
                        colors = SliderDefaults.colors(thumbColor = Accent.fill, activeTrackColor = Accent.fill, activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    )
                    IconButton(onClick = { set(value + 1) }, enabled = value < 100, modifier = Modifier.size(40.dp)) { Icon(Icons.Rounded.Add, "More", Modifier.size(18.dp)) }
                }
            }
            val near = if (value != null && ladder != null) ladder.near(value) else emptyList()
            if (near.isNotEmpty()) {
                Text(
                    near.joinToString("  ·  ") { "${it.name} ${Scores.text(it.score)}" },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            if (value != null) {
                TextButton(onClick = onClear, modifier = Modifier.padding(top = 2.dp)) {
                    Text("Clear", color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** One choice from a few, as chips; tap the chosen one again to clear. [onAdd] shows a "+" chip for your own. */
@Composable
private fun Pick(label: String, options: List<String>, value: String, onAdd: (() -> Unit)? = null, onPick: (String) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // A value no longer in the list (renamed or removed) still shows, so it can be seen and cleared.
            (options + listOfNotNull(value.takeIf { it.isNotBlank() && it !in options })).forEach { o ->
                Chip(value == o, { onPick(if (value == o) "" else o) }) { Text(Opts.label(o)) }
            }
            if (onAdd != null) {
                AssistChip(onClick = onAdd, label = { Icon(Icons.Rounded.Add, "Add your own", Modifier.size(18.dp)) })
            }
        }
    }
}

/** When it was watched: an exact day, just the year, or not known. */
@Composable
internal fun WhenPage(w: Watch, onDismiss: () -> Unit, onPick: (day: Long, precision: Precision) -> Unit) {
    val today = LocalDate.now()
    var mode by remember { mutableStateOf(w.precision) }
    var year by remember { mutableIntStateOf(w.year ?: today.year) }
    var picked by remember { mutableStateOf(if (w.dated) LocalDate.ofEpochDay(w.day) else today) }
    BackHandler { onDismiss() }
    Page("When did you watch it?", onBack = onDismiss, small = true) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 24.dp)) {
            Segmented(
                Precision.entries, mode,
                {
                    when (it) {
                        Precision.DAY -> "Date"
                        Precision.YEAR -> "Year"
                        Precision.UNKNOWN -> "Don't know"
                    }
                },
            ) { mode = it }
            Spacer(Modifier.height(8.dp))
            when (mode) {
                Precision.DAY -> MonthCalendar(picked, today) { picked = it }
                Precision.YEAR -> {
                    val years = (today.year downTo 1930).toList()
                    val list = rememberLazyListState(initialFirstVisibleItemIndex = (years.indexOf(year) - 2).coerceAtLeast(0))
                    LazyColumn(Modifier.fillMaxWidth().height(320.dp), state = list) {
                        items(years) { y ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).selectable(selected = y == year, role = Role.RadioButton) { year = y }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = y == year, onClick = null)
                                Spacer(Modifier.width(16.dp))
                                Text(y.toString(), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                Precision.UNKNOWN -> Text(
                    "It goes under Earlier in your diary and isn't counted in any year. You can add the date later.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 24.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    when (mode) {
                        Precision.DAY -> onPick(picked.toEpochDay(), Precision.DAY)
                        Precision.YEAR -> onPick(LocalDate.of(year, 1, 1).toEpochDay(), Precision.YEAR)
                        Precision.UNKNOWN -> onPick(0, Precision.UNKNOWN)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("Done") }
        }
    }
}

/**
 * A month calendar that fits any width (0.36: Material's DatePicker has a fixed minimum width, so on the owner's
 * phone its Saturday column was cut off, and it sat in its own grey box). Seven equal columns of round days, the
 * week starting where the phone's locale starts it; the chosen day filled, today ringed, days after today greyed
 * out. ‹ › step months (no further than this month); tap the month's name to jump to another year. Always six
 * rows tall, so the sheet never changes height between months.
 */
@Composable
internal fun MonthCalendar(selected: LocalDate, today: LocalDate, onSelect: (LocalDate) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val locale = java.util.Locale.getDefault()
    val thisMonth = java.time.YearMonth.from(today)
    var shown by remember { mutableStateOf(java.time.YearMonth.from(selected)) }
    var years by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { years = !years }) {
                Text(
                    shown.month.getDisplayName(java.time.format.TextStyle.FULL, locale) + " " + shown.year,
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                )
                Icon(
                    if (years) Icons.Rounded.ArrowDropUp else Icons.Rounded.ArrowDropDown,
                    if (years) "Back to days" else "Pick a year",
                    tint = scheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.weight(1f))
            if (!years) {
                IconButton(onClick = { shown = shown.minusMonths(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month") }
                IconButton(onClick = { shown = shown.plusMonths(1) }, enabled = shown < thisMonth) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month")
                }
            }
        }
        val first = java.time.temporal.WeekFields.of(locale).firstDayOfWeek
        // 6 rows of 7, plus the weekday row: the same height whether the grid or the years show.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cell = maxWidth / 7
            val height = cell * 6 + 32.dp
            if (years) {
                val all = (today.year downTo 1930).toList()
                val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState(initialFirstVisibleItemIndex = (all.indexOf(shown.year) - 4).coerceAtLeast(0))
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(4),
                    state = grid,
                    modifier = Modifier.fillMaxWidth().height(height),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(all.size) { i ->
                        val y = all[i]
                        val on = y == shown.year
                        Surface(
                            onClick = {
                                shown = java.time.YearMonth.of(y, shown.monthValue).let { if (it > thisMonth) thisMonth else it }
                                years = false
                            },
                            shape = CircleShape,
                            color = if (on) scheme.primary else Color.Transparent,
                            contentColor = if (on) scheme.onPrimary else scheme.onSurface,
                            modifier = Modifier.height(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) { Text(y.toString(), style = MaterialTheme.typography.bodyLarge) }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth().height(height)) {
                    Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                        repeat(7) { i ->
                            Text(
                                first.plus(i.toLong()).getDisplayName(java.time.format.TextStyle.NARROW, locale),
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    val lead = (shown.atDay(1).dayOfWeek.value - first.value + 7) % 7
                    val days = shown.lengthOfMonth()
                    repeat(6) { row ->
                        Row(Modifier.fillMaxWidth().height(cell)) {
                            repeat(7) { col ->
                                val n = row * 7 + col - lead + 1
                                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                    if (n in 1..days) {
                                        val d = shown.atDay(n)
                                        val on = d == selected
                                        val future = d > today
                                        Box(
                                            Modifier.size(minOf(cell - 6.dp, 44.dp)).clip(CircleShape)
                                                .background(if (on) scheme.primary else Color.Transparent)
                                                .then(if (d == today && !on) Modifier.border(1.dp, scheme.primary, CircleShape) else Modifier)
                                                .clickable(enabled = !future) { onSelect(d) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                n.toString(),
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = when {
                                                    on -> scheme.onPrimary
                                                    future -> scheme.onSurface.copy(alpha = 0.3f)
                                                    else -> scheme.onSurface
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A one-field dialog: a name for a setup, a new option, a new score. */
/**
 * A journal field, not a form box (0.49): softly filled, no outline and no underline, rounded like the cards. The
 * label sits inside and lifts as you type, as in Material's filled field.
 */
@Composable
private fun SoftField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    textStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge,
    singleLine: Boolean = false,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val scheme = MaterialTheme.colorScheme
    androidx.compose.material3.TextField(
        value, onValueChange,
        modifier = modifier,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        textStyle = textStyle,
        singleLine = singleLine,
        minLines = minLines,
        keyboardOptions = keyboardOptions,
        shape = RoundedCornerShape(20.dp),
        colors = androidx.compose.material3.TextFieldDefaults.colors(
            focusedContainerColor = scheme.surfaceContainer,
            unfocusedContainerColor = scheme.surfaceContainer,
            disabledContainerColor = scheme.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            focusedLabelColor = scheme.onSurfaceVariant,
            cursorColor = scheme.onSurface,
        ),
    )
}

@Composable
fun TextDialog(title: String, label: String, placeholder: String, initial: String = "", onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it.take(40) },
                label = { Text(label) },
                placeholder = { if (placeholder.isNotBlank()) Text(placeholder) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text.trim()) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A transcript segment that starts with "quote" is a line, not a thought ("Quote: I'm the one who knocks"). */
internal val SPOKEN_LINE = Regex("""^\W*quote\b[\s,:.\-]*(.+)$""", RegexOption.IGNORE_CASE)
internal val END_QUOTE = Regex("""[\s,.]*\b(end quote|unquote)\W*$""", RegexOption.IGNORE_CASE)

/** A light tap of the motor as recording starts and stops (0.44). */
private fun buzz(view: android.view.View, start: Boolean) {
    val c = when {
        android.os.Build.VERSION.SDK_INT >= 30 -> if (start) android.view.HapticFeedbackConstants.CONTEXT_CLICK else android.view.HapticFeedbackConstants.CONFIRM
        else -> android.view.HapticFeedbackConstants.KEYBOARD_TAP
    }
    view.performHapticFeedback(c)
}

/** Splits what you've said into sentences, so each can fade in on its own as it arrives. */
internal fun sentences(text: String): List<String> = text.trim().split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }

/**
 * Recording (0.44): the main event, near full screen. The film's poster blurred and dimmed behind; the title in the
 * serif; the time; your words appearing as you say them, each sentence fading in, the half-heard one quieter; a live
 * waveform; big pause/resume and stop. Not a sheet: a layer over the log that settles back into it on stop.
 */
@Composable
private fun RecordingView(
    t: Title,
    elapsedMs: Long,
    level: () -> Float,
    paused: Boolean,
    words: String,
    partial: String,
    preview: Boolean,
    onPause: () -> Unit,
    onStop: () -> Unit,
) {
    val cream = Brand.Cream
    Box(Modifier.fillMaxSize().background(Brand.Ink).pointerInput(Unit) { detectTapGestures { } }) {
        PosterBackdrop(t, Modifier.fillMaxSize(), blur = 28.dp)
        Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Brand.Ink.copy(alpha = 0.70f), 0.45f to Brand.Ink.copy(alpha = 0.82f), 1f to Brand.Ink.copy(alpha = 0.96f),
                ),
            ),
        )
        // The film's glow, as on its page (0.50). Always the dark glow: this view is ink in both themes.
        Box(Modifier.fillMaxSize().filmGlow(rememberGlow(t), reach = 0.6f, floor = 0.25f))
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp).padding(top = 28.dp, bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val dot by animateFloatAsState(if (paused) 0.35f else 1f, label = "dot")
                Box(Modifier.size(8.dp).clip(CircleShape).background(Brand.Coral.copy(alpha = dot)))
                Spacer(Modifier.width(10.dp))
                Text(
                    if (paused) "PAUSED" else "RECORDING",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = androidx.compose.ui.unit.TextUnit(2.4f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    color = Brand.Coral,
                )
                Spacer(Modifier.weight(1f))
                Text(Fmt.duration(elapsedMs), style = MaterialTheme.typography.titleMedium, color = cream.copy(alpha = 0.85f))
            }
            Spacer(Modifier.height(20.dp))
            Text(
                t.name,
                style = MaterialTheme.typography.displaySmall.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic),
                color = cream,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Fmt.years(t)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = cream.copy(alpha = 0.6f), modifier = Modifier.padding(top = 4.dp)) }

            // Your words, newest at the bottom, scrolled along as they come.
            val scroll = rememberScrollState()
            LaunchedEffect(words, partial) { scroll.animateScrollTo(scroll.maxValue) }
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.BottomStart) {
                Column(Modifier.verticalScroll(scroll)) {
                    val said = sentences(words)
                    if (said.isEmpty() && partial.isBlank()) {
                        Text(
                            "Say what you thought. No one else will hear it.",
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic),
                            color = cream.copy(alpha = 0.4f),
                        )
                    }
                    said.forEachIndexed { i, line ->
                        key(i) { FadeInText(line, cream.copy(alpha = 0.92f)) }
                    }
                    if (partial.isNotBlank()) {
                        Text(
                            partial,
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic),
                            color = cream.copy(alpha = 0.5f),
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            LiveWave(level, paused, Modifier.fillMaxWidth().height(72.dp), fake = preview)
            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onPause,
                    shape = CircleShape,
                    color = cream.copy(alpha = 0.12f),
                    contentColor = cream,
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(if (paused) Icons.Rounded.Mic else Icons.Rounded.Pause, if (paused) "Resume" else "Pause", Modifier.size(32.dp))
                    }
                }
                Spacer(Modifier.width(36.dp))
                Surface(
                    onClick = onStop,
                    shape = CircleShape,
                    color = Brand.Coral,
                    contentColor = Brand.Ink,
                    modifier = Modifier.size(92.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(Brand.Ink))
                    }
                }
                Spacer(Modifier.width(36.dp))
                Spacer(Modifier.size(72.dp)) // keeps stop centred
            }
            Text(
                if (paused) "Paused: tap the mic to carry on" else "Stop to keep it",
                style = MaterialTheme.typography.labelMedium,
                color = cream.copy(alpha = 0.5f),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp),
            )
        }
    }
}

/** A sentence that fades and drifts in the first time it appears. */
@Composable
private fun FadeInText(text: String, color: Color) {
    val a = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, androidx.compose.animation.core.tween(420)) }
    Text(
        text,
        style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont),
        color = color,
        modifier = Modifier.padding(top = 6.dp).graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 12f },
    )
}


/**
 * The film at the top of the log (0.64), styled as the Diary's card slot: the poster blurred and mostly veiled inside
 * the card (its colour, nothing more), the poster, title, and year · director · runtime. The only glow on this screen.
 * [onToday]: a fresh log for tonight (0.62) shows "Today" under it, which opens the date page.
 */
@Composable
private fun FilmCard(t: Title, onToday: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    val container = scheme.surfaceContainer
    Surface(color = container, contentColor = scheme.onSurface, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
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
                    Text(Fmt.meta(t, short = true), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (onToday != null) {
                        Text(
                            "Today",
                            style = MaterialTheme.typography.bodyMedium.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
                            color = scheme.onSurface,
                            modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onToday).padding(vertical = 4.dp, horizontal = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 1st, 2nd, 3rd, 4th … 11th, 12th, 13th … 21st. */
internal fun ordinal(n: Int): String = n.toString() + when {
    n % 100 in 11..13 -> "th"
    n % 10 == 1 -> "st"
    n % 10 == 2 -> "nd"
    n % 10 == 3 -> "rd"
    else -> "th"
}

/**
 * Where a score sits among your other films on the same score: "Between Dunkirk 8.5 and Sinners 8.8", "Just above
 * Dunkirk 8.5", "Just below Sinners 8.8", or null with nothing to compare. Below is the nearest lower score, above
 * the nearest at or over it (a tie reads as just under its equal); between equals, the more recent watch.
 */
internal fun placing(ladder: Ladder, score: Int): String? {
    val all = ladder.near(score, ladder.size)
    val below = all.filter { it.score < score }.maxWithOrNull(compareBy<Ladder.Rung> { it.score }.thenBy { it.day })
    val above = all.filter { it.score >= score }.minWithOrNull(compareBy<Ladder.Rung> { it.score }.thenByDescending { it.day })
    fun r(x: Ladder.Rung) = "${x.name} ${Scores.text(x.score)}"
    return when {
        below != null && above != null -> "Between ${r(below)} and ${r(above)}"
        below != null -> "Just above ${r(below)}"
        above != null -> "Just below ${r(above)}"
        else -> null
    }
}

/**
 * The ending (0.62): after logging a new watch (not still watching, not from memory), a quiet page over the title
 * page instead of a form closing or a share prompt. The film's glow at the top, the poster and title, the day and
 * which film of the year this is, your score and where it sits among the films you've rated, one line in your own
 * words (a line you liked, else your story line; never Thoughts), and for a rewatch, what you said last time. Then
 * Done, or Share story, which opens the story card on the title page. Nothing from outside: no IMDb, critics,
 * trailer, streaming or watchlist. Each part fades up in turn; a part with nothing to show is left out.
 */
@Composable
fun ClosingScreen(watchId: String) {
    val nav = LocalNav.current
    val w = Store.watch(watchId)
    val t = w?.let { Store.title(it.titleId) }
    if (w == null || t == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val scheme = MaterialTheme.colorScheme
    val settings = Store.settings
    val headline = settings.headline
    val score = settings.headlineOf(w)
    val placed = remember(watchId) {
        if (headline == null || score == null) null
        else placing(Ladder.of(headline.id, Store.watches, Store.titles, except = w.id), score)
    }
    val kind = if (t.kind == Kind.TV) "show" else "film"
    val dayLine = remember(watchId) {
        val day = if (w.dated) java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", java.util.Locale.getDefault()).format(w.date) else Fmt.watched(w)
        // The same count as the Diary's year line, this watch included.
        val n = w.year?.let { Store.countThisYear(t.kind, it) } ?: 0
        listOfNotNull(day, if (n > 0) "your ${ordinal(n)} $kind of ${w.year}" else null).joinToString("  ·  ")
    }
    val quote = remember(watchId) {
        t.lines.firstOrNull { it.watchId == w.id && it.text.isNotBlank() }?.text?.trim() ?: w.line.trim().takeIf { it.isNotEmpty() }
    }
    // Last time: the latest finished watch of this title before this one.
    val last = remember(watchId) {
        Store.watchesOf(t.id).firstOrNull { it.id != w.id && !it.watching && (it.day < w.day || (it.day == w.day && it.createdAt < w.createdAt)) }
    }
    val glow = rememberGlow(t)
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        Box(Modifier.fillMaxSize().scrollingGlow(glow, scroll))
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 28.dp).padding(top = 48.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                var step = 0
                FadeUp(step++) { Poster(t, 150.dp, corner = 12.dp, showName = false) }
                FadeUp(step++) {
                    Text(
                        t.name,
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = QuoteFont),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
                if (dayLine.isNotBlank()) FadeUp(step++) {
                    Text(
                        dayLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (score != null) FadeUp(step++) {
                    Column(Modifier.padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Scores.text(score), style = MaterialTheme.typography.displayMedium, color = Accent.text)
                        placed?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
                if (quote != null) FadeUp(step++) {
                    Text(
                        "“$quote”",
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 32.dp),
                    )
                }
                if (last != null) FadeUp(step++) {
                    Surface(
                        color = scheme.surfaceContainer,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                    ) {
                        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                            val day = if (last.dated) java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy", java.util.Locale.getDefault()).format(last.date) else Fmt.watched(last)
                            val was = settings.headlineOf(last)?.let(Scores::text)
                            Text(
                                listOfNotNull("Last time", day, was).joinToString("  ·  "),
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.onSurfaceVariant,
                            )
                            if (last.thoughts.isNotBlank()) {
                                Text(
                                    last.thoughts.trim(),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = QuoteFont),
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
            FadeUp(step = 7) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    androidx.compose.material3.FilledTonalButton(
                        onClick = { nav.storyFor = w.id; nav.back() },
                        modifier = Modifier.weight(1f).height(56.dp),
                    ) { Text("Share story") }
                    Button(onClick = { nav.back() }, modifier = Modifier.weight(1f).height(56.dp)) { Text("Done") }
                }
            }
        }
    }
}

/** Fades and drifts up into place, [step] × 60 ms after the page opens: calm, nothing bouncy. */
@Composable
private fun FadeUp(step: Int, content: @Composable () -> Unit) {
    val a = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(120L + step * 60L)
        a.animateTo(1f, androidx.compose.animation.core.tween(480, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    Box(Modifier.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 16.dp.toPx() }) { content() }
}
