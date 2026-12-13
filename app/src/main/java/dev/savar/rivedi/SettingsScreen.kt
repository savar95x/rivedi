@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package dev.savar.rivedi

import androidx.activity.result.IntentSenderRequest
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

val SPEECH_LANGS = listOf(
    "" to "Phone's language",
    "en-IN" to "English (India)",
    "en-US" to "English (US)",
    "en-GB" to "English (UK)",
    "hi-IN" to "Hindi",
)

/**
 * Settings (0.52): trimmed and in the identity. A big serif title, grouped pills, small grey-caps headers, no coral
 * (switches are ink on light, cream on dark). No sheets: the font and the transcription language open as pages.
 * Look · Journal · Sync and backup · About. IMDb ratings and TVmaze have no switches; they're just on.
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

    Page("Settings", onBack = onBack, serif = true) { pad ->
    Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
            Group("Look") {
                item {
                    Pad {
                        Text("Theme", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(12.dp))
                        Segmented(ThemeMode.entries, ThemePrefs.mode, { it.label }) { ThemePrefs.setMode(ctx, it) }
                    }
                }
                item {
                    SwitchRow("Pure black", ThemePrefs.pureBlack, enabled = isAppDark(), icon = Icons.Rounded.Contrast) { ThemePrefs.setPureBlack(ctx, it) }
                }
            }

            Group("Journal") {
                // Off by default (0.40): a log is the headline score and your voice. On, it also asks for the other
                // scores and how you watched, and their settings appear here.
                item {
                    SwitchRow("Advanced logging", s.advanced, icon = Icons.Rounded.Layers, summary = "More scores, how you watched") { on ->
                        Store.updateSettings(ctx) { it.copy(advanced = on) }
                    }
                }
                if (s.advanced) {
                    item {
                        NavRow(Icons.Rounded.Tune, "Scores", s.activeAxes.let { a -> if (a.isEmpty()) "None" else "${a.first().label} first · ${a.size} on" }) { nav.open(Route.ScoresPage) }
                    }
                    item {
                        NavRow(Icons.Rounded.Weekend, "How you watch", if (s.presets.isEmpty()) "" else "${s.presets.size} saved ${if (s.presets.size == 1) "setup" else "setups"}") {
                            nav.open(Route.WatchingPage)
                        }
                    }
                }
                item {
                    NavRow(
                        Icons.Rounded.Language,
                        "Transcription language",
                        SPEECH_LANGS.firstOrNull { it.first == s.speechLang }?.second ?: s.speechLang,
                    ) { nav.open(Route.LanguagePage) }
                }
            }

            Group("Sync and backup") {
                item {
                    SwitchRow(
                        "Sync with Google Drive",
                        Drive.on,
                        icon = Icons.Rounded.CloudSync,
                        summary = when {
                            driveMessage != null -> driveMessage
                            !Drive.on -> "Off · everything stays on this phone"
                            Drive.needsConsent -> "Paused · approve again"
                            Drive.waitingForWifi -> "Waiting for Wi-Fi"
                            Drive.busy -> "Syncing…"
                            Drive.error != null -> Drive.error
                            Drive.lastSync == 0L -> listOf(Drive.email, "starting").filter { it.isNotBlank() }.joinToString(" · ")
                            else -> listOf(Drive.email, "synced ${Fmt.ago(Drive.lastSync)}").filter { it.isNotBlank() }.joinToString(" · ")
                        },
                    ) { want ->
                        driveMessage = null
                        if (!want) Drive.disconnect(ctx) else connectDrive()
                    }
                }
                if (Drive.on && Drive.needsConsent) {
                    item { NavRow(Icons.Rounded.Refresh, "Reconnect Google Drive", "") { connectDrive() } }
                }
                item {
                    SwitchRow(
                        "Use mobile data for sync",
                        Net.mobileData,
                        icon = Icons.Rounded.SignalCellularAlt,
                        summary = if (Net.mobileData) null else "Waits for Wi-Fi",
                    ) { Net.setMobileData(ctx, it) }
                }
                item { NavRow(Icons.Rounded.Backup, "Back up everything", "") { exporter.launch(Backup.fileName()) } }
                item {
                    NavRow(Icons.Rounded.Restore, "Restore from backup", "Merges in; nothing is wiped") {
                        importer.launch(arrayOf("application/zip", "application/octet-stream"))
                    }
                }
                // For a notebook: plain JSON, documented in docs/export-schema.md. Save it to Drive from the picker.
                item { NavRow(Icons.Rounded.DataObject, "Export for analysis", "") { analysis.launch(Export.fileName()) } }
            }

            Group("About") {
                item {
                    val version = remember {
                        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
                    }
                    val u = Updater.state
                    NavRow(
                        Icons.Rounded.SystemUpdate,
                        "Rivedi $version",
                        when (u) {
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
                item {
                    NavRow(Icons.Rounded.Code, "Source code", "github.com/savar95x/rivedi") { openUrl(ctx, "https://github.com/savar95x/rivedi") }
                }
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
}

/** Settings → Transcription language, as a page (0.52; was a dialog). */
@Composable
fun LanguagePage() {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val s = Store.settings
    Page("Transcription language", onBack = { nav.back() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            Text(
                "What you speak in. Offline transcription needs the language downloaded in your phone's speech settings.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            )
            Group {
                SPEECH_LANGS.forEach { (tag, label) ->
                    item {
                        ChoiceRow(label, selected = s.speechLang == tag) {
                            Store.updateSettings(ctx) { it.copy(speechLang = tag) }
                            nav.back()
                        }
                    }
                }
            }
        }
    }
}

/** A row in a single-choice list: the label, and a check on the chosen one (no coral). */
@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onSurface)
    }
}

