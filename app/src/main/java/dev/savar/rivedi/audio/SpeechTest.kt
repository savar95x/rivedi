package dev.savar.rivedi

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/*
 * SPEECH TEST V1: temporary, to settle Google or Parakeet. Every note is written down by both, and the owner taps the
 * closer one without being told which is which. To remove it: delete this file, then every line or block marked
 * "speech test v1" elsewhere (grep: app, tests, CLAUDE.md, DESIGN.md). Nothing of it is in the journal: a note always
 * holds plain words (Google's until he picks).
 */
object SpeechTest {
    enum class Pick { GOOGLE, PARAKEET, NEITHER }

    /** One note's two versions; null while one is still coming. [flip]: Parakeet's is shown first. [again]: the note has words already. */
    data class Two(val google: String? = null, val parakeet: String? = null, val flip: Boolean = kotlin.random.Random.nextBoolean(), val again: Boolean = false) {
        val ready get() = google != null && parakeet != null
        fun shown(): List<Pair<Pick, String>> = listOf(Pick.GOOGLE to google.orEmpty(), Pick.PARAKEET to parakeet.orEmpty()).let { if (flip) it.reversed() else it }
    }

    data class Tally(val google: Int = 0, val parakeet: Int = 0, val same: Int = 0) {
        val all get() = google + parakeet + same
    }

    /** Settings' switch: on from the start, since Parakeet is only there to be judged. */
    var wanted by mutableStateOf(true); private set
    val on: Boolean get() = wanted && Parakeet.state == Parakeet.State.READY
    var tally by mutableStateOf(Tally()); private set
    private val twos = mutableStateMapOf<String, Two>()
    private var app: Context? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("speech_test", Context.MODE_PRIVATE)

    /** After the journal and [Parakeet], whose state says what can still come. */
    fun load(ctx: Context) {
        app = ctx.applicationContext
        val p = prefs(ctx)
        wanted = p.getBoolean("wanted", true)
        tally = Tally(p.getInt("google", 0), p.getInt("parakeet", 0), p.getInt("same", 0))
        val memos = Store.watches.filter { !it.deleted }.flatMap { w -> w.memos.map { it.file } }.toSet()
        runCatching {
            val o = JSONObject(p.getString("twos", "{}") ?: "{}")
            o.keys().forEach { file ->
                val t = o.getJSONObject(file)
                val two = Two(t.text("google"), t.text("parakeet"), t.optBoolean("flip"), t.optBoolean("again"))
                if (file in memos && two.google != null && (two.ready || file in Parakeet.pending)) twos[file] = two
            }
        }
    }

    private fun JSONObject.text(k: String): String? = if (has(k)) getString(k) else null

    private fun keep() {
        val o = JSONObject()
        twos.forEach { (f, t) -> o.put(f, JSONObject().putOpt("google", t.google).putOpt("parakeet", t.parakeet).put("flip", t.flip).put("again", t.again)) }
        prefs(app ?: return).edit().putBoolean("wanted", wanted).putInt("google", tally.google).putInt("parakeet", tally.parakeet).putInt("same", tally.same)
            .putString("twos", o.toString()).apply()
    }

    fun want(on: Boolean) { wanted = on; keep() }

    // ---------- one note ----------

    fun start(file: String, again: Boolean = false) { twos[file] = Two(again = again); keep() }
    fun drop(file: String) { if (twos.remove(file) != null) keep() }
    /** Both are in and they differ: time to pick. */
    fun ready(file: String): Two? = twos[file]?.takeIf { it.ready }
    /** A new note whose versions aren't both in: showing the first would say whose it is. */
    fun waiting(file: String): Boolean = twos[file]?.let { !it.ready && !it.again } == true
    fun needsGoogle(file: String): Boolean = twos[file]?.let { it.google == null } == true
    fun isAgain(file: String): Boolean = twos[file]?.again == true
    fun takes(file: String): Boolean = twos[file]?.let { it.parakeet == null } == true

    fun google(file: String, words: String) { twos[file]?.let { twos[file] = it.copy(google = words.trim()); settle(file) } }
    fun parakeet(file: String, words: String) { twos[file]?.let { twos[file] = it.copy(parakeet = words.trim()); settle(file) } }

    /** Nothing to pick when one of them wrote nothing (it isn't counted: it may have been the network) or both wrote the same. */
    private fun settle(file: String) {
        val t = twos[file] ?: return
        val g = t.google
        val p = t.parakeet
        if (g != null && p != null) {
            if (g.isBlank() || p.isBlank()) {
                twos.remove(file)
                if (g.isBlank() && p.isNotBlank()) Parakeet.hand(file, p, null)
            } else if (plain(g) == plain(p)) {
                twos.remove(file)
                tally = tally.copy(same = tally.same + 1)
            }
        }
        keep()
    }

    /** Only the words: Parakeet's commas and capitals aren't what's being judged. */
    internal fun plain(s: String): String = Regex("""[\p{L}\p{N}']+""").findAll(s.lowercase()).joinToString(" ") { it.value }

    /** The words to keep, or null for the ones already there. */
    fun pick(file: String, p: Pick): String? {
        val t = ready(file) ?: return null
        twos.remove(file)
        tally = when (p) {
            Pick.GOOGLE -> tally.copy(google = tally.google + 1)
            Pick.PARAKEET -> tally.copy(parakeet = tally.parakeet + 1)
            Pick.NEITHER -> tally.copy(same = tally.same + 1)
        }
        keep()
        return when (p) { Pick.GOOGLE -> t.google; Pick.PARAKEET -> t.parakeet; Pick.NEITHER -> null }
    }

    /** Tests and screenshots only. */
    internal fun seed(two: Map<String, Two> = emptyMap(), t: Tally = Tally()) { app = null; twos.clear(); twos.putAll(two); tally = t; wanted = true }
}

/** Two versions of one note, no names. [onPick] gets the words to keep, or null to leave what's there. */
@Composable
fun SpeechPick(file: String, two: SpeechTest.Two, modifier: Modifier = Modifier, onPick: (String?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Which is closer to what you said?", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp), color = scheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 2.dp))
        two.shown().forEach { (who, words) ->
            Surface(shape = RoundedCornerShape(16.dp), color = scheme.surfaceContainer, contentColor = scheme.onSurface, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    ExpandableText(words, lines = 8, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp, color = scheme.onSurface.copy(alpha = 0.9f)))
                    FilledTonalButton(
                        onClick = { onPick(SpeechTest.pick(file, who)) }, contentPadding = PaddingValues(horizontal = 16.dp),
                        modifier = Modifier.align(Alignment.End).padding(top = 10.dp).height(36.dp),
                    ) { Text("This one") }
                }
            }
        }
        TextButton(onClick = { onPick(SpeechTest.pick(file, SpeechTest.Pick.NEITHER)) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(if (two.again) "Keep what I had" else "Can't tell", color = scheme.onSurfaceVariant)
        }
    }
}
