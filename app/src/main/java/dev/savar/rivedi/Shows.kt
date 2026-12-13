package dev.savar.rivedi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Series with their own rhythm (0.76): a show is logged a season at a time (or "whole show"), like a film; while
 * it's in progress it sits on the Diary's Watching shelf with where you are ("S2 · E5"). Episodes are progress only,
 * never reviewed. Pure logic here (tested in ModelTest); the shelf and the progress page below.
 */
object Shows {
    data class Progress(val season: Int, val episode: Int?) {
        /** "S2 · E5", or "S2" when the episode isn't known (older watches with no note to read it from). */
        val label get() = "S$season" + (episode?.let { " · E$it" } ?: "")
        /** "S2 E6", Tonight's next episode. */
        val short get() = "S$season" + (episode?.let { " E$it" } ?: "")
    }

    /** On the shelf: still watching, not stopped. */
    fun onShelf(w: Watch) = w.watching && w.stoppedAt == null

    private val EPISODE = Regex("""(?i)\b(?:ep(?:isode)?s?\.?|e)\s*(\d+)(?:\s*[–\-—to]+\s*(\d+))?""")

    /** The episode an older note names ("Ep 1–6" → 6, "episode 3" → 3), or null. */
    fun episodeIn(note: String): Int? = EPISODE.find(note)?.let { m -> (m.groupValues[2].ifBlank { m.groupValues[1] }).toIntOrNull() }

    /** Where you are: the saved progress, else the watch's last season and an episode its note names. */
    fun progress(w: Watch): Progress = Progress(
        w.progressSeason ?: w.seasons.lastOrNull() ?: 1,
        w.progressEpisode ?: episodeIn(w.episodes),
    )

    /** Episodes in [season] of [t], if TVmaze told us. */
    fun episodesIn(t: Title, season: Int): Int? = t.seasonEpisodes.getOrNull(season - 1)?.takeIf { it > 0 }

    /** At the season's last episode (only known when TVmaze counted it). */
    fun atEnd(t: Title, p: Progress): Boolean = episodesIn(t, p.season)?.let { (p.episode ?: 0) >= it } == true

    /**
     * One more episode watched. Without a known count it just counts up; past a season's known last episode it rolls
     * into the next season (0.80), and at the show's last episode it stays there.
     */
    fun bump(t: Title, p: Progress): Progress {
        val n = episodesIn(t, p.season)
        val next = (p.episode ?: 0) + 1
        if (n == null || next <= n) return p.copy(episode = next)
        return if (moreAfter(t, p.season)) Progress(p.season + 1, 1) else p.copy(episode = n)
    }

    /** Is there a season after [season]? Known from the show's count, or from TVmaze listing its episodes. */
    private fun moreAfter(t: Title, season: Int): Boolean = t.seasons?.let { season < it } ?: false || episodesIn(t, season + 1) != null

    /** +1 episode from outside the progress page (0.93.11, the long-press window): bump, save, say where you are. */
    fun plusOne(t: Title, w: Watch): Progress {
        val np = bump(t, progress(w))
        val s = np.season.coerceAtLeast(1).let { s -> lastSeason(t)?.let { s.coerceAtMost(it) } ?: s }
        Store.saveWatch(w.copy(progressSeason = s, progressEpisode = np.episode, seasons = listOf(s), whole = false))
        return Progress(s, np.episode)
    }

    /** At the last episode there is (0.80): the progress page's big button becomes Finished. */
    fun done(t: Title, p: Progress): Boolean = atEnd(t, p) && !moreAfter(t, p.season)

    /**
     * What part of a show an entry covers (0.80, "the show, not seasons"): nothing for the whole show, or for every
     * season it has; otherwise "S3", "S3–4", "S1, S3". Stored data is never rewritten, only shown this way.
     */
    fun part(w: Watch, t: Title?): String {
        val s = w.seasons
        if (w.whole || s.isEmpty()) return ""
        val total = t?.seasons
        if (total != null && total > 0 && (1..total).all { it in s }) return ""
        return when {
            s.size == 1 -> "S${s[0]}"
            s.zipWithNext().all { (a, b) -> b == a + 1 } -> "S${s.first()}–${s.last()}"
            else -> s.joinToString(", ") { "S$it" }
        }
    }

    /** [part] with the episodes note, for the title page's watch line. */
    fun partWithEpisodes(w: Watch, t: Title?): String = listOf(part(w, t), w.episodes.trim()).filter { it.isNotBlank() }.joinToString(" · ")

    /** The next episode to watch, for Tonight: the one after where you are, rolling into the next season; just the season when the episode isn't known. */
    fun next(t: Title, p: Progress): Progress {
        val ep = p.episode ?: return p
        val n = episodesIn(t, p.season)
        val more = t.seasons?.let { p.season < it } ?: true
        return if (n != null && ep >= n && more) Progress(p.season + 1, 1) else p.copy(episode = ep + 1)
    }

    /** The season to start on: the one after the last you finished, else 1 (never past the show's last season). */
    fun startSeason(t: Title, watches: List<Watch>): Int {
        val last = watches.filter { !it.watching }.maxOfOrNull { w -> if (w.whole) t.seasons ?: 1 else w.seasons.maxOrNull() ?: 0 } ?: 0
        val s = last + 1
        return t.seasons?.let { s.coerceAtMost(it) } ?: s
    }

    /** How many seasons a finished watch counts for (0.76): its seasons, or the show's for "whole show", at least 1. */
    fun seasonCount(w: Watch, t: Title): Int = when {
        w.whole -> t.seasons ?: maxOf(1, w.seasons.size)
        else -> maxOf(1, w.seasons.size)
    }

    /** Minutes a finished show watch took, when every season in it has a known episode count and runtime; else null. */
    fun minutes(w: Watch, t: Title): Int? {
        val runtime = t.runtime ?: return null
        val seasons = if (w.whole) t.seasons?.let { (1..it).toList() } ?: return null else w.seasons.ifEmpty { return null }
        return seasons.sumOf { s -> (episodesIn(t, s) ?: return null) * runtime }
    }

    /**
     * Start watching [t] (0.76): a stopped watch comes back to the shelf; otherwise a new watch starts at the season
     * after the last one you finished, episode 1. Returns the watch on the shelf.
     */
    fun start(t: Title): Watch {
        val ws = Store.watchesOf(t.id)
        ws.firstOrNull { onShelf(it) }?.let { return it }
        val stopped = ws.filter { it.watching && it.stoppedAt != null }.maxByOrNull { it.updatedAt }
        val w = stopped?.copy(stoppedAt = null) ?: run {
            val s = startSeason(t, ws)
            Watch(titleId = t.id, watching = true, seasons = listOf(s), progressSeason = s, progressEpisode = 1)
        }
        Store.saveWatch(w)
        return w
    }

    /**
     * Saved shows without an episode length get TVmaze's average (0.93.3), one at a time in the background at start
     * (TVmaze allows about 20 calls per 10 s). Shows TVmaze doesn't know stay without one.
     */
    suspend fun fillRuntimes(titles: List<Title>) {
        titles.filter { it.kind == Kind.TV && !it.deleted && it.runtime == null }.forEach { t ->
            val m = withContext(Dispatchers.IO) { runCatching { Maze.showFor(t)?.runtime }.getOrNull() }
            if (m != null) Store.setRuntime(t.id, m)
            kotlinx.coroutines.delay(800)
        }
    }

    /** Fetches a show's episodes per season once, in the background, if we don't have them. */
    suspend fun ensureEpisodes(t: Title) {
        if (t.kind != Kind.TV || t.seasonEpisodes.any { it > 0 }) return
        val counts = withContext(Dispatchers.IO) { runCatching { Maze.episodes(t) }.getOrDefault(emptyList()) }
        if (counts.isNotEmpty()) Store.setEpisodes(t.id, counts)
    }
}

/**
 * A show in progress (0.76): where you are, a big "+1 episode" (rolling into the next season, 0.80), season and
 * episode to set by hand, Finished (0.80: opens the log for the whole show, prefilled, no longer watching; one season
 * can still be picked there) and Stop watching (off the shelf; nothing is lost). A page, not a sheet.
 */
@Composable
fun ProgressPage(watchId: String) {
    val nav = LocalNav.current
    val w = Store.watch(watchId)
    val t = w?.let { Store.title(it.titleId) }
    if (w == null || t == null || !w.watching) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    LaunchedEffect(t.id) { Shows.ensureEpisodes(t) }
    val scheme = MaterialTheme.colorScheme
    val p = Shows.progress(w)
    val count = Shows.episodesIn(t, p.season)
    fun set(np: Shows.Progress) {
        val s = np.season.coerceAtLeast(1).let { s -> lastSeason(t)?.let { s.coerceAtMost(it) } ?: s }
        val e = np.episode?.coerceAtLeast(1)
        Store.saveWatch(w.copy(progressSeason = s, progressEpisode = e, seasons = listOf(s), whole = false))
    }
    Page(t.name, onBack = { nav.back() }, serif = true, small = true) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Poster(t, 88.dp, corner = 12.dp, showName = false)
                Spacer(Modifier.width(20.dp))
                Column {
                    Text("Season ${p.season}", style = MaterialTheme.typography.headlineSmall.copy(fontFamily = QuoteFont))
                    Text(
                        listOfNotNull(p.episode?.let { "Episode $it" + (count?.let { n -> " of $n" } ?: "") }, if (p.episode == null) "Episode not set" else null).joinToString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    if (w.dated) Text("Since " + Fmt.day(w.date), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                }
            }
            val finish = { set(p); nav.replace(Route.Log(t.id, w.id, finish = true)) }
            if (Shows.done(t, p)) {
                Button(onClick = finish, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                    Icon(Icons.Rounded.Check, null)
                    Spacer(Modifier.width(10.dp))
                    Text("Finished", style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Button(onClick = { set(Shows.bump(t, p)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                    Icon(Icons.Rounded.Add, null)
                    Spacer(Modifier.width(10.dp))
                    Text("1 episode", style = MaterialTheme.typography.titleMedium)
                }
            }
            Group {
                item { Stepper("Season", p.season, min = 1, max = lastSeason(t)) { set(Shows.Progress(it, 1)) } }
                item { Stepper("Episode", p.episode ?: 0, min = 1, max = count) { set(p.copy(episode = it)) } }
            }
            if (!Shows.done(t, p)) {
                FilledTonalButton(onClick = finish, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Finished") }
            }
            TextButton(
                onClick = {
                    val before = w
                    Store.saveWatch(w.copy(stoppedAt = System.currentTimeMillis()))
                    nav.back()
                    nav.undo("Stopped watching ${t.name}") { Store.saveWatch(before.copy(stoppedAt = null)) }
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) { Text("Stop watching", color = scheme.onSurfaceVariant) }
        }
    }
}

/** A row with a name, − value +. */
@Composable
private fun Stepper(label: String, value: Int, min: Int, max: Int?, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange(value - 1) }, enabled = value > min) { Icon(Icons.Rounded.Remove, "Less") }
        if (value <= 0) {
            Text("Not set", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(64.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        } else {
            Text(
                value.toString(),
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                modifier = Modifier.width(44.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        IconButton(onClick = { onChange(value + 1) }, enabled = max == null || value < max) { Icon(Icons.Rounded.Add, "More") }
    }
}

/** The last season you can set: the show's count once it has ended; a running show may have a new one. */
private fun lastSeason(t: Title): Int? = if (t.ongoing) null else t.seasons

/**
 * Out yet? From the release date when there is one ("2026-11-26", "2026-11", "2026"), else the year (0.76: Tonight
 * leaves out what you can't watch yet, films and shows alike).
 */
internal fun Title.isOut(today: LocalDate = LocalDate.now()): Boolean {
    val r = released
    val d = runCatching {
        when (r.length) {
            in 10..Int.MAX_VALUE -> LocalDate.parse(r.take(10))
            7 -> java.time.YearMonth.parse(r).atDay(1)
            4 -> LocalDate.of(r.toInt(), 1, 1)
            else -> null
        }
    }.getOrNull()
    return if (d != null) !d.isAfter(today) else (year == null || year <= today.year)
}
