@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** What to talk about, where you talk and where you'd type: a reminder instead of a box for each. */
internal const val TALK_PROMPT = "What stayed with you? Why that score? What was going on in your life?"

/** What the log opens on, from an entry with nothing said yet (1.1.0): recording, or the Thoughts field. */
enum class LogStart { TALK, WRITE }

/**
 * Log (or edit) one watch. The heart of it is "Talk about it": one tap records a voice memo and, on Android 13+,
 * writes down what you said under that memo once you stop, where you can correct it. Everything else is optional.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LogScreen(titleId: String, watchId: String?, finish: Boolean = false, previewRecording: Boolean = false, start: LogStart? = null) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val t = Store.title(titleId)
    if (t == null) {
        BackWhenGone()
        return
    }
    val existing = remember { watchId?.let { Store.watch(it) } }
    // On this screen each memo has its own words and Thoughts is only what you typed (`Said`); Save makes it one text again.
    val parts = remember { existing?.let { Said.split(it.thoughts, it.memos) } }
    val base = remember { existing?.let { e -> e.copy(thoughts = parts!!.typed, memos = e.memos.map { m -> parts.spoken[m.file]?.let { m.copy(transcript = it) } ?: m }) } }
    // An old entry's memos whose words can't be told apart from Thoughts: they stay there.
    val inTyped = remember { mutableStateListOf<String>().apply { base?.memos?.forEach { if (it.transcript.isNotBlank() && it.file !in parts!!.spoken) add(it.file) } } }
    // Memos whose words show under them, also while they're empty.
    val worded = remember { mutableStateListOf<String>().apply { addAll(parts?.spoken?.keys.orEmpty()) } }
    // A new log starts on the setup you chose last (0.93.19): most watches happen on the same screen. One tap changes it.
    val fresh = remember {
        Watch(titleId = titleId, whole = t.kind == Kind.TV).let { w -> HowWatched.lastSetup(Store.diary())?.let { HowWatched.withPlace(w, it) } ?: w }
    }
    var draft by remember {
        mutableStateOf(
            // Finishing a show logs the whole show (0.80, "the show, not seasons"); one season stays a tap away below.
            base?.let { if (finish) it.copy(watching = false, day = LocalDate.now().toEpochDay(), precision = Precision.DAY, whole = t.kind == Kind.TV || it.whole, seasons = if (t.kind == Kind.TV) emptyList() else it.seasons) else it }
                ?: fresh,
        )
    }
    // Lines you kept with this watch (0.40: a field of the log, not a tab). Saved onto the title, tied to this watch.
    val linesBefore = remember { t.lines.filter { it.watchId.isNotBlank() && it.watchId == draft.id } }
    // Only lines with text show as fields (0.61); "+ A line" adds an empty one.
    val lines = remember { mutableStateListOf<Line>().apply { addAll(linesBefore) } }
    // Memos recorded on this screen. Deleting one only takes it out of the draft (0.61): its file stays until Save
    // (deleted then) or Discard (all of these deleted), so Undo and "Discard changes" can always bring it back.
    val recordedHere = remember { mutableStateListOf<Memo>() }
    // Lines kept on their own in the last day (the app shortcut, 0.94.47) go with a new watch, or a show being finished.
    val adopts = existing == null || finish
    val adoptSince = remember { System.currentTimeMillis() - KeepLine.ADOPT_WINDOW }
    val adoptable = if (adopts) KeepLine.adoptable(t.lines, adoptSince) else 0
    var datePicker by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val settings = Store.settings
    // "From memory" follows the date (a year, or more than two weeks ago) until you flip it yourself.
    var backfillSet by remember { mutableStateOf(existing != null) }
    val dirty = draft != (base ?: fresh.copy(id = draft.id, day = draft.day, createdAt = draft.createdAt, updatedAt = draft.updatedAt)) ||
        recordedHere.isNotEmpty() ||
        lines.filter { it.text.isNotBlank() } != linesBefore

    // ---------- voice ----------
    val recorder = remember { Recorder() }
    val view = androidx.compose.ui.platform.LocalView.current
    var transcriber by remember { mutableStateOf<Transcriber?>(null) }
    val writing = remember { mutableStateListOf<String>() } // memo files whose last words are still coming
    var testing by remember { mutableStateOf(false) } // speech test v1: this recording is written down by both
    var byParakeet by remember { mutableStateOf(false) } // this recording is written down by Parakeet, once it's done
    var saving by remember { mutableStateOf(false) } // Save was pressed while they were
    var voiceNote by remember { mutableStateOf<String?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var transcribing by remember { mutableStateOf<String?>(null) } // memo file being transcribed
    val recording = recorder.recording || previewRecording
    val closed = remember { booleanArrayOf(false) } // saved or discarded: this draft is done, even while the page slides off

    /** A line said aloud ("quote, …") lands in the first empty line field, or a new one. */
    fun addSpokenLine(text: String) {
        val tx = text.trim().trim('"', '“', '”').trim().replaceFirstChar { it.uppercase() }
        if (tx.isEmpty()) return
        val i = lines.indexOfFirst { it.text.isBlank() }
        if (i >= 0) lines[i] = lines[i].copy(text = tx) else lines += Line(text = tx, watchId = draft.id)
    }

    // Which languages the phone has offline, so the first memo goes to the right recognizer (0.94.36).
    LaunchedEffect(Unit) { if (!SpeechSupport.checked) SpeechSupport.refresh(ctx) }

    // What each memo said, as it comes. Pieces can arrive after stop, and by then you may be correcting the first ones,
    // so they go on the end of whatever the memo says in the draft.
    val memoText = remember { HashMap<String, String>() }
    fun noteSegment(target: String, seg: String) {
        // Saying "quote" first keeps the rest as a line instead ("quote, do not go gentle…").
        SPOKEN_LINE.find(seg)?.let { m -> addSpokenLine(m.groupValues[1].replace(END_QUOTE, "")); return }
        val now = Said.join(draft.memos.firstOrNull { it.file == target }?.transcript ?: memoText[target].orEmpty(), seg)
        memoText[target] = now
        if (draft.memos.any { it.file == target }) draft = draft.copy(memos = draft.memos.map { if (it.file == target) it.copy(transcript = now) else it })
    }

    fun newTranscriber(onSegment: (String) -> Unit, onDone: (error: String?) -> Unit): Transcriber {
        var self: Transcriber? = null
        return Transcriber(
            ctx, Store.settings.speechLang,
            onPartial = {},
            onSegment = onSegment,
            onDone = { err ->
                if (err != null) voiceNote = err
                if (transcriber === self) transcriber = null // a second memo may have started by now
                onDone(err)
            },
            names = (listOf(t.name) + t.credit.split(",") + t.cast).map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        ).also { self = it }
    }

    fun startRecording() {
        Player.stop()
        voiceNote = null
        val f = File(Store.memoDir(ctx), UUID.randomUUID().toString() + "." + Recorder.extension)
        memoText[f.name] = ""
        testing = SpeechTest.on // speech test v1
        if (testing) SpeechTest.start(f.name) // speech test v1
        byParakeet = Parakeet.on && !testing
        val tr = if (!byParakeet && Transcriber.supported(ctx)) newTranscriber({ noteSegment(f.name, it) }) { writing -= f.name; SpeechTest.google(f.name, memoText[f.name].orEmpty()) /* speech test v1 */ } else null
        val live = tr?.start() == true
        if (testing && !live) SpeechTest.google(f.name, "") // speech test v1
        transcriber = if (live) tr else null
        if (live) writing += f.name else if (!byParakeet) voiceNote = "Speech to text isn't available on this phone. Your memo is still saved."
        if (!recorder.start(f) { b, n -> tr?.feed(b, n) }) {
            tr?.destroy()
            transcriber = null
            writing -= f.name
            SpeechTest.drop(f.name) // speech test v1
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
            if (ms != null && ms >= 700) {
                val m = Memo(f.name, ms, System.currentTimeMillis(), wave = recorder.wave(), transcript = memoText[f.name].orEmpty())
                worded += f.name
                recordedHere += m
                draft = draft.copy(memos = draft.memos + m)
                if ((byParakeet || testing /* speech test v1 */) && !closed[0]) Parakeet.write(ctx, f.name)
            } else {
                SpeechTest.drop(f.name) // speech test v1
                f.delete()
                if (ms == null) voiceNote = "Recording failed"
            }
        }
    }

    /** Its new words take the old ones' place only once they're all there, with Undo: you may have corrected the old. */
    fun writtenAgain(file: String, fresh: String, err: String?) {
        transcribing = null
        val was = draft.memos.firstOrNull { it.file == file } ?: return
        if (fresh.isBlank() || (err != null && was.transcript.isNotBlank())) return
        val hidden = file in inTyped
        fun put(words: String) { draft = draft.copy(memos = draft.memos.map { if (it.file == file) it.copy(transcript = words) else it }) }
        inTyped -= file
        if (file !in worded) worded += file
        put(fresh)
        if (was.transcript.isNotBlank()) nav.undo("Written down again") {
            put(was.transcript)
            if (hidden) { inTyped += file; worded -= file }
        }
    }

    // Parakeet writes a memo down after it's recorded. While the log is open its words come here; once it's saved, they go
    // to the entry by themselves.
    DisposableEffect(Unit) {
        val mine = fun(file: String, words: String, err: String?): Boolean {
            if (closed[0]) return false
            if (file == transcribing) { if (err != null) voiceNote = err; writtenAgain(file, words, err); return true }
            if (draft.memos.none { it.file == file }) return false
            if (err != null) voiceNote = err
            // Not over words you typed in there meanwhile.
            if (words.isNotBlank()) {
                if (file !in worded) worded += file
                draft = draft.copy(memos = draft.memos.map { if (it.file == file && it.transcript.isBlank()) it.copy(transcript = words) else it })
            }
            return recordedHere.any { it.file == file }
        }
        Parakeet.listener = mine
        onDispose { if (Parakeet.listener === mine) Parakeet.listener = null }
    }

    fun transcribe(m: Memo) {
        if (transcribing != null || recording) return
        val both = SpeechTest.on // speech test v1: this, and where it's used below
        if (both) {
            SpeechTest.start(m.file, again = m.transcript.isNotBlank())
            Parakeet.write(ctx, m.file)
        } else if (Parakeet.on) {
            transcribing = m.file
            Parakeet.write(ctx, m.file, again = true)
            return
        }
        var fresh = ""
        val tr = newTranscriber({ fresh = Said.join(fresh, it) }) { err -> if (both) { SpeechTest.google(m.file, fresh); transcribing = null } else writtenAgain(m.file, fresh, err) }
        if (!tr.start()) {
            if (both) SpeechTest.google(m.file, "")
            voiceNote = "Transcription isn't available on this phone"
            return
        }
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
    fun talk() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
        else mic.launch(Manifest.permission.RECORD_AUDIO)
    }

    // Once, and only when the page is in.
    val thoughtsFocus = remember { FocusRequester() }
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (start == null || started) return@LaunchedEffect
        started = true
        kotlinx.coroutines.delay(Motion.OPEN.toLong())
        if (start == LogStart.TALK) talk() else runCatching { thoughtsFocus.requestFocus() }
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
        closed[0] = true
        if (save) {
            // Files go only now: every memo recorded here or saved before that's no longer in the draft.
            val keep = draft.memos.map { it.file }.toSet()
            val saved = existing?.memos.orEmpty()
            val gone = (recordedHere + saved).filter { it.file !in keep }.distinctBy { it.file }
            gone.forEach { SpeechTest.drop(it.file) /* speech test v1 */; Parakeet.cancel(ctx, it.file); Store.memoFile(ctx, it).delete() }
            Drive.forget(saved.filter { it.file !in keep }.map { it.file })
            // Nothing said or typed has changed: the text stays exactly as it was.
            val same = base != null && draft.thoughts == base.thoughts && draft.memos == base.memos
            Store.saveWatch(if (same) draft.copy(thoughts = existing!!.thoughts, memos = existing.memos) else draft.copy(thoughts = Said.whole(draft.thoughts, draft.memos, inTyped.toSet())))
            // speech test v1: this block. What Google wrote so far is its version; an old note half done keeps its words.
            draft.memos.filter { SpeechTest.needsGoogle(it.file) }.forEach {
                if (SpeechTest.isAgain(it.file)) { SpeechTest.drop(it.file); Parakeet.cancel(ctx, it.file) } else SpeechTest.google(it.file, it.transcript)
            }
            val kept = lines.filter { it.text.isNotBlank() }.map { it.copy(text = it.text.trim(), who = it.who.trim(), watchId = draft.id) }
            linesBefore.filter { b -> kept.none { it.id == b.id } }.forEach { Store.deleteLine(titleId, it.id) }
            kept.filter { it !in linesBefore }.forEach { Store.saveLine(titleId, it) }
            if (adopts && !draft.watching && !draft.backfill) Store.adoptLines(titleId, draft.id, adoptSince)
            Drive.syncSoon(ctx)
            // No banner: the entry is right there on the page you land on. A new log (0.62) closes on a quiet ending
            // page over the title page, where sharing the story is a choice; a backfill opens its story card as before.
            val closing = existing == null && !draft.watching && !draft.backfill
            nav.afterSave(
                when {
                    closing -> Route.Closing(draft.id)
                    existing == null && !draft.watching -> Route.Story(draft.id)
                    else -> null
                },
            )
        } else {
            (recordedHere + draft.memos.filter { SpeechTest.needsGoogle(it.file) }).forEach { SpeechTest.drop(it.file); Parakeet.cancel(ctx, it.file) } // speech test v1
            recordedHere.forEach { Parakeet.cancel(ctx, it.file); Store.memoFile(ctx, it).delete() }
            nav.back()
        }
    }

    // Save pressed right after Stop: the last words are a second or two behind your voice, so it waits for them.
    LaunchedEffect(saving) {
        if (!saving) return@LaunchedEffect
        kotlinx.coroutines.withTimeoutOrNull(8_000) { androidx.compose.runtime.snapshotFlow { writing.isEmpty() }.first { it } }
        close(true)
    }

    // Only when leaving would lose something (1.0.8); otherwise Back is the page's own, and follows the finger.
    BackHandler(enabled = dirty || recordedHere.isNotEmpty()) { if (dirty) discard = true else close(false) }

    val scroll = rememberScrollState()
    val haptics = LocalHapticFeedback.current
    // The recording view and the date page slide over the log like any page; the log keeps its place under them.
    // Back while recording stops (and keeps) the memo rather than leaving the log.
    OverPage(open = recording, onBack = { stopRecording() }, over = {
        RecordingView(
            t,
            elapsedMs = if (previewRecording) 83_000 else recorder.elapsedMs,
            level = { recorder.level },
            paused = recorder.paused,
            preview = previewRecording,
            onPause = { if (recorder.paused) recorder.resume() else recorder.pause() },
            onStop = { stopRecording() },
        )
    }) {
    OverPage(open = datePicker, onBack = { datePicker = false }, over = {
        WhenPage(draft, onDismiss = { datePicker = false }) { day, precision ->
            draft = draft.copy(day = day, precision = precision).let {
                if (backfillSet) it else it.copy(backfill = Watch.looksBackfilled(day, precision, System.currentTimeMillis()))
            }
            datePicker = false
        }
    }) {
    // A task screen (0.64): a small bar, the plain page (no page glow), content right below. The film's colour lives
    // in the film card at the top, as in the Diary's card slot.
    Page(
        if (existing == null) "Log" else "Edit",
        onBack = { if (dirty) discard = true else close(false) },
        serif = true,
        small = true,
    ) { pad ->
        // Save stays at the bottom, under your thumb and above the keyboard (1.0.7, as on Keep a line): one Save, always
        // in reach, instead of a small word in the top corner and a button after the last chip.
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Tonight's film, logged tonight (0.62): no date row or From memory, just the film and "Today", so the next
            // thing is your voice. A date that isn't today (or From memory, Still watching, Edit) brings the rows back.
            val quiet = existing == null && draft.dated && draft.day == LocalDate.now().toEpochDay() && !draft.backfill && !draft.watching
            FilmHead(t, draft)
            // When: its day is beside the film; these are the words that change it, in line with the name.
            FlowRow(Modifier.offset(y = (-14).dp).padding(start = DIARY_INSET + RAIL + RAIL_SPACE - 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WordButton(
                    when { quiet -> "Today  ›"; draft.dated -> "Change the date"; else -> Fmt.watched(draft) },
                    on = true, tick = false, label = "Change the date",
                ) { datePicker = true }
                // Kept apart in analysis: scores given from memory aren't the same as scores given that night.
                if (!draft.watching && !quiet) WordButton("From memory", on = draft.backfill, toggle = true) {
                    backfillSet = true
                    draft = draft.copy(backfill = !draft.backfill)
                }
                // Turning it off means you just finished: that's today.
                if (t.kind == Kind.TV) WordButton("Still watching", on = draft.watching, toggle = true) {
                    draft = if (!draft.watching) draft.copy(watching = true) else draft.copy(watching = false, day = LocalDate.now().toEpochDay(), precision = Precision.DAY)
                }
            }
            if (t.kind == Kind.TV) Section("Seasons") {
                Column(Modifier.padding(horizontal = DIARY_INSET)) {
                    // Wikidata's season count when known; otherwise one more than the highest picked, so there's always
                    // a next one to tap.
                    val count = maxOf(t.seasons ?: ((draft.seasons.maxOrNull() ?: 0) + 1), draft.seasons.maxOrNull() ?: 0, 1)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Chip(draft.whole, { draft = draft.copy(whole = !draft.whole, seasons = emptyList()) }) { Text("Whole show") }
                        (1..count).forEach { n ->
                            Chip(n in draft.seasons, {
                                val next = if (n in draft.seasons) draft.seasons - n else (draft.seasons + n).sorted()
                                draft = draft.copy(seasons = next, whole = false)
                            }) { Text("$n", fontFamily = MonoFont) }
                        }
                    }
                }
                PageField(draft.episodes, { draft = draft.copy(episodes = it) }, "Episodes", "Ep 1–4, the finale…", Modifier.padding(top = 18.dp), singleLine = true)
            }

            // Three layers (0.40). Quick: what, when, the score and your voice, about ten seconds. Optional: thoughts,
            // state of mind, a line. Advanced (Settings, off by default): the other scores and how you watched.

            // Talk about it (0.44): the signature moment, so it looks like one. Above the score since 0.49: talk
            // first, rate after. The mic opens a full-screen
            // recording view; back here, each memo is a waveform chip.
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().animateContentSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (draft.memos.isEmpty()) "Talk about it" else "Say more",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic),
                    )
                    Spacer(Modifier.height(16.dp))
                    FilledIconButton(
                        onClick = {
                            if (recording) stopRecording() else talk()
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
                                        onTranscribe = if ((Transcriber.supported(ctx) || Parakeet.on) && !recording) ({ transcribe(m) }) else null,
                                        transcribeEnabled = transcribing == null,
                                        busy = transcribing == m.file || m.file in writing || m.file in Parakeet.pending,
                                    )
                                    // Its words, right under it: tap one to correct it, with play beside you to check.
                                    // speech test v1: from here to the "else" before the note's own words
                                    val two = SpeechTest.ready(m.file)
                                    if (two != null) SpeechPick(m.file, two, Modifier.padding(horizontal = DIARY_INSET).padding(top = 4.dp, bottom = 18.dp)) { words ->
                                        if (words != null) {
                                            inTyped -= m.file
                                            if (m.file !in worded) worded += m.file
                                            draft = draft.copy(memos = draft.memos.map { if (it.file == m.file) it.copy(transcript = words) else it })
                                        }
                                    } else if (SpeechTest.waiting(m.file)) Text(
                                        "Writing it down…", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(horizontal = DIARY_INSET).padding(top = 2.dp, bottom = 18.dp),
                                    ) else
                                    if (m.file in worded) NoteWords(
                                        m.transcript,
                                        { tx -> draft = draft.copy(memos = draft.memos.map { if (it.file == m.file) it.copy(transcript = tx) else it }) },
                                        hint = if (transcribing == m.file || m.file in writing || m.file in Parakeet.pending) "Writing it down…" else "No words heard. Tap to write them.",
                                    )
                                }
                            }
                        }
                    }
                }
            }


            // The score: the headline (Overall) alone (0.93.16, lighter logging: the other scores and the Advanced
            // switch are gone). Memorable is asked only later: coming back a few days on ("How memorable was it?"), or
            // once it's been given, it's listed under the headline. Old extra scores stay in the file, unshown.
            val later = existing != null && draft.dated && java.time.temporal.ChronoUnit.DAYS.between(draft.date, LocalDate.now()) >= 2
            val axes = listOfNotNull(
                settings.headline,
                settings.axes.firstOrNull { it.id == "memorable" }?.takeIf { (later || it.id in draft.scores) && it.id != settings.headline?.id },
            )
            if (axes.isNotEmpty()) {
                val listed = axes.map { it.id }.toSet()
                // One row open at a time (0.61): a new log opens on the headline, Edit opens on none.
                var open by remember { mutableStateOf(if (existing == null) axes.first().id else null) }
                Section(if (axes.size == 1) "Score" else "Scores") {
                    Column {
                        axes.filter { it.id in listed }.forEachIndexed { k, a ->
                            if (k > 0) Box(Modifier.fillMaxWidth().padding(horizontal = DIARY_INSET).height(1.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)))
                            run {
                                run {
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
                    }
                }
            }

            // Optional: it can wait, or never come.
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    PageField(
                        draft.thoughts, { draft = draft.copy(thoughts = it) }, "Thoughts", TALK_PROMPT,
                        Modifier.focusRequester(thoughtsFocus),
                    )
                    if (!draft.watching) DuringNote(draft) // chapters v1
                    // One place for words (1.1.7, the owner's call): he says why the score and how he was as he talks. An entry
                    // that has these from before keeps them, still yours to change.
                    if (!base?.why.isNullOrBlank()) PageField(draft.why, { draft = draft.copy(why = it) }, "Why this score", "What earned it, what held it back")
                    if (!base?.mood.isNullOrBlank()) PageField(draft.mood, { draft = draft.copy(mood = it) }, "State of mind", "How you were, going in")
                    // No line fields here (0.93.18, the owner's call): lines are kept on their own page, from the
                    // ending page, the title page or the app shortcut (0.94.47). Lines kept today before logging go
                    // with this watch; saying "quote" while you record still keeps one.
                    if (adoptable > 0) {
                        Text(
                            if (adoptable == 1) "The line you kept goes with this watch." else "The $adoptable lines you kept go with this watch.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = DIARY_INSET),
                        )
                    }
            }

            // How you watched (0.93.16): two optional one-tap choices, nothing to set up. An older watch shows what its
            // detailed setup reads as; tapping the chosen one again clears it.
            Section("How you watched") {
                Column(Modifier.padding(start = DIARY_INSET), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Going in: your energy (back in 0.93.17). One tap, optional.
                    OneTap("Energy", Watching.ENERGY_ASKED, draft.energy.ifBlank { null }, { Opts.label(it) }) {
                        // An old "distracted" is a mood now: kept as one when the energy changes.
                        draft = HowWatched.mood(draft).let { m -> if (m != null) HowWatched.withMood(draft, m) else draft }.copy(energy = it.orEmpty())
                    }
                    // How you felt is its own answer (1.1.7): fresh and worried, tired and good.
                    OneTap("Mood", Watching.MOOD, HowWatched.mood(draft), { Opts.label(it) }) { draft = HowWatched.withMood(draft, it) }
                    // Setup (0.93.19): what you watched it on, each implying how immersive it was; then how much of you it got.
                    OneTap("Setup", WatchPlace.entries, HowWatched.place(draft), { it.label }) { draft = HowWatched.withPlace(draft, it) }
                    OneTap("Attention", WatchAttention.entries, HowWatched.attention(draft), { it.label }) { draft = HowWatched.withAttention(draft, it) }
                    OneTap("With", WatchCompany.entries, HowWatched.company(draft), { it.label }) { draft = HowWatched.withCompany(draft, it) }
                }
            }
        }
        SaveBar(if (saving) "Writing it down…" else if (existing == null) "Save to diary" else "Save", enabled = !recording && !saving, more = scroll.canScrollForward) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            if (writing.isEmpty()) close(true) else saving = true
        }
        }
    }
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

/**
 * The log's Save, fixed at the bottom (1.0.7). A hairline above it while there's more to scroll to; a message (Undo)
 * pushes it up like the floating button, never covers it.
 */
@Composable
private fun SaveBar(label: String, enabled: Boolean, more: Boolean, onSave: () -> Unit) {
    val lift by androidx.compose.animation.core.animateDpAsState(LocalNav.current.lift, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "saveLift")
    val line by animateFloatAsState(if (more) 1f else 0f, label = "saveLine")
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = line)))
    Button(
        onClick = onSave,
        enabled = enabled,
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 16.dp + lift).height(58.dp),
    ) { Text(label, style = MaterialTheme.typography.titleMedium) }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, letterSpacing = 0.sp), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = DIARY_INSET, bottom = 8.dp))
        content()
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
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onToggle).heightIn(min = 54.dp).padding(horizontal = DIARY_INSET),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (value != null) {
                Text(Scores.text(value), style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFont, fontSize = 18.sp, letterSpacing = (-0.3).sp), color = Accent.text)
            } else if (!open) {
                // Open, the bar under it says so itself (1.0.7: it was there twice).
                Text("Tap to rate", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
        if (open) Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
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
                        // Material 3 Expressive's look (0.94): a thick rounded track, a thin bar for a thumb with a gap
                        // either side, a stop dot at the end. The number above stays the value display.
                        thumb = { ExpressiveThumb() },
                        track = { st -> ExpressiveTrack(st) },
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

/** The expressive slider's thumb: a 4 × 44 dp coral bar. */
@Composable
private fun ExpressiveThumb() {
    Box(Modifier.size(4.dp, 44.dp).background(Accent.fill, RoundedCornerShape(2.dp)))
}

/**
 * The expressive slider's track: 16 dp tall, fully rounded at its ends, coral up to the thumb and coral at 16 % after
 * it, a 6 dp gap either side of the thumb (inner corners small), and a stop dot near the end.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpressiveTrack(state: androidx.compose.material3.SliderState) {
    val active = Accent.fill
    val inactive = Accent.fill.copy(alpha = 0.16f)
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        val r = state.valueRange
        val f = ((state.value - r.start) / (r.endInclusive - r.start)).coerceIn(0f, 1f)
        val gap = 6.dp.toPx()
        val x = f * size.width
        val h = size.height
        val outer = androidx.compose.ui.geometry.CornerRadius(h / 2, h / 2)
        val inner = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx(), 2.dp.toPx())
        fun bar(left: Float, right: Float, lr: androidx.compose.ui.geometry.CornerRadius, rr: androidx.compose.ui.geometry.CornerRadius, c: Color) {
            if (right - left <= 0f) return
            val p = androidx.compose.ui.graphics.Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(left, 0f, right, h, topLeftCornerRadius = lr, bottomLeftCornerRadius = lr, topRightCornerRadius = rr, bottomRightCornerRadius = rr))
            }
            drawPath(p, c)
        }
        bar(0f, x - gap, outer, inner, active)
        bar(x + gap, size.width, inner, outer, inactive)
        // The stop dot at the end, hidden once the thumb reaches it.
        if (x + gap < size.width - h) drawCircle(active, radius = 2.dp.toPx(), center = androidx.compose.ui.geometry.Offset(size.width - h / 2, h / 2))
    }
}

/** One optional choice from a few (0.93.16, Where / With), as chips; tap the chosen one again to clear it. */
@Composable
private fun <T> OneTap(label: String, options: List<T>, value: T?, name: (T) -> String, onPick: (T?) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { o -> Chip(value == o, { onPick(if (value == o) null else o) }) { Text(name(o)) } }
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
    // 1.0.7: the serif bar, the quiet words Rewind uses for its period, and Done fixed at the bottom, so it doesn't move
    // between the three.
    Page("When did you watch it?", onBack = onDismiss, serif = true, small = true) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp)) {
            SwitchBar(
                Precision.entries.map {
                    SwitchOption(
                        when (it) {
                            Precision.DAY -> "Date"
                            Precision.YEAR -> "Year"
                            Precision.UNKNOWN -> "Don't know"
                        },
                    )
                },
                mode.ordinal,
                Modifier.padding(bottom = 16.dp),
            ) { mode = Precision.entries[it] }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (mode) {
                    Precision.DAY -> Column(Modifier.verticalScroll(rememberScrollState())) { MonthCalendar(picked, today) { picked = it } }
                    Precision.YEAR -> YearGrid(year, today, Modifier.fillMaxSize()) { year = it }
                    Precision.UNKNOWN -> Text(
                        "It goes under Date unknown in your diary and isn't counted in any year. You can add the date later.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = CONTENT_INSET, vertical = 8.dp),
                    )
                }
            }
            Button(
                onClick = {
                    when (mode) {
                        Precision.DAY -> onPick(picked.toEpochDay(), Precision.DAY)
                        Precision.YEAR -> onPick(LocalDate.of(year, 1, 1).toEpochDay(), Precision.YEAR)
                        Precision.UNKNOWN -> onPick(0, Precision.UNKNOWN)
                    }
                },
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(58.dp),
            ) { Text("Done", style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** Years, four across, newest first, the chosen one filled: the calendar's jump to a year and the page's Year (1.0.7). */
@Composable
private fun YearGrid(selected: Int, today: LocalDate, modifier: Modifier, onPick: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val all = remember(today) { (today.year downTo 1930).toList() }
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState(initialFirstVisibleItemIndex = (all.indexOf(selected) - 4).coerceAtLeast(0))
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(4),
        state = grid,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(all.size) { i ->
            val y = all[i]
            val on = y == selected
            Surface(
                onClick = { onPick(y) },
                shape = CircleShape,
                color = if (on) scheme.primary else Color.Transparent,
                contentColor = if (on) scheme.onPrimary else scheme.onSurface,
                modifier = Modifier.height(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) { Text(y.toString(), style = MaterialTheme.typography.bodyLarge) }
            }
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
                YearGrid(shown.year, today, Modifier.fillMaxWidth().height(height)) { y ->
                    shown = java.time.YearMonth.of(y, shown.monthValue).let { if (it > thisMonth) thisMonth else it }
                    years = false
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
internal fun SoftField(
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

/**
 * Recording (0.44): the main event, near full screen. The film's poster blurred and dimmed behind; the title in the
 * serif, what to talk about under it; the time over a large live waveform in the middle; big pause/resume and stop. No words while you talk: half-heard ones made you stop and
 * repeat yourself. They're under the memo once you stop. Not a sheet: a layer over the log that settles back into it on stop.
 */
@Composable
private fun RecordingView(
    t: Title,
    elapsedMs: Long,
    level: () -> Float,
    paused: Boolean,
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

            // What to talk about, one question a line: read once, then the voice has the page.
            Column(Modifier.padding(top = 22.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TALK_PROMPT.split(Regex("(?<=\\?) ")).forEach {
                    Text(it, style = MaterialTheme.typography.titleLarge.copy(fontFamily = QuoteFont, fontStyle = FontStyle.Italic, fontSize = 20.sp, lineHeight = 27.sp), color = cream.copy(alpha = 0.55f))
                }
            }

            // Your voice, large, in the middle of the page (1.1.8): the time over the wave.
            Column(Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(Fmt.duration(elapsedMs), style = MaterialTheme.typography.displayLarge.copy(fontFamily = MonoFont, fontSize = 54.sp, lineHeight = 62.sp, letterSpacing = (-2).sp), color = cream.copy(alpha = if (paused) 0.5f else 1f))
                Spacer(Modifier.height(20.dp))
                LiveWave(level, paused, Modifier.fillMaxWidth().weight(1f, fill = false).height(190.dp), fake = preview)
            }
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
                if (paused) "Paused: tap the mic to carry on" else "Your words are written down when you stop",
                style = MaterialTheme.typography.labelMedium,
                color = cream.copy(alpha = 0.5f),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp),
            )
        }
    }
}

/** The film at the top of the log, as the Diary's row (1.1.0): the day on the left, the name, then a mark, year and length. */
@Composable
private fun FilmHead(t: Title, w: Watch) {
    val c = MaterialTheme.colorScheme.onSurfaceVariant
    val rail = fullRail(w)
    Row(Modifier.fillMaxWidth().padding(start = DIARY_INSET, end = DIARY_INSET, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.padding(end = RAIL_SPACE).width(RAIL), horizontalAlignment = Alignment.CenterHorizontally) { DayMark(rail) }
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = 0.sp, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (t.kind == Kind.TV) Icons.Outlined.Tv else Icons.Outlined.Movie, t.kind.label, tint = c, modifier = Modifier.size(14.dp))
                Text(
                    listOfNotNull(t.year?.toString(), Fmt.runtime(t.runtime).takeIf { t.kind != Kind.TV }).joinToString(" · "),
                    style = rowSub().copy(fontFamily = MonoFont, letterSpacing = (-0.2).sp), color = c, maxLines = 1, modifier = Modifier.padding(start = 5.dp),
                )
            }
        }
    }
}

/** A word you can press: cream when [on] (ticked, for a [toggle]), muted when off. */
@Composable
private fun WordButton(text: String, on: Boolean, toggle: Boolean = false, tick: Boolean = toggle, label: String? = null, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.clip(RoundedCornerShape(12.dp))
            .then(if (toggle) Modifier.toggleable(on, role = androidx.compose.ui.semantics.Role.Switch) { onClick() } else Modifier.clickable(onClickLabel = label, onClick = onClick))
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tick && on) Icon(Icons.Rounded.Check, null, Modifier.padding(end = 4.dp).size(16.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp), color = if (on) scheme.onSurface else scheme.onSurfaceVariant)
    }
}

/** A memo's own words under it in the log: on the page, no box, and yours to correct. */
@Composable
private fun NoteWords(value: String, onValueChange: (String) -> Unit, hint: String) {
    val scheme = MaterialTheme.colorScheme
    val words = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp)
    androidx.compose.foundation.text.BasicTextField(
        value, onValueChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = DIARY_INSET).padding(top = 2.dp, bottom = 18.dp),
        textStyle = words.copy(color = scheme.onSurface.copy(alpha = 0.9f)),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(scheme.onSurface),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { field -> Box { if (value.isEmpty()) Text(hint, style = words, color = scheme.onSurfaceVariant.copy(alpha = 0.8f)); field() } },
    )
}

/** Your words on the page, no box: the field's name over what you wrote, one thing to tap. */
@Composable
internal fun PageField(value: String, onValueChange: (String) -> Unit, name: String, hint: String, modifier: Modifier = Modifier, minLines: Int = 1, singleLine: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val words = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp)
    androidx.compose.foundation.text.BasicTextField(
        value, onValueChange,
        modifier = modifier.fillMaxWidth().padding(horizontal = DIARY_INSET),
        textStyle = words.copy(color = scheme.onSurface.copy(alpha = 0.9f)),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(scheme.onSurface),
        minLines = minLines, singleLine = singleLine,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { field ->
            Column {
                Text(name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, letterSpacing = 0.sp), color = scheme.onSurface, modifier = Modifier.padding(bottom = 6.dp))
                Box { if (value.isEmpty()) Text(hint, style = words, color = scheme.onSurfaceVariant.copy(alpha = 0.8f)); field() }
            }
        },
    )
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
        BackWhenGone()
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
        // The same count as the Diary's year line, this watch included. One you'd already seen that year adds nothing to it.
        val again = Store.watchesOf(t.id).any { it.id != w.id && !it.watching && it.year == w.year }
        val n = if (again) 0 else w.year?.let { Store.countThisYear(t.kind, it) } ?: 0
        listOfNotNull(day, if (n > 0) "your ${ordinal(n)} $kind of ${w.year}" else null).joinToString("  ·  ")
    }
    val quote = remember(watchId, t.lines) {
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
                // Keep a line (0.94.47): a quiet link, right where the line would show.
                FadeUp(step++) {
                    KeepLineLink(
                        if (quote == null) "Kept a line?" else "Keep another line",
                        Modifier.padding(top = if (quote == null) 24.dp else 12.dp),
                    ) { nav.open(Route.KeepLine(t.id, watchId = w.id)) }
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
                        onClick = { nav.replace(Route.Story(w.id)) },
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
