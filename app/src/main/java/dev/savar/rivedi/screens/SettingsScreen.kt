@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.activity.result.IntentSenderRequest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Balance // speech test v1
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch

val SPEECH_LANGS = listOf(
    "" to "Phone's language",
    "en-IN" to "English (India)",
    "en-US" to "English (US)",
    "en-GB" to "English (UK)",
    "hi-IN" to "Hindi",
)

/**
 * Settings (0.94.36, in the Diary's look): the serif title, sentence-case cream headings at [CONTENT_INSET] like the
 * Diary's months, rows as the Diary's grouped pills (title over a muted line, the icon plain and muted beside it, no
 * tinted circle). No coral, no sheets. Rewind · Look · Voice memos · Sync · Your data · About.
 */
@Composable
fun SettingsScreen(onBack: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val s = Store.settings

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) scope.launch { Backup.export(ctx, uri).onSuccess { nav.toast(it) }.onFailure { nav.toast("Backup failed: ${it.message}") } }
    }
    val driveScope = rememberCoroutineScope()
    var driveMessage by remember { mutableStateOf<String?>(null) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        driveScope.launch {
            when (val step = Drive.connected(ctx, res.data)) {
                is Drive.Step.Failed -> driveMessage = step.message
                else -> driveMessage = null
            }
        }
    }
    val analysis = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) scope.launch { Export.write(ctx, uri).onSuccess { nav.toast(it) }.onFailure { nav.toast("Export failed: ${it.message}") } }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch { Backup.import(ctx, uri).onSuccess { nav.toast(it) }.onFailure { nav.toast("Import failed: ${it.message}") } }
    }
    fun connectDrive() {
        driveScope.launch {
            when (val step = Drive.connect(ctx)) {
                is Drive.Step.Consent -> consent.launch(IntentSenderRequest.Builder(step.intent.intentSender).build())
                is Drive.Step.Failed -> driveMessage = step.message
                Drive.Step.Done -> Unit
            }
        }
    }
    LaunchedEffect(Unit) { if (!SpeechSupport.checked) SpeechSupport.refresh(ctx) }
    // How much of the user's Drive Rivedi takes: the last figure shows at once, a fresh one replaces it.
    // 0.94.76: and again after every sync, so a tap on the Google Drive row shows the new figure when it's done.
    LaunchedEffect(Drive.on, Drive.lastSync) { if (Drive.on) Drive.measure(ctx) }

    Page("Settings", onBack = onBack, serif = true) { pad ->
    Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp)) {
        // Rewind isn't a tab for now (1.1.3): this is the way to it.
        Spacer(Modifier.height(8.dp))
        Group { item { SettingRow(Icons.Rounded.FastRewind, "Rewind", "Your years, taste and habits") { nav.open(Route.RewindPage) } } }

        SettingsHeading("Look")
        Group {
            // Dark only since 0.93.12: Pure black is the one choice left.
            item { SettingSwitch(Icons.Rounded.Contrast, "Pure black", "For OLED screens", ThemePrefs.pureBlack) { ThemePrefs.setPureBlack(ctx, it) } }
        }

        SettingsHeading("Voice memos")
        Group {
            item { SettingRow(Icons.Rounded.Mic, "Speech to text", if (Parakeet.chosen) listOfNotNull("Parakeet", parakeetText(short = true)).joinToString(" · ") else "Google") { nav.open(Route.SpeechPage) } }
            item {
                val label = SPEECH_LANGS.firstOrNull { it.first == s.speechLang }?.second ?: s.speechLang
                SettingRow(Icons.Rounded.Language, "Transcription language", listOfNotNull(label, statusText(SpeechSupport.status(s.speechLang))).joinToString(" · ")) {
                    nav.open(Route.LanguagePage)
                }
            }
        }

        SettingsHeading("Sync")
        Group {
            item {
                // 0.94.80, the owner's ask: the row read as three stacked lines. Now the row says who it syncs as, one
                // line like every other row, and a slim strip under it says how sync stands and what it takes in Drive.
                DriveRow(
                    line = if (!Drive.on) driveMessage ?: "Off · only on this phone" else Drive.email.ifBlank { "Connected" },
                    status = when {
                        driveMessage != null -> driveMessage!!
                        Drive.needsConsent -> "Paused · approve again"
                        Drive.waitingForWifi -> "Waiting for Wi-Fi"
                        Drive.busy -> "Syncing…"
                        Drive.error != null -> Drive.error!!
                        Drive.lastSync == 0L -> "Starting"
                        else -> "Synced ${Fmt.ago(Drive.lastSync)}"
                    },
                    space = space(ctx),
                    // 0.94.76: a tap on the row (or the strip) syncs now and measures again; the switch turns it on or off.
                    onSync = { if (Drive.on) { driveMessage = null; Drive.syncSoon(ctx) } else connectDrive() },
                ) { want ->
                    driveMessage = null
                    if (!want) Drive.disconnect(ctx) else connectDrive()
                }
            }
            if (Drive.on && Drive.needsConsent) {
                item { SettingRow(Icons.Rounded.Refresh, "Reconnect Google Drive", "Google's approval ran out") { connectDrive() } }
            }
            item {
                SettingSwitch(
                    Icons.Rounded.SignalCellularAlt,
                    "Use mobile data",
                    if (Net.mobileData) "Syncs anywhere" else "Waits for Wi-Fi",
                    Net.mobileData,
                ) { Net.setMobileData(ctx, it) }
            }
        }

        SettingsHeading("Your data")
        Group {
            item { SettingRow(Icons.Rounded.Backup, "Back up everything", "Journal and voice memos, one .zip") { exporter.launch(Backup.fileName()) } }
            item {
                SettingRow(Icons.Rounded.Restore, "Restore from backup", "Merges in; nothing is wiped") {
                    importer.launch(arrayOf("application/zip", "application/octet-stream"))
                }
            }
            // For a notebook: plain JSON, documented in docs/export-schema.md. Never read back in.
            item { SettingRow(Icons.Rounded.DataObject, "Export for analysis", "Scores and notes as plain JSON · no audio") { analysis.launch(Export.fileName()) } }
            // 0.94.39: deleting from the screens moves things here first.
            item {
                val n = Store.bin().size
                SettingRow(Icons.Rounded.Delete, "Bin", (if (n == 0) "Empty" else "$n " + if (n == 1) "item" else "items") + " · deleted things stay ${Bin.DAYS} days") { nav.open(Route.BinPage) }
            }
        }

        SettingsHeading("About")
        Group {
            item {
                val version = remember {
                    runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
                }
                val u = Updater.state
                val dev = remember { Updater.isDev(ctx) }
                SettingRow(
                    Icons.Rounded.SystemUpdate,
                    if (dev) "Rivedi Dev ${version.removeSuffix("-dev")}" else "Rivedi $version",
                    if (dev) "Installed from your laptop" else when (u) {
                        is Updater.State.Available -> "Update available: ${u.release.version}"
                        is Updater.State.Ready -> "${u.release.version} ready · tap to install"
                        is Updater.State.Downloading -> "Downloading ${u.release.version}… ${(u.progress * 100).toInt()}%"
                        is Updater.State.Installing -> "Installing ${u.release.version}…"
                        is Updater.State.Failed -> "Update failed: ${u.message}"
                        Updater.State.UpToDate -> Updater.checkError?.let { "Couldn't check: $it" } ?: "Up to date"
                        Updater.State.Idle -> Updater.checkError?.let { "Couldn't check · tap to retry" } ?: "Tap to check for updates"
                    },
                ) {
                    when (u) {
                        is Updater.State.Available, is Updater.State.Ready, is Updater.State.Failed -> Updater.update(ctx)
                        is Updater.State.Downloading, is Updater.State.Installing -> Unit
                        else -> Updater.check(ctx)
                    }
                }
            }
            item { SettingRow(Icons.Rounded.NewReleases, "What's new", "Every change, version by version") { nav.open(Route.ChangelogPage) } }
            item {
                SettingRow(Icons.Rounded.Code, "Source code", "github.com/savar95x/rivedi") { openUrl(ctx, "https://github.com/savar95x/rivedi") }
            }
        }
        Column(Modifier.padding(start = CONTENT_INSET, end = CONTENT_INSET, top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Your reviews stay on your phone and in your own Google Drive.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // The data's licences ask for credit, and TVmaze's for a link back: kept, small.
            Text(
                "Film details from Wikidata and Wikipedia. Show data from TVmaze (CC BY-SA).",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { openUrl(ctx, "https://www.tvmaze.com") },
            )
        }
    }
    }
}

/** How a speech language works on this phone, in a few words; null when we can't tell. */
private fun statusText(st: SpeechSupport.Status): String? = when (st) {
    SpeechSupport.Status.OFFLINE -> "Works offline"
    SpeechSupport.Status.DOWNLOADING -> "Downloading for offline"
    SpeechSupport.Status.CAN_DOWNLOAD, SpeechSupport.Status.ONLINE -> "Uses the internet"
    SpeechSupport.Status.UNKNOWN -> null
}

/** How Parakeet stands, in a few words. [short]: on Settings' own row, null once it's simply working. */
private fun parakeetText(short: Boolean = false): String? = when (Parakeet.state) {
    Parakeet.State.ABSENT -> if (short) "not downloaded" else "English only, on your phone, with punctuation · 482\u00A0MB to download"
    Parakeet.State.DOWNLOADING -> "Downloading, ${(Parakeet.progress * 100).toInt()}%"
    Parakeet.State.NO_WIFI -> if (short) "waiting for Wi-Fi" else "Waiting for Wi-Fi · tap to use mobile data (482\u00A0MB)"
    Parakeet.State.UNPACKING -> "Installing, ${(Parakeet.progress * 100).toInt()}%"
    Parakeet.State.READY -> if (short) null else "English only, on your phone, with punctuation"
    Parakeet.State.FAILED -> (Parakeet.error ?: "Couldn't download it") + if (short) "" else " · tap to try again"
}

/** Settings → Speech to text: Google's recognizer or Parakeet, which is downloaded when it's first chosen. */
@Composable
fun SpeechPage() {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    Page("Speech to text", onBack = { nav.back() }, serif = true) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp)) {
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Text(
                "What writes down your voice notes.",
                style = MaterialTheme.typography.bodyMedium, color = muted,
                modifier = Modifier.padding(start = CONTENT_INSET, end = CONTENT_INSET, top = 4.dp, bottom = 20.dp),
            )
            Group {
                item { ChoiceRow("Google", "In the language you chose", selected = !Parakeet.chosen) { Parakeet.choose(ctx, false) } }
                if (Parakeet.supported || Parakeet.chosen) item { ChoiceRow("Parakeet", parakeetText(), selected = Parakeet.chosen) { Parakeet.choose(ctx, true) } }
            }
            val coming = Parakeet.state == Parakeet.State.DOWNLOADING || Parakeet.state == Parakeet.State.NO_WIFI
            if (coming || Parakeet.state == Parakeet.State.UNPACKING) Text(
                "Google does it until Parakeet is ready. The download goes on if you leave Rivedi.",
                style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.padding(horizontal = CONTENT_INSET, vertical = 16.dp),
            ) else Spacer(Modifier.height(20.dp))
            if (coming) Group { item { SettingRow(Icons.Rounded.Close, "Stop the download", null) { Parakeet.remove(ctx) } } }
            // speech test v1: this block
            if (Parakeet.state == Parakeet.State.READY) {
                Group { item { SettingSwitch(Icons.Rounded.Balance, "Test them against each other", "Every note is written down twice; you tap the closer one", SpeechTest.wanted) { SpeechTest.want(it) } } }
                val n = SpeechTest.tally
                Text(
                    if (n.all == 0) "No names on the two versions, so you judge the words. Transcribe again, in a note's ⋯ menu, tests your older notes too."
                    else "Closer so far: Google ${n.google}, Parakeet ${n.parakeet}, no difference ${n.same}. About 20 notes settle it.",
                    style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.padding(horizontal = CONTENT_INSET, vertical = 16.dp),
                )
            }
            if (Parakeet.state == Parakeet.State.READY && Parakeet.pending.isEmpty()) Group {
                item { SettingRow(Icons.Rounded.Delete, "Delete Parakeet", "Frees 660 MB; your words stay") { Parakeet.remove(ctx) } }
            }
            Text(
                "Parakeet is by NVIDIA (CC BY 4.0), run by sherpa-onnx.",
                style = MaterialTheme.typography.labelMedium, color = muted.copy(alpha = 0.7f), modifier = Modifier.padding(start = CONTENT_INSET, end = CONTENT_INSET, top = 24.dp),
            )
        }
    }
}

/** Settings → Transcription language, as a page (0.52; 0.94.36: says what works offline, and fetches it). */
@Composable
fun LanguagePage() {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val s = Store.settings
    LaunchedEffect(Unit) { SpeechSupport.refresh(ctx) }
    Page("Transcription language", onBack = { nav.back() }, serif = true) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp)) {
            Text(
                "What you speak in, for Google. Languages your phone hasn't downloaded go through Google's speech service, so they need the internet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = CONTENT_INSET, end = CONTENT_INSET, top = 4.dp, bottom = 20.dp),
            )
            Group {
                SPEECH_LANGS.forEach { (tag, label) ->
                    item {
                        val st = SpeechSupport.status(tag)
                        ChoiceRow(label, statusText(st), selected = s.speechLang == tag) {
                            Store.updateSettings(ctx) { it.copy(speechLang = tag) }
                            if (st == SpeechSupport.Status.CAN_DOWNLOAD && SpeechSupport.download(ctx, tag)) {
                                nav.toast("Downloading $label for offline use. Until then it uses the internet.")
                            }
                            nav.back()
                        }
                    }
                }
            }
        }
    }
}

/** A section heading, the Diary's month heading: sentence case, cream, labelLarge, at [CONTENT_INSET]. */
@Composable
private fun SettingsHeading(label: String, first: Boolean = false) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = CONTENT_INSET, top = if (first) 8.dp else 28.dp, bottom = 8.dp),
    )
}

/** A row's leading icon: plain and muted, no tinted circle (the Diary's rows lead with a poster, not a badge). */
@Composable
private fun SettingIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
}

/** The two lines of a row: the Diary row's title (titleMedium) over its muted line (bodyMedium). */
@Composable
private fun RowScope.SettingText(title: String, line: String?) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!line.isNullOrBlank()) {
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A row that opens or does something, here and on the log (1.0.8). No chevron: the Diary's rows don't need one to be tapped. */
@Composable
internal fun SettingRow(icon: ImageVector, title: String, line: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(onClick = onClick).padding(start = CONTENT_INSET, end = 20.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingIcon(icon)
        Spacer(Modifier.width(18.dp))
        SettingText(title, line)
    }
}

/** A row with a switch; the whole row toggles. */
@Composable
internal fun SettingSwitch(
    icon: ImageVector, title: String, line: String?, checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(start = CONTENT_INSET, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingIcon(icon)
        Spacer(Modifier.width(18.dp))
        SettingText(title, line)
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            thumbContent = if (checked) ({ Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }) else null,
        )
    }
}

/**
 * The Google Drive row (0.94.80): the account on one line like every other row, the split switch, and, while it's
 * on, a slim strip under it aligned with the text: how sync stands on the left (the sync icon turns while it runs),
 * what Rivedi takes in Drive on the right. The row and the strip both sync now; the switch turns sync on or off.
 */
@Composable
private fun DriveRow(line: String, status: String, space: String?, onSync: () -> Unit, onChange: (Boolean) -> Unit) {
    val on = Drive.on
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clickable(onClick = onSync)
                    .padding(start = CONTENT_INSET, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingIcon(Icons.Rounded.CloudSync)
                Spacer(Modifier.width(18.dp))
                SettingText("Google Drive", line)
            }
            Box(Modifier.width(1.dp).height(32.dp).background(MaterialTheme.colorScheme.outlineVariant))
            Box(
                Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange)
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            ) {
                Switch(
                    checked = on,
                    onCheckedChange = null,
                    thumbContent = if (on) ({ Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }) else null,
                )
            }
        }
        if (!on) return@Column
        val textStart = CONTENT_INSET + 22.dp + 18.dp
        Box(
            Modifier.padding(start = textStart, end = 20.dp).fillMaxWidth().height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        )
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onSync)
                .padding(start = textStart, end = 20.dp, top = 11.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val turn = if (Drive.busy) {
                val spin = rememberInfiniteTransition(label = "sync")
                spin.animateFloat(0f, -360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "turn").value
            } else 0f
            Icon(Icons.Rounded.Sync, contentDescription = null, tint = muted, modifier = Modifier.size(16.dp).rotate(turn))
            Spacer(Modifier.width(8.dp))
            Text(
                status, style = MaterialTheme.typography.bodySmall, color = muted,
                // 0.95.x: one line, never wrapped ("Synced just now" broke in two on the owner's phone); only an error may take two.
                maxLines = if (Drive.error != null) 2 else 1, softWrap = Drive.error != null,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (space != null) {
                Spacer(Modifier.width(12.dp))
                Text(space, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** A row in a single-choice list: the label over how it works here, and a check on the chosen one (no coral). */
@Composable
private fun ChoiceRow(label: String, line: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(start = CONTENT_INSET, end = 20.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingText(label, line)
        if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Settings → About → What's new (0.94.42): the changelog shipped in the APK, newest first. Each release as a Diary
 * heading (version, then the day, muted; "This version" on the installed one) over one plain card of its changes.
 */
@Composable
fun ChangelogPage() {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val releases = remember { Changelog.load(ctx) }
    val current = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() }
    // A long list (every release since 0.1): the same fast scrollbar as the Diary, its bubble naming the version.
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    Page("What's new", onBack = { nav.back() }, serif = true) { pad ->
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().padding(pad)) {
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
        ) {
            if (releases.isEmpty()) {
                item {
                    Text(
                        "The changelog isn't in this build.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = CONTENT_INSET, top = 8.dp),
                    )
                }
            }
            releases.forEachIndexed { i, r ->
                item(key = "h:${r.version}") {
                    Row(
                        Modifier.fillMaxWidth().padding(start = CONTENT_INSET, end = CONTENT_INSET, top = if (i == 0) 8.dp else 28.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(r.version, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        val tail = listOfNotNull(Changelog.day(r.date).ifBlank { null }, if (r.version == current) "This version" else null).joinToString(" · ")
                        if (tail.isNotEmpty()) {
                            Text(
                                "  ·  $tail",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item(key = "b:${r.version}") {
                    androidx.compose.material3.Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            Modifier.padding(start = CONTENT_INSET, end = 20.dp, top = 16.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            r.items.forEach { item -> ChangeLine(item) }
                        }
                    }
                }
            }
        }
        // Two list items per release (heading, card): item i belongs to release i / 2.
        FastScroller(list, { releases.getOrNull(it / 2)?.version }, clearBottom = 16.dp)
        }
    }
}

@Composable
private fun ChangeLine(item: Changelog.Item) {
    val sub = item.depth > 0
    Row(Modifier.padding(start = if (sub) 16.dp else 0.dp)) {
        Text(
            if (sub) "–" else "•",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(14.dp),
        )
        Text(
            item.text,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
            color = if (sub) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** How much of the user's Drive Rivedi takes, "4.6 MB · 26 memos", or null before the first measure. */
private fun space(ctx: android.content.Context): String? {
    val used = Drive.usedBytes
    if (used < 0) return if (Drive.measuring) "Measuring space…" else null
    return listOfNotNull(
        android.text.format.Formatter.formatShortFileSize(ctx, used),
        when (Drive.usedMemos) { 0 -> null; 1 -> "1 memo"; else -> "${Drive.usedMemos} memos" },
    ).joinToString(" · ")
}
