package dev.savar.rivedi

import androidx.compose.ui.semantics.getOrNull
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.test.assertIsSelected
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Not real tests: renders the main screens to PNG (build/shots) so they can be reviewed in CI without a phone.
 * Run by .github/workflows/screenshots.yml; fetch with scripts/shots.sh.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class Screenshots {
    @get:Rule val compose = createComposeRule()

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val out = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }

    private fun shot(name: String, black: Boolean = false, content: @Composable () -> Unit) {
        ThemePrefs.force(black)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { content() } }
        compose.mainClock.advanceTimeBy(1_000)
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Like [shot], but lets work off the main thread (the share pages draw their cards on IO) finish first. */
    private fun shotSettled(name: String, content: @Composable () -> Unit) {
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { content() } }
        repeat(60) { compose.mainClock.advanceTimeBy(100); Thread.sleep(50) }
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Like [shot], but scrolls the list down a long way, then back up a little, before capturing. */
    private fun shotScrolledBack(name: String, content: @Composable () -> Unit) {
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { content() } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.2f, durationMillis = 400) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().performTouchInput { swipeDown(startY = bottom * 0.45f, endY = bottom * 0.57f, durationMillis = 100) }
        compose.mainClock.advanceTimeBy(1_000)
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** A long watch entry with seven memos (0.51's watch card), light and dark, and scrolled (the top bar). */
    private fun longWatch() {
        Fixtures.seed()
        val w = Store.watch("w1")!!
        Store.saveWatch(
            w.copy(
                thoughts = "Third time and the docking scene still wrecks me. The organ does half the work. People who say the " +
                    "love speech ruins it are watching for the plot, not the film. What stays is Cooper watching the messages, " +
                    "twenty-three years in a minute, and how little the film explains it. The tesseract is the one part I'd cut. " +
                    "Still the best thing to see on the biggest screen you can find.",
                why = "The best film about time I know, and the tesseract still costs it half a point.",
                memos = (1..7).map { Memo("long$it.m4a", 38_000L + it * 7_000, 1_765_300_000_000 + it * 3_600_000L, wave = demoWave(it)) },
            ),
        )
    }

    /** One memo whose words were never in Thoughts: under it, tidied. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun entryTranscript() {
        Fixtures.seed()
        val w = Store.watch("w1")!!
        Store.saveWatch(
            w.copy(
                thoughts = "Short and sure: the docking scene is the film.",
                why = "Docking scene alone earns it.",
                memos = listOf(
                    Memo(
                        "t1.m4a", 52_000L, 1_765_300_000_000, wave = demoWave(1),
                        transcript = "um so the the thing about the organ is uh it does half the work you know and i i didn't notice the first time",
                    ),
                ),
            ),
        )
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startRoute = Route.Entry("w1")) } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("the thing about the organ is it does half the work", substring = true).assertExists()
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(out, "entry_transcript_dark.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Four notes, each with its own words, saved as one text the way 1.1.4 did. */
    private fun fourNotes() {
        Fixtures.seed()
        val said = listOf(
            "I came to the conclusion that Cooper was never going to make it back in time, and the film tells you so early. The whole time we're rooting for him anyway. " +
                "The second time you see the messages you already know the number, and it's still the hardest scene in it. I'd rate it a bit lower than I did, though it's still up there",
            "I watched this one with mom. She was engaged the whole time but she didn't like how it ended",
            "The Hindi dubbing was pretty fine to be honest. We had English subtitles as well, so I could follow the real dialogue",
            "I don't think it's as rewatchable as it once was for me",
        )
        val w = Store.watch("w1")!!
        Store.saveWatch(w.copy(why = "", thoughts = said.joinToString(". "), memos = said.mapIndexed { i, tx -> Memo("four$i.m4a", 38_000L + i * 21_000, 1_765_300_000_000, wave = demoWave(i + 1), transcript = tx) }))
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun entryNotes() { fourNotes(); shot("entry_notes_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w1")) } }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2400dp-xxhdpi")
    fun logNotes() {
        fourNotes()
        shot("log_notes_dark") { WithNav { LogScreen(Fixtures.interstellar.id, "w1") } }
        // Correcting a word in one note changes that note only.
        compose.onNodeWithText("I watched this one with mom", substring = true).performTextReplacement("I watched this one with my mom.")
        settle()
        compose.onNodeWithText("I watched this one with my mom.").assertExists()
        compose.onNodeWithText("The Hindi dubbing", substring = true).assertExists()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2400dp-xxhdpi")
    fun titleLongWatch() { longWatch(); shot("title_long_dark") { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.interstellar.id)) } }

    /** The entry page (1.1.0): the day, the film in one line, your words. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun entryPage() { longWatch(); shot("entry_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w1")) } }

    /** Long words are cut short on the entry page; More opens them in place. */
    @Test fun entryPageMore() {
        longWatch(); shot("entry_phone_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w1")) }
        tapText("More"); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        compose.onNodeWithText("Less").assertExists()
        capture("entry_more_dark")
    }

    /** A long state of mind is cut like the rest. */
    @Test fun entryPageLongMood() {
        longWatch()
        Store.saveWatch(Store.watch("w1")!!.let { it.copy(scores = it.scores + ("overall" to 74), memos = it.memos.take(2), mood = "Wiped out after a week of placement prep and two rejections in one day, didn't want to talk to anyone, wanted something enormous and loud to sit in front of until I stopped thinking about it. Nearly slept instead.") })
        shot("entry_mood_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w1")) }
        org.junit.Assert.assertEquals(2, compose.onAllNodes(androidx.compose.ui.test.hasText("More")).fetchSemanticsNodes().size)
    }

    /**
     * A tapped tab's icon presses in, makes its own move and comes to rest exactly where it was; nothing lights up behind
     * it. A tap by the bar's edge counts as well.
     */
    @Test fun tabsMove() {
        Fixtures.seed(); shot("tab_rest_dark") { RivediRoot(preview = true) }
        fun frames(n: Int) = repeat(n) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeByFrame() }
        fun bar(name: String): Bitmap { capture(name); val b = android.graphics.BitmapFactory.decodeFile(File(out, "$name.png").path); return Bitmap.createBitmap(b, 0, b.height - 190, b.width, 190) }
        for (t in listOf("Watchlist", "Diary")) {
            val tab = compose.onNode(androidx.compose.ui.test.hasText(t) and androidx.compose.ui.test.isSelectable())
            tab.performTouchInput { down(androidx.compose.ui.geometry.Offset(4f, 4f)); up() }
            frames(90)
            tab.assertIsSelected()
            val rest = bar("tab_${t}_rest")
            tab.performTouchInput { down(center) }; frames(8)
            org.junit.Assert.assertFalse("$t presses in", bar("tab_${t}_down").sameAs(rest))
            tab.performTouchInput { up() }; frames(4); bar("tab_${t}_4"); frames(4)
            org.junit.Assert.assertFalse("$t moves", bar("tab_${t}_8").sameAs(rest))
            frames(6); bar("tab_${t}_14"); frames(80)
            org.junit.Assert.assertTrue("$t comes to rest", bar("tab_${t}_end").sameAs(rest))
        }
        done()
    }

    /** A tab's name thickens without its letters moving: each stays within a third of a dp of its place, all the way. */
    @Test fun tabNamesStayPut() {
        Fixtures.seed(); shot("tab_rest_dark") { RivediRoot(preview = true) }
        val px = compose.density.density
        fun letters(name: String): List<Float> {
            val n = compose.onNode(androidx.compose.ui.test.hasText(name) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isSelectable()), useUnmergedTree = true).fetchSemanticsNode()
            val got = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            n.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(got)
            return name.indices.map { (n.positionInRoot.x + got[0].getBoundingBox(it).center.x) / px }
        }
        val names = Tab.entries.map { it.label }
        val seen = names.associateWith { mutableListOf(letters(it)) }
        for (t in listOf("Watchlist", "Diary")) {
            compose.onNode(androidx.compose.ui.test.hasText(t) and androidx.compose.ui.test.isSelectable()).performTouchInput { down(center); up() }
            repeat(40) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeByFrame()
                names.forEach { n -> seen.getValue(n).add(letters(n)) }
            }
        }
        val moved = seen.mapValues { (_, at) -> at[0].indices.maxOf { i -> at.maxOf { it[i] } - at.minOf { it[i] } } }
        println("tab letters moved, dp: $moved")
        org.junit.Assert.assertTrue("moved, in dp: $moved", moved.values.all { it < 0.34f })
        done()
    }

    /** Nothing on an entry moves up or down as it opens: More is there from the first frame, not added after it. */
    @Test fun entryPageStaysStill() {
        longWatch()
        val w = Store.watch("w1")!!
        shot("entry_still_diary") { RivediRoot(preview = true) }
        fun apply() = androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        for (memos in listOf(7, 2)) {
            Store.saveWatch(w.copy(why = "Why first. " + w.thoughts, thoughts = "Then this. " + w.thoughts, mood = "Wiped out", memos = w.memos.take(memos)))
            nav().open(Route.Entry("w1")); apply()
            val seen = (0..40).mapNotNull {
                compose.mainClock.advanceTimeByFrame()
                listOf("Why first.", "Then this.", "Wiped out").map { t -> compose.onAllNodes(androidx.compose.ui.test.hasText(t, substring = true)).fetchSemanticsNodes().lastOrNull()?.positionInRoot?.y }.takeIf { null !in it }
            }
            org.junit.Assert.assertTrue("seen ${seen.size} frames", seen.size > 20)
            org.junit.Assert.assertEquals("with $memos voice notes: ${seen.distinct()}", 1, seen.distinct().size)
            nav().back(); apply(); compose.mainClock.advanceTimeBy(1_000)
        }
        done()
    }

    @Test fun entryPageScrolled() { longWatch(); shotScrolledBack("entry_scrolled_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w1")) } }

    @Test fun entryPageBare() { Fixtures.seed(); shot("entry_bare_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w0")) } }

    /** Only a score: it asks, and Write opens the log on Thoughts. */
    @Test fun entryPageScoreOnly() {
        Fixtures.seed(); Store.saveWatch(Store.watch("w0")!!.copy(scores = mapOf("overall" to 72)))
        shot("entry_score_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w0")) }
        tapText("Write"); compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        org.junit.Assert.assertTrue(nav().openKey.startsWith("Log"))
        compose.onNode(androidx.compose.ui.test.isFocused() and androidx.compose.ui.test.hasSetTextAction()).assertExists()
        capture("entry_write_dark")
    }

    @Test fun titleScrolled() { longWatch(); shotScrolledBack("title_scrolled_dark") { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.interstellar.id)) } }

    /** The search bar back after scrolling up (0.43: its padding under the collapsed bar). */
    @Test fun bigDiaryScrolledBack() { big(); shotScrolledBack("big_diary_scrolled_back_dark") { RivediRoot(preview = true) }; done() }

    @Test fun bigWatchlistScrolledBack() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shotScrolledBack("big_watchlist_scrolled_back_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }; done()
    }

    /** A page on its own, with navigation wired to nothing. */
    @Composable
    private fun WithNav(content: @Composable () -> Unit) {
        val scope = rememberCoroutineScope()
        val nav = remember { Nav(mutableStateListOf(), SnackbarHostState(), scope) }
        CompositionLocalProvider(LocalNav provides nav) { content() }
    }

    /** The sheets that became pages (0.81). */
    @Test fun searchPage() { Fixtures.seed(); shot("page_search_dark") { WithNav { SearchPage(SearchFor.LOG, {}, {}) } } }

    /** Logging from your watchlist (1.0.7): it's there before you type, and narrows with the words. */
    @Test fun searchPageWatchlist() { big(); shot("page_search_watchlist_dark") { WithNav { SearchPage(SearchFor.LOG, {}, {}) } }; done() }

    @Test fun searchPageTyped() {
        big()
        shot("page_search_typed_dark") { WithNav { SearchPage(SearchFor.LOG, {}, {}) } }
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("god")
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("The Godfather").assertExists()
        capture("page_search_typed_dark")
        done()
    }

    /** The date page's Year (1.0.7): the calendar's grid of years, not a list of radio buttons. */
    @Test fun whenPageYear() { Fixtures.seed(); shot("page_when_year_dark") { WithNav { WhenPage(Fixtures.watchInterstellar.copy(precision = Precision.YEAR), {}, { _, _ -> }) } } }

    @Test fun storyPage() {
        Fixtures.seed(); Images.fake = { url -> if (url.isBlank()) null else fakePoster(url) }
        shotSettled("page_story_dark") { WithNav { StoryPage(Fixtures.interstellar.copy(poster = "https://example/i"), Fixtures.watchInterstellar, {}) } }
        Images.fake = null
    }

    @Test fun invitePage() {
        Fixtures.seed(); Images.fake = { url -> if (url.isBlank()) null else fakePoster(url) }
        shotSettled("page_invite_dark") { WithNav { InvitePage(Fixtures.interstellar.copy(poster = "https://example/i"), {}) } }
        Images.fake = null
    }

    @Test fun whenPage() { Fixtures.seed(); shot("page_when_dark") { WithNav { WhenPage(Fixtures.watchInterstellar, {}, { _, _ -> }) } } }

    @Test fun diaryDark() { Fixtures.seed(); DiaryPrefs.reset(); shot("diary_dark") { RivediRoot(preview = true) } }

    // The browsing screens with a lived-in journal (45 to watch, two years of diary) and stand-in posters.
    private val posters = HashMap<String, Bitmap>()
    private fun big() {
        Fixtures.seedBig()
        Images.fake = { url -> posters.getOrPut(url) { fakePoster(url) } }
        DiaryPrefs.reset(); SpotPrefs.reset()
        WatchlistPrefs.reset()
        ctx.getSharedPreferences("folds", Context.MODE_PRIVATE).edit().clear().commit()
        // By day, so no screen has the Tonight question on it unless a test sets the evening.
        TonightAsk.now = { java.time.LocalDate.now().atTime(12, 0) }
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit().remove("tonight_asked").commit()
    }
    private fun done() { Images.fake = null; DiaryPrefs.reset(); Imdb.ratings.clear(); LinesPrefs.query = ""; LinesPrefs.view = 0 }
    private fun nav() = lastNav!!

    @Test fun bigDiary() { big(); shot("big_diary_dark") { RivediRoot(preview = true) }; done() }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2400dp-xxhdpi")
    fun bigDiaryTall() { big(); shot("big_diary_tall_dark", black = true) { RivediRoot(preview = true) }; done() }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun bigDiaryCompact() { big(); DiaryPrefs.set(ctx, DiarySort.DATE); shot("big_diary_list_dark") { RivediRoot(preview = true) }; done() }

    /** The top of the Diary with the card slot and Watching (0.79): even gaps from the search bar down. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1200dp-xxhdpi")
    fun bigDiaryCardCompact() {
        big(); pending(); DiaryPrefs.set(ctx, DiarySort.DATE)
        shot("big_diary_card_list_dark") { RivediRoot(preview = true) }; done()
    }

    /**
     * The List view (0.82) through a busy month (10+ entries, some unrated, a show in full and one season of another),
     * a sparse one, and watches with no date, beside the Watchlist's List.
     */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h3200dp-xxhdpi")
    fun bigDiaryListBusy() {
        big(); DiaryPrefs.set(ctx, DiarySort.DATE); busy()
        shot("big_diary_list_busy_dark") { RivediRoot(preview = true) }; done()
    }

    /** A busy month: 9 films (some with your words, some unrated), a show in full, one season of another, two undated. */
    private fun busy() {
        val today = java.time.LocalDate.now()
        val films = Store.titles.values.filter { it.kind == Kind.MOVIE && !it.deleted }.take(9)
        val shows = Store.titles.values.filter { it.kind == Kind.TV && !it.deleted }.take(2)
        val h = Store.settings.headline?.id ?: "overall"
        films.forEachIndexed { i, t ->
            val day = today.withDayOfMonth(1).plusDays((i % 9).toLong()).coerceAtMost(today).toEpochDay()
            // Some with your words (0.88's second line), some without.
            val why = listOf("Patient, then it pays off in the last twenty minutes.", "", "Too long by half, but that ending.", "")[i % 4]
            val thoughts = if (i == 5) "um so the score, you know, the score carried it\nand the rest" else ""
            Store.saveWatch(Watch(id = "busy$i", titleId = t.id, day = day, why = why, thoughts = thoughts, scores = if (i % 3 == 2) emptyMap() else mapOf(h to 60 + i * 4)))
        }
        shows.getOrNull(0)?.let { Store.saveWatch(Watch(id = "busyS0", titleId = it.id, day = today.toEpochDay(), whole = true, scores = mapOf(h to 100))) }
        shows.getOrNull(1)?.let { Store.saveWatch(Watch(id = "busyS1", titleId = it.id, day = today.toEpochDay(), seasons = listOf(1), scores = mapOf(h to 85))) }
        films.take(2).forEachIndexed { i, t -> Store.saveWatch(Watch(id = "undated$i", titleId = t.id, day = 0, precision = Precision.UNKNOWN)) }
    }

    /** A film finished two days ago without a score, for the card slot. */
    private fun pending() {
        val t = Store.titles.values.first { it.kind == Kind.MOVIE && !it.deleted }
        Store.saveWatch(Watch(id = "pending", titleId = t.id, day = java.time.LocalDate.now().minusDays(2).toEpochDay()))
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2600dp-xxhdpi")
    fun bigDiaryCompactRating() { big(); DiaryPrefs.set(ctx, DiarySort.RATING); shot("big_diary_list_rating_dark") { RivediRoot(preview = true) }; done() }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1600dp-xxhdpi")
    fun bigExplore() {
        big(); ExplorePrefs.reset()
        shot("big_explore_dark") { RivediRoot(preview = true, startRoute = Route.Tonight) }
        done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1600dp-xxhdpi")
    fun bigExplorePicked() {
        big(); ExplorePrefs.reset()
        ExplorePrefs.genres = setOf("Crime", "Sci-fi"); ExplorePrefs.time = TimeFit.TWO_TO_3H
        shot("big_explore_picked_dark", black = true) { RivediRoot(preview = true, startRoute = Route.Tonight) }
        ExplorePrefs.reset(); done()
    }

    /** Back from a title, Tonight is as you left it: the same poster in the spotlight (1.1.0, the owner). */
    @Test
    fun tonightKeepsItsPlace() {
        big(); ExplorePrefs.reset()
        ThemePrefs.force(false)
        compose.setContent { RivediTheme { RivediRoot(preview = true, startRoute = Route.Tonight) } }
        compose.waitForIdle()
        val all = explore(pooled(library(Store.titles.values, Store.diary(), Store.settings.headline?.id), Pool.UNSEEN), emptySet(), TimeFit.ANY, "", Kind.MOVIE).map { it.title }
        compose.onNodeWithText("Shuffle").performTouchInput { click() }
        compose.waitForIdle()
        fun shown() = all.filter { t -> compose.onAllNodes(androidx.compose.ui.test.hasText(t.name)).fetchSemanticsNodes().isNotEmpty() }.map { it.name }
        val landed = shown()
        org.junit.Assert.assertEquals("one name under the stage", 1, landed.size)
        val id = all.first { it.name == landed[0] }.id
        compose.runOnIdle { nav().open(Route.TitlePage(id)) }
        compose.waitForIdle()
        // Its page brings its details up to date, as on the phone.
        compose.runOnIdle { Store.putTitle(Store.title(id)!!.copy(detailsAt = 5L)) }
        compose.waitForIdle()
        compose.runOnIdle { nav().back() }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(landed, shown())
        // Off the watchlist meanwhile: the one after it, not the start of the list again.
        val after = all[(all.indexOfFirst { it.name == landed[0] } + 1).let { if (it == all.size) it - 2 else it }].name
        compose.runOnIdle { nav().open(Route.TitlePage(id)) }
        compose.waitForIdle()
        compose.runOnIdle { Store.setWatchlist(id, false) }
        compose.waitForIdle()
        compose.runOnIdle { nav().back() }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(listOf(after), shown())
        // Other choices start at their own first title.
        compose.runOnIdle { ExplorePrefs.time = TimeFit.UNDER_2H }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(listOf(all.first { it.id != id && TimeFit.UNDER_2H.fits(it.runtime) }.name), shown())
        ExplorePrefs.reset(); done()
    }

    /** A swipe on the name turns the stage by one title, however long the swipe; a short nudge settles back. */
    @Test
    fun tonightNameSwipe() {
        big(); ExplorePrefs.reset()
        ThemePrefs.force(false)
        compose.setContent { RivediTheme { RivediRoot(preview = true, startRoute = Route.Tonight) } }
        compose.waitForIdle()
        val names = explore(pooled(library(Store.titles.values, Store.diary(), Store.settings.headline?.id), Pool.UNSEEN), emptySet(), TimeFit.ANY, "", Kind.MOVIE).map { it.title.name }
        fun turn(on: String, by: Float) {
            compose.onNodeWithText(on).performTouchInput { swipe(center, center.copy(x = center.x + by * d()), 300) }
            compose.waitForIdle()
        }
        turn(names[0], -190f); compose.onNodeWithText(names[1]).assertExists()
        turn(names[1], -40f); compose.onNodeWithText(names[2]).assertExists()
        turn(names[2], 190f); compose.onNodeWithText(names[1]).assertExists()
        turn(names[1], 8f); compose.onNodeWithText(names[1]).assertExists()
        capture("tonight_after_swipes_dark")
        // Part-way down: the light goes with the stage and the page stays plain.
        compose.onRoot().performTouchInput { swipeUp(startY = 800f * d(), endY = 650f * d(), durationMillis = 400) }
        compose.waitForIdle(); capture("tonight_scrolled_dark")
        compose.onRoot().performTouchInput { swipeDown(startY = 500f * d(), endY = 850f * d(), durationMillis = 400) }
        compose.waitForIdle()
        // The menu, as in the search bar.
        compose.onNode(androidx.compose.ui.test.hasContentDescription("What to pick from", substring = true)).performTouchInput { click() }
        compose.waitForIdle()
        capture("tonight_menu_dark")
        compose.onNodeWithText("Under 2h").performTouchInput { click() }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(TimeFit.UNDER_2H, ExplorePrefs.time)
        // Films or shows is there too, as in the Watchlist.
        compose.onNode(androidx.compose.ui.test.hasContentDescription("What to pick from", substring = true)).performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithText("Shows").performTouchInput { click() }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(Kind.TV, ExplorePrefs.kind)
        ExplorePrefs.reset(); done()
    }

    /** Tonight with Shows (0.76): what you're watching first, at its next episode, then unstarted shows. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigTonightShows() {
        big(); ExplorePrefs.reset(); ExplorePrefs.kind = Kind.TV
        shot("big_tonight_shows_dark") { RivediRoot(preview = true, startRoute = Route.Tonight) }
        ExplorePrefs.reset(); done()
    }

    /** The Watchlist showing only shows (0.76). */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigWatchlistShows() {
        big(); WatchlistPrefs.segment = Kind.TV; WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("big_watchlist_shows_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        WatchlistPrefs.segment = Kind.MOVIE; done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigWatchlistFilms() {
        big(); WatchlistPrefs.segment = Kind.MOVIE; WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("big_watchlist_films_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        done()
    }

    /** Settings → Bin (0.94.39–41): a watch, a title with its watches, and a watchlist removal. */
    @Test
    fun binPage() {
        big()
        val w = Store.diary().first { !it.watching }
        Store.binWatches(listOf(w.id))
        Store.diary().map { it.titleId }.distinct().firstOrNull { it != w.titleId }?.let { Store.binTitle(it) }
        Store.watchlist().firstOrNull()?.let { Store.unlist(listOf(it.id)) }
        shot("bin_dark") { RivediRoot(preview = true, startRoute = Route.BinPage) }
        Store.emptyBin(); done()
    }

    // ---------- 0.94.37: selecting several at once ----------

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigDiarySelecting() {
        big(); DiaryPrefs.set(ctx, DiarySort.DATE)
        Select.start(SELECT_DIARY)
        Store.diary().filter { !it.watching }.sortedByDescending { it.day }.let { it.take(3) + it[4] + it[6] + it[7] }.forEach { Select.toggle("d:" + it.id) }
        shot("big_diary_selecting_dark") { RivediRoot(preview = true) }
        Select.end(); done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigWatchlistSelectingPosters() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        Select.start(SELECT_WATCHLIST)
        Store.watchlist().filter { it.kind == Kind.MOVIE }.take(2).forEach { Select.toggle("t:" + it.id) }
        shot("big_watchlist_selecting_posters_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        Select.end(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); done()
    }

    // ---------- 1.1.0: Films or Shows, chosen in the search bar ----------

    private fun watchlistRoot() {
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun capture(name: String) =
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    private fun d() = ctx.resources.displayMetrics.density
    /** Opens the search bar's menu and taps Films or Shows in it. */
    private fun choose(kind: String) {
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Sort, ", substring = true)).performTouchInput { click() }
        settle()
        val nodes = compose.onAllNodes(androidx.compose.ui.test.hasText(kind) and androidx.compose.ui.test.hasClickAction())
        nodes[nodes.fetchSemanticsNodes().lastIndex].performTouchInput { click() }
        settle()
    }

    /** With the clock stopped, a change only reaches the screen once waited for. */
    private fun settle() {
        repeat(4) {
            compose.runOnIdle { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeBy(300)
        }
        compose.waitForIdle()
    }

    /** The header at the top, collapsed, and back mid-list over the posters. */
    @Test
    fun watchlistHeader() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        watchlistRoot()
        compose.mainClock.advanceTimeBy(6_000)
        capture("watchlist_all_gallery_dark")
        compose.onRoot().performTouchInput { swipeUp(startY = 800f * d(), endY = 150f * d(), durationMillis = 400) }
        compose.mainClock.advanceTimeBy(2_000)
        capture("watchlist_all_collapsed_dark")
        compose.onRoot().performTouchInput { swipeDown(startY = 300f * d(), endY = 420f * d(), durationMillis = 80) }
        compose.mainClock.advanceTimeBy(2_000)
        capture("watchlist_all_midlist_dark")
        done()
    }

    /** Films first, with a dot on the menu until it's opened; Shows opens the shows, at the top, and is remembered. */
    @Test
    fun watchlistFilter() {
        big(); WatchlistPrefs.reset(hint = true)
        ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).edit().remove("menu_seen").commit()
        watchlistRoot()
        capture("watchlist_films_hint_dark")
        fun there(s: String) = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(s)).fetchSemanticsNodes().isNotEmpty()
        org.junit.Assert.assertTrue("films only", there("Seven Samurai") && !there("The Pit"))
        choose("Shows")
        org.junit.Assert.assertFalse("the dot is gone", WatchlistPrefs.hint)
        org.junit.Assert.assertEquals(Kind.TV, WatchlistPrefs.segment)
        org.junit.Assert.assertEquals("TV", ctx.getSharedPreferences("watchlist", Context.MODE_PRIVATE).getString("show", null))
        compose.mainClock.advanceTimeBy(1_000)
        capture("watchlist_filter_shows_dark")
        org.junit.Assert.assertTrue("shows only", there("The Pit") && !there("Seven Samurai"))
        choose("Films")
        org.junit.Assert.assertTrue("films again", there("Seven Samurai") && !there("The Pit"))
        done()
    }

    /** Once an evening Tonight asks, then shrinks to its icon, by itself or when you scroll; what it asked is what it opens. */
    @Test
    fun tonightAsks() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        // The Tuesday after "today": Andor, moved on today, is on the go.
        val tuesday = java.time.LocalDate.now().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.TUESDAY))
        TonightAsk.now = { tuesday.atTime(20, 0) }
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        fun strip(from: Int, to: Int, step: Int): List<Pair<String, Bitmap>> = (from..to step step).map { at ->
            compose.mainClock.advanceTimeBy(step.toLong())
            val b = compose.onRoot().captureToImage().asAndroidBitmap()
            "$at" to Bitmap.createBitmap(b, 0, 0, b.width, (190 * d()).toInt())
        }
        compose.mainClock.advanceTimeBy(600)
        sheet("tonight_ask_frames", strip(48, 1_104, 48))
        fun width() = compose.onNode(androidx.compose.ui.test.hasContentDescription("Tonight")).fetchSemanticsNode().boundsInRoot.width / d()
        org.junit.Assert.assertTrue("it asks", width() > 150f)
        compose.onNodeWithText("More of Andor?").assertExists()
        capture("watchlist_tonight_asking_dark")
        compose.mainClock.advanceTimeBy(3_500)
        sheet("tonight_fold_frames", strip(48, 768, 48))
        compose.mainClock.advanceTimeBy(2_000)
        org.junit.Assert.assertTrue("only the icon is left", width() < 50f)
        fun tab(name: String) { tapTab(name); settle(); settle() }
        tab("Diary"); tab("Watchlist")
        org.junit.Assert.assertTrue("once an evening", width() < 50f)
        // The next evening, late: a scroll puts it away at once.
        TonightAsk.now = { tuesday.plusDays(1).atTime(22, 30) }
        tab("Diary"); tab("Watchlist")
        org.junit.Assert.assertTrue("it asks again", width() > 150f)
        compose.onRoot().performTouchInput { swipeUp(startY = 700f * d(), endY = 500f * d(), durationMillis = 200) }
        compose.mainClock.advanceTimeBy(900)
        org.junit.Assert.assertTrue("a scroll puts it away", width() < 50f)
        // Tapped while it asks, Tonight opens on what it asked: shows.
        TonightAsk.now = { tuesday.plusDays(2).atTime(19, 0) }
        tab("Diary"); tab("Watchlist")
        org.junit.Assert.assertTrue("scrolled, the search bar is beside it, so it waits", width() < 50f)
        tab("Watchlist") // to the top
        tab("Diary"); tab("Watchlist")
        compose.onNodeWithText("More of Andor?").performTouchInput { click() }
        settle()
        org.junit.Assert.assertEquals(Kind.TV, ExplorePrefs.kind)
        ExplorePrefs.opened(Kind.MOVIE)
        done()
    }

    /**
     * 0.95.19: pinch to zoom on the poster viewer (the title page's poster, tapped). A small poster (264 × 396 px, like
     * a Wikipedia one-sheet), frames at 60 fps (16 ms apart) of two fingers spreading above its centre, then one finger
     * panning the zoomed poster towards its top left corner, then a tap that closes it. A one-finger drag at 1× first
     * leaves it where it is (and closes it on lifting, as before 0.95.19; the test's viewer stays open regardless).
     */
    @Test
    fun posterViewerZoomFrames() {
        Fixtures.seed()
        Images.fake = { url -> if (url.isBlank()) null else Bitmap.createScaledBitmap(fakePoster(url), 264, 396, true) }
        var closed = false
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        var opened by androidx.compose.runtime.mutableIntStateOf(0)
        compose.setContent {
            RivediTheme {
                // It fades out before it closes (1.0.8), so the test opens another for the next step.
                androidx.compose.runtime.key(opened) { PosterViewer(Fixtures.interstellar.copy(poster = "https://example/small")) { closed = true; opened++ } }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        val dialog = compose.onNode(androidx.compose.ui.test.isDialog())
        fun grab() = dialog.captureToImage().asAndroidBitmap()
        fun save(name: String) = File(out, "$name.png").outputStream().use { grab().compress(Bitmap.CompressFormat.PNG, 100, it) }
        save("poster_viewer_dark")
        val d = ctx.resources.displayMetrics.density
        // One finger at 1×: nothing moves; lifting it closes the viewer, as a drag on it always has.
        val drag = mutableListOf<Pair<String, Bitmap>>()
        drag += "0" to grab()
        dialog.performTouchInput { down(center) }
        compose.mainClock.advanceTimeByFrame()
        for (k in 1..8) {
            dialog.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(-20f * d, -20f * d), delayMillis = 16) }
            compose.mainClock.advanceTimeByFrame()
            if (k % 4 == 0) drag += "${k * 16}" to grab()
        }
        dialog.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1_500)
        drag += "up" to grab()
        sheet("poster_viewer_drag_at_1x_frames", drag)
        org.junit.Assert.assertTrue("a drag at 1x still closes the viewer, as before", closed)
        closed = false
        // Two fingers spreading, 110 dp above the poster's centre.
        val pinch = mutableListOf<Pair<String, Bitmap>>()
        pinch += "0" to grab()
        val at = androidx.compose.ui.geometry.Offset(0f, -110f * d)
        dialog.performTouchInput {
            down(0, center + at + androidx.compose.ui.geometry.Offset(-30f * d, 0f))
            down(1, center + at + androidx.compose.ui.geometry.Offset(30f * d, 0f))
        }
        compose.mainClock.advanceTimeByFrame()
        for (k in 1..18) {
            dialog.performTouchInput {
                updatePointerBy(0, androidx.compose.ui.geometry.Offset(-8f * d, -4f * d))
                updatePointerBy(1, androidx.compose.ui.geometry.Offset(8f * d, 4f * d))
                move(16)
            }
            compose.mainClock.advanceTimeByFrame()
            if (k % 3 == 0) pinch += "${k * 16}" to grab()
        }
        dialog.performTouchInput { up(0); up(1) }
        compose.mainClock.advanceTimeBy(500)
        pinch += "up" to grab()
        sheet("poster_viewer_pinch_frames", pinch)
        save("poster_viewer_zoomed_dark")
        org.junit.Assert.assertFalse("a pinch must not close the viewer", closed)
        // One finger pans the zoomed poster; it stops at its own corner.
        val panned = mutableListOf<Pair<String, Bitmap>>()
        panned += "0" to grab()
        dialog.performTouchInput { down(center) }
        compose.mainClock.advanceTimeByFrame()
        for (k in 1..24) {
            dialog.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(30f * d, 30f * d), delayMillis = 16) }
            compose.mainClock.advanceTimeByFrame()
            if (k % 4 == 0) panned += "${k * 16}" to grab()
        }
        dialog.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(500)
        panned += "up" to grab()
        sheet("poster_viewer_pan_frames", panned)
        save("poster_viewer_panned_dark")
        org.junit.Assert.assertFalse("a pan must not close the viewer", closed)
        // A tap still closes it, zoomed.
        dialog.performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(1_000)
        org.junit.Assert.assertTrue("a tap closes the viewer", closed)
        done()
    }

    /** Frames side by side, a third of their size, each labelled. */
    private fun sheet(name: String, frames: List<Pair<String, Bitmap>>) {
        val w = frames.first().second.width / 3
        val h = frames.first().second.height / 3
        val gap = 12
        val head = 54
        val out = Bitmap.createBitmap(frames.size * (w + gap) + gap, h + head + gap, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawColor(android.graphics.Color.rgb(60, 60, 60))
        val text = android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 34f; isAntiAlias = true }
        frames.forEachIndexed { k, (t, b) ->
            val x = gap + k * (w + gap)
            c.drawText(t, x.toFloat(), 40f, text)
            c.drawBitmap(Bitmap.createScaledBitmap(b, w, h, true), x.toFloat(), head.toFloat(), null)
        }
        File(this.out, "$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Searching the films for a show says it's among the shows, and goes there with the words kept. */
    @Test
    fun watchlistSearchElsewhere() {
        big(); WatchlistPrefs.query = "Mourinho"
        watchlistRoot()
        capture("watchlist_search_elsewhere_dark")
        tapText("1 in Shows  ›"); settle()
        org.junit.Assert.assertEquals(Kind.TV, WatchlistPrefs.segment)
        org.junit.Assert.assertEquals("Mourinho", WatchlistPrefs.query)
        compose.onNodeWithText("1 of", substring = true).assertExists()
        WatchlistPrefs.reset(); done()
    }

    /** A show in progress (0.76): +1 episode, season and episode, Finished season, Stop watching. */
    @Test fun progressPage() {
        big()
        val w = Store.shelf().first()
        Store.setEpisodes(w.titleId, listOf(12, 12))
        shot("progress_dark") { RivediRoot(preview = true, startRoute = Route.Progress(w.id)) }
        done()
    }

    /** Tonight with seen titles (0.47): by your score, coral badges, "Seen · 9.4 · last watched …", Log a rewatch. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigTonightSeen() {
        big(); ExplorePrefs.reset(); ExplorePrefs.pool = Pool.SEEN; ExplorePrefs.time = TimeFit.UNDER_2H
        shot("big_tonight_seen_dark") { RivediRoot(preview = true, startRoute = Route.Tonight) }
        ExplorePrefs.reset(); done()
    }

    /** Both, in the light coral scheme: seen titles by score first, then unseen. */

    /**
     * Rewind (0.94.51): the period line, your year so far, on this day (a watch two years ago today, with a memo), a
     * line you kept, then your taste and how you watch.
     */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun bigRewind() {
        rewindSeed()
        shot("big_rewind_dark") { RivediRoot(preview = true, startRoute = Route.RewindPage) }
        done()
    }

    /** The whole of Rewind in one tall shot: the taste card, its tiles, how you watch, your rhythm, watchlist and voice. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h4400dp-xxhdpi")
    fun bigRewindWhole() {
        rewindSeed()
        shot("big_rewind_whole_dark") { RivediRoot(preview = true, startRoute = Route.RewindPage) }
        done()
    }

    /** A narrow phone with large text: every answer still on one line. */
    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h4600dp-xxhdpi")
    fun rewindLargeText() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        rewindSeed()
        shot("rewind_large_text_dark") { RivediRoot(preview = true, startRoute = Route.RewindPage) }
        org.robolectric.RuntimeEnvironment.setFontScale(1f); done()
    }

    /** An entry with the line kept that day, under what you said about it. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1000dp-xxhdpi")
    fun entryLine() {
        rewindSeed()
        val w = Store.diary().first { it.thoughts.isNotBlank() }
        Store.saveLine(w.titleId, Line(id = "el", text = "A line kept from the film, long enough to wrap onto a second line.", who = "Someone", watchId = w.id))
        shot("entry_line_dark") { RivediRoot(preview = true, startRoute = Route.Entry(w.id)) }
        done()
    }

    /** One film, two or three, held like cards. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h500dp-xxhdpi")
    fun posterFans() {
        big()
        val ground = androidx.compose.ui.graphics.Color(0xFF1B1B1E)
        shot("poster_fans_dark") {
            androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.background(ground).padding(24.dp)) {
                for (n in 1..3) androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(end = 24.dp)) { PosterFan(Fixtures.bigSeen.drop(n).take(n), 40.dp, ground) }
            }
        }
        done()
    }

    /** All time: the years as bars, every section counting everything. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h4400dp-xxhdpi")
    fun bigRewindAllTime() {
        rewindSeed(); InsightPrefs.span = Span.ALL
        shot("big_rewind_alltime_dark") { RivediRoot(preview = true, startRoute = Route.RewindPage) }
        InsightPrefs.span = Span.YEAR; done()
    }

    // Rewind's detail pages (0.94.60): each section opened, with the period line and its groups.
    @Test @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun rewindDetailCrowd() = detailShot("crowd")

    @Test @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun rewindDetailBands() = detailShot("bands")

    @Test @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun rewindDetailGenre() = detailShot("genre")

    @Test @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun rewindDetailDirector() = detailShot("director")

    @Test @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun rewindDetailRuntime() = detailShot("runtime")

    @Test @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun rewindDetailDecade() = detailShot("decade")

    @Test @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun rewindDetailSetups() = detailShot("setups")

    @Test @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun rewindDetailRhythm() = detailShot("rhythm")

    @Test @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun rewindDetailWatchlist() = detailShot("watchlist")

    @Test @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun rewindDetailVoice() = detailShot("voice")

    private fun detailShot(id: String) {
        rewindSeed()
        shot("rewind_detail_${id}_dark") { RivediRoot(preview = true, startRoute = Route.RewindDetail(id)) }
        Imdb.ratings.clear(); done()
    }

    /** Each tab's menu has only what belongs there. */
    @Test fun tabMenus() {
        rewindSeed(); compose.mainClock.autoAdvance = false
        val tab = androidx.compose.runtime.mutableStateOf(Tab.DIARY)
        compose.setContent { RivediTheme { androidx.compose.runtime.key(tab.value) { RivediRoot(preview = true, startTab = tab.value) } } }
        val all = listOf("Select", "Lines you kept", "Add past watches", "Settings")
        val want = mapOf(Tab.DIARY to all, Tab.WATCHLIST to listOf("Select", "Settings"))
        want.forEach { (t, items) ->
            compose.runOnUiThread { tab.value = t }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle()
            val more = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("More"))
            val w = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().first().size.width
            val k = more.fetchSemanticsNodes().indexOfFirst { it.positionInRoot.x in 0f..w.toFloat() }
            more[k].performTouchInput { click() }; settle()
            fun has(s: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(s) and androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isPopup())).fetchSemanticsNodes().isNotEmpty()
            org.junit.Assert.assertEquals("$t", items, all.filter(::has))
        }
        done()
    }

    /** The ⋮ and its menu are the same size in the same place on every screen, whatever is in the menu. */
    @Test fun moreMenusMatch() {
        rewindSeed(); compose.mainClock.autoAdvance = false
        val w = Store.diary().first { Store.titles[it.titleId] != null }
        val at = androidx.compose.runtime.mutableStateOf<Pair<Tab, Route?>>(Tab.DIARY to null)
        compose.setContent { RivediTheme { androidx.compose.runtime.key(at.value) { RivediRoot(preview = true, startTab = at.value.first, startRoute = at.value.second) } } }
        val frames = mutableListOf<Pair<String, Bitmap>>()
        val seen = listOf("Diary" to (Tab.DIARY to null), "Watchlist" to (Tab.WATCHLIST to null), "Title" to (Tab.DIARY to Route.TitlePage(w.titleId)), "Entry" to (Tab.DIARY to Route.Entry(w.id))).map { (name, where) ->
            compose.runOnUiThread { at.value = where }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle()
            val more = compose.onNode(androidx.compose.ui.test.hasContentDescription("More"))
            val button = more.fetchSemanticsNode().boundsInRoot
            more.performTouchInput { click() }; settle()
            // The rows are as wide as the menu.
            val row = compose.onAllNodes(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isPopup())).fetchSemanticsNodes().first()
            capture("more_$name")
            frames += name to android.graphics.BitmapFactory.decodeFile(File(out, "more_$name.png").path)
            Triple(name, button, row.positionOnScreen to row.size)
        }
        sheet("more_menus", frames)
        println("more menus: $seen")
        seen.drop(1).forEach { (name, button, menu) ->
            org.junit.Assert.assertEquals("$name: the button", seen[0].second, button)
            org.junit.Assert.assertEquals("$name: the menu", seen[0].third, menu)
        }
        done()
    }

    /** A bar in a page's chart takes you to its films. */
    @Test fun rewindBarJumps() {
        rewindSeed(); compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startRoute = Route.RewindDetail("genre")) } }
        settle()
        fun bar() = compose.onAllNodes(androidx.compose.ui.test.hasText("Comedy") and androidx.compose.ui.test.hasClickAction())
        bar()[0].performTouchInput { click() }; settle()
        org.junit.Assert.assertEquals("the chart has scrolled away", 0, bar().fetchSemanticsNodes().size)
        compose.onNodeWithText("Comedy").assertExists()
        done()
    }

    /** A detail page as a story card (0.94.60). */
    @Test
    fun detailCards() {
        rewindSeed()
        val input = insightInput(java.time.LocalDate.now().year)
        for (id in listOf("crowd", "genre", "year")) {
            val d = RewindDetails.of(input, id)!!
            val bmp = runBlocking { Story.detailCard(ctx, d, java.time.LocalDate.now().year.toString()) }
            File(out, "detail_card_$id.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        Imdb.ratings.clear(); done()
    }

    private fun rewindSeed() {
        big(); keepLines(); InsightPrefs.span = Span.YEAR
        Store.saveWatch(Watch(id = "twoyears", titleId = Fixtures.bigSeen[3].id, day = java.time.LocalDate.now().minusYears(2).toEpochDay(), scores = mapOf("overall" to 81),
            memos = listOf(Memo("x.m4a", 372_000, 0))))
        // Phase 2 (0.94.55): real watchlist dates, memos and words on this year's watches, and when they were listed.
        val zone = java.time.ZoneId.systemDefault()
        fun ms(daysAgo: Long) = java.time.LocalDate.now().minusDays(daysAgo).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        var n = 0
        var m = 0
        val crowd = listOf("7.6", "7.8", "8.4", "7.3", "6.9", "8.1", "7.0", "8.6", "6.5", "7.4", "7.9", "8.0", "6.8", "7.2")
        Store.seed(Store.titles.values.map { t ->
            when {
                t.watchlistAt != null -> t.copy(watchlistAt = ms(214L - 37L * n++))
                // IMDb ratings for You and the crowd (0.94.60).
                t.kind == Kind.MOVIE -> {
                    val id = t.imdb.ifBlank { "tt9${(1000 + m).toString().padStart(6, '0')}" }
                    Imdb.ratings[id] = crowd[m++ % crowd.size]
                    t.copy(imdb = id)
                }
                // Shows have IMDb ratings too (0.94.77: You and the crowd counts them).
                t.kind == Kind.TV -> {
                    val id = t.imdb.ifBlank { "tt8${(1000 + m).toString().padStart(6, '0')}" }
                    Imdb.ratings[id] = listOf("9.0", "8.6", "8.2")[m++ % 3]
                    t.copy(imdb = id)
                }
                else -> t
            }
        }, Store.watches, Store.settings)
        val year = java.time.LocalDate.now().year
        val mine = Store.diary().filter { !it.watching && it.year == year }.take(5)
        val words = listOf(
            "A haunting score, and such a slow burn. The quiet ending stays with you.",
            "The slow burn of it, the haunting light. Gorgeous.",
            "A haunting ending after a slow burn. The score again.",
            "Gorgeous light, quiet ending.",
            "The score, again, and the light.",
        )
        val lengths = listOf(664_000L, 300_000, 190_000, 95_000, 60_000)
        mine.forEachIndexed { k, w ->
            Store.saveWatch(w.copy(
                thoughts = words[k],
                memos = w.memos + Memo("v$k.ogg", lengths[k], 0, wave = List(48) { 18 + (it * 37 + k * 11) % 82 }),
                listedAt = java.time.LocalDate.ofEpochDay(w.day).minusDays(9L + k * 14).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            ))
        }
    }

    /** Lines' By film view: the poster grid, each film opening its own lines. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1200dp-xxhdpi")
    fun allLines() {
        big(); feedLines(); LinesPrefs.view = 1
        shot("all_lines_dark") { RivediRoot(preview = true, startRoute = Route.AllLines) }
        done()
    }

    /** The Lines feed (0.94.63): two starred lines pinned at the top, then the months, newest first. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2400dp-xxhdpi")
    fun linesFeed() {
        big(); feedLines()
        shot("lines_feed_dark") { RivediRoot(preview = true, startRoute = Route.AllLines) }
        done()
    }

    /** A search across the feed: the words, who said them and the film. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
    fun linesSearch() {
        big(); feedLines(); LinesPrefs.query = "someone"
        shot("lines_search_dark") { RivediRoot(preview = true, startRoute = Route.AllLines) }
        done()
    }

    /** Lines across the last few months (placeholder words, not real quotes), two of them starred. */
    private fun feedLines() {
        keepLines()
        val day = 86_400_000L
        val now = System.currentTimeMillis()
        val words = listOf(
            "A line about looking up, kept the night it was watched.",
            "Short and sharp.",
            "A line someone says on the stairs, long enough to wrap onto a second line.",
            "The pieces are here; someone has to pick them up.",
            "Kept because of how it was said, not what.",
        )
        Fixtures.bigSeen.take(10).forEachIndexed { i, t ->
            val l = Line(
                id = "f$i", text = words[i % words.size], who = if (i % 3 == 2) "" else listOf("Someone", "A stranger", "The narrator")[i % 3],
                createdAt = now - day * (i * 9 + 1), starredAt = if (i == 1 || i == 6) now - i else null,
            )
            Store.saveLine(t.id, l)
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
    fun filmLines() {
        big(); keepLines()
        shot("film_lines_dark") { RivediRoot(preview = true, startRoute = Route.FilmLines(Fixtures.bigSeen[0].id)) }
        done()
    }

    /** A few kept lines across the fixtures' films, three from the first (placeholder words, not real quotes). */
    private fun keepLines() {
        val words = listOf(
            "A short one.",
            "A line kept from the film, long enough to wrap onto a second line of the card.",
            "A much longer line, the kind of speech someone gives near the end, which runs on past two lines in a list so that it has to fold and open again when tapped, and keeps going a little more.",
        )
        Fixtures.bigSeen.take(7).forEachIndexed { i, t ->
            Store.saveLine(t.id, Line(id = "l$i", text = words[i % 3], who = if (i % 2 == 0) "Someone" else "", note = if (i == 1) "The last scene" else "", createdAt = 1_700_000_000_000L + i))
        }
        val first = Fixtures.bigSeen[0]
        Store.saveLine(first.id, Line(id = "m1", text = words[2], who = "Another", note = "The courtroom", createdAt = 1_700_000_000_100L))
        Store.saveLine(first.id, Line(id = "m2", text = words[1], createdAt = 1_700_000_000_200L))
    }

    // ---------- 0.94.47: Keep a line ----------

    /** A new line from the title page: the film card, the empty serif field, who said it from the cast. */
    @Test fun keepLineNew() {
        Fixtures.seed()
        shot("keep_line_new_dark") { RivediRoot(preview = true, startRoute = Route.KeepLine(Fixtures.interstellar.id)) }
    }

    /** Editing a kept line: the words, who, the moment and the watch it goes with. */
    @Test fun keepLineEdit() {
        Fixtures.seed()
        Store.saveLine(Fixtures.interstellar.id, Line(id = "k1", text = "A line kept from the film, long enough to wrap onto a second line.", who = "Someone", note = "The docking scene", watchId = "w1"))
        shot("keep_line_edit_dark") { RivediRoot(preview = true, startRoute = Route.KeepLine(Fixtures.interstellar.id, lineId = "k1")) }
    }

    /** From the app shortcut: the film guessed from what was just logged. */
    @Test fun keepLineQuick() {
        Fixtures.seed()
        shot("keep_line_quick_dark") { RivediRoot(preview = true, startRoute = Route.KeepLine(quick = true)) }
    }

    /** The ending page after a log, with its quiet "Kept a line?" link. */
    @Test fun closingKeepLine() {
        Fixtures.seed()
        shot("closing_keep_line_dark") { RivediRoot(preview = true, startRoute = Route.Closing("w1")) }
    }

    /** The title page's Lines section with a line and "Keep a line" under it. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2600dp-xxhdpi")
    fun titleKeepLine() {
        Fixtures.seed()
        Store.saveLine(Fixtures.interstellar.id, Line(id = "k2", text = "A short one.", who = "Someone"))
        shot("title_keep_line_dark") { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.interstellar.id)) }
    }

    /** Rewind's period, beside its title: back a year, forward to All time, and it stops at both ends. */
    @Test fun rewindPeriod() {
        InsightPrefs.span = Span.YEAR; rewindSeed()
        val year = java.time.LocalDate.now().year.toString()
        shot("rewind_period_dark") { RivediRoot(preview = true, startRoute = Route.RewindPage) }
        fun button(s: String) = compose.onNode(androidx.compose.ui.test.hasContentDescription("Show $s"))
        // The numbers come in late; the page still opens at its top.
        val glance = compose.onNodeWithText("films").fetchSemanticsNode().positionInRoot.y
        org.junit.Assert.assertTrue("the first card is under the title", glance > button("All time").fetchSemanticsNode().boundsInRoot.bottom)
        button("All time").performTouchInput { click() }; settle()
        org.junit.Assert.assertEquals(null, InsightPrefs.year)
        button("All time").assertDoesNotExist()
        capture("rewind_period_all_dark")
        button(year).performTouchInput { click() }; settle()
        val before = (year.toInt() - 1).toString()
        button(before).performTouchInput { click() }; settle()
        org.junit.Assert.assertEquals(year.toInt() - 1, InsightPrefs.year)
        capture("rewind_period_past_dark")
        InsightPrefs.span = Span.YEAR; done()
    }

    @Test fun rewindEmpty() {
        Fixtures.seed(); Store.seed(emptyList(), emptyList())
        shot("rewind_empty_dark") { RivediRoot(preview = true, startRoute = Route.RewindPage) }
    }

    @Test fun calendar() {
        // Narrow on purpose: Material's DatePicker clipped its last column below ~360 dp; this one must not.
        shot("calendar_dark") {
            androidx.compose.material3.Surface(modifier = Modifier.width(340.dp).padding(16.dp)) {
                MonthCalendar(java.time.LocalDate.of(2026, 12, 8), java.time.LocalDate.of(2026, 12, 10)) {}
            }
        }
    }

    @Test fun bigWatchlistMenu() {
        big()
        shot("big_watchlist_menu_dark") {
            WithNav {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer, shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp), modifier = Modifier.padding(24.dp)) {
                    Column(Modifier.padding(vertical = 8.dp)) { WatchlistOptions {} }
                }
            }
        }
        done()
    }

    @Test fun bigDiaryMenu() {
        big()
        // The menu's contents as they sit in the popup (a popup isn't part of the captured root).
        shot("big_diary_menu_dark") {
            WithNav {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.padding(24.dp)) {
                    Column(Modifier.padding(vertical = 8.dp)) { DiaryOptions {} }
                }
            }
        }
        done()
    }

    @Test fun bigDiarySearch() {
        big()
        DiaryPrefs.query = "nolan"
        shot("big_diary_search_dark") { RivediRoot(preview = true) }
        done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun bigWatchlist() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("big_watchlist_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }; done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun bigWatchlistTitles() {
        big(); WatchlistPrefs.set(ctx, ListSort.IMDB)
        shot("big_watchlist_list_top_dark", black = true) { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }; done()
    }

    /** 0.93.1: hiding the card shows a message at the bottom, the Log button risen above it. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h900dp-xxhdpi")
    fun snackbarLift() {
        big(); pending(); DiaryPrefs.set(ctx, DiarySort.DATE)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Hide")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(1_000)
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(out, "snackbar_lift_dark.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        SpotPrefs.reset(); done()
    }

    /** Long-press on a Diary List row (0.93.11): the row lifts and the same window opens. */
    @Test
    fun diaryRowPeek() {
        big(); DiaryPrefs.set(ctx, DiarySort.RATING)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        // Oppenheimer's row, by rating.
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(200f * d, 690f * d)) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNode(androidx.compose.ui.test.hasText("Select")).assertExists()
        // The row stays where it was, and the actions start under its name.
        val story = compose.onNodeWithText("Story").fetchSemanticsNode().boundsInRoot
        val name = compose.onAllNodes(androidx.compose.ui.test.hasText("Succession")).fetchSemanticsNodes().map { it.boundsInRoot }
        org.junit.Assert.assertTrue("in place: $name", name.all { it.top == name[0].top && it.left == name[0].left })
        org.junit.Assert.assertTrue("under the row: $story", story.top >= name[0].bottom && story.top < name[0].bottom + 14 * d)
        // Its touch area starts 15 dp before its word, which is in line with the name at 68.
        org.junit.Assert.assertEquals("in line with the name", 53f, story.left / d, 1f)
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "diary_row_peek_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        DiaryPrefs.set(ctx, DiarySort.DATE); done()
    }

    /** Long-press, Select: that entry is ticked, and a tap ticks more. Long-press on another adds it, keeping the rest. */
    @Test
    fun diaryPeekSelect() {
        big(); DiaryPrefs.set(ctx, DiarySort.DATE)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        settle()
        // Not The Fugitive: the card over the list says it too.
        fun row(name: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(name) and androidx.compose.ui.test.hasClickAction())[0]
        fun hold(name: String) { row(name).performTouchInput { longClick(center) }; settle() }
        hold("Interstellar ↺")
        compose.onNodeWithText("Select").performTouchInput { click() }; settle()
        org.junit.Assert.assertTrue(Select.on(SELECT_DIARY))
        org.junit.Assert.assertEquals("only what was held", 1, Select.keys.size)
        row("Sinners").performTouchInput { click() }; settle()
        org.junit.Assert.assertEquals("a tap ticks another", 2, Select.keys.size)
        capture("diary_peek_select")
        hold("Sinners")
        compose.onNodeWithText("Unselect").performTouchInput { click() }; settle()
        org.junit.Assert.assertEquals("the first is still ticked", 1, Select.keys.size)
        hold("Sinners")
        compose.onNodeWithText("Select").performTouchInput { click() }; settle()
        org.junit.Assert.assertEquals("added to the first", 2, Select.keys.size)
        Select.end(); done()
    }

    /** A show you're watching: where you are under its facts, and "+ Episode" moves you on. */
    @Test
    fun watchingPress() {
        Fixtures.seed(); WatchlistPrefs.choose(ctx, Kind.TV)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        settle()
        val at = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Andor")).fetchSemanticsNodes().first().boundsInRoot
        compose.onRoot().performTouchInput { longClick(at.center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "watching_press_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        compose.onNodeWithText("+ Episode").assertExists()
        WatchlistPrefs.choose(ctx, Kind.MOVIE); done()
    }

    /** The Watchlist's lifted poster: its name and facts, then the words. */
    @Test
    fun watchlistPeek() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(80f * d, 350f * d)) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onNode(androidx.compose.ui.test.hasText("Remove")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "watchlist_peek_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); done()
    }

    @Test fun bigWatchlistGallery() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("big_watchlist_gallery_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); done()
    }

    @Test fun bigWatchlistImdb() {
        big(); Store.watchlist().forEachIndexed { i, t -> Store.putTitle(t.copy(imdb = "tt$i")); if (i % 6 != 5) Imdb.ratings["tt$i"] = listOf("9.0", "8.1", "7.7", "7.2")[i % 4] }
        WatchlistPrefs.set(ctx, ListSort.IMDB)
        shot("big_watchlist_imdb_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); done()
    }

    @Test fun bigWatchlistGrid() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_OLD)
        shot("big_watchlist_posters_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }; done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigTitle() {
        big()
        shot("big_title_dark") { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.bigSeen.first().id)) }
        done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
    fun bigTitleWatchlist() {
        big()
        shot("big_title_watchlist_dark", black = true) { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.bigWatchlist.first { it.onWatchlist }.id)) }
        done()
    }

    /** 0.48's neutral scheme in light: the Watchlist (list, with pins), its posters, both title pages, a rated log. */

    /**
     * The hero (0.89), every kind in its one fixed-height shell: a memory (on this day, and this week with a long name
     * and a memo), a line you kept, a score to give, Still with you?, and Rewind's on-this-day.
     */
    private fun heroes(name: String) {
        Fixtures.seed(); SpotPrefs.reset()
        Images.fake = { url -> if (url.isBlank()) null else fakePoster(url) }
        val today = java.time.LocalDate.now()
        val a = Fixtures.interstellar.copy(poster = "hero-a")
        val b = Fixtures.sinners.copy(poster = "hero-b", name = "Spider-Man: Across the Spider-Verse")
        val c = Fixtures.arcane.copy(poster = "hero-c")
        val d = Fixtures.dunkirk.copy(poster = "hero-d")
        val two = Watch(id = "h1", titleId = a.id, day = today.minusYears(2).toEpochDay(), scores = mapOf("overall" to 94))
        val week = Watch(id = "h2", titleId = b.id, day = today.minusYears(1).minusDays(2).toEpochDay(), scores = mapOf("overall" to 100), memos = listOf(Memo("h.ogg", 42_000, 0)))
        val line = Line(text = "Do not go gentle into that good night. Old age should burn and rave at close of day; rage, rage against the dying of the light.", who = "Professor Brand")
        val spots = listOf(
            Spot.Memory(two, true, today.toEpochDay()) to a,
            Spot.Memory(week, false, today.toEpochDay()) to b,
            Spot.KeptLine(c, line, today.toEpochDay()) to c,
            Spot.Unrated(Watch(id = "h3", titleId = d.id, day = today.minusDays(2).toEpochDay()), 2) to d,
            Spot.StillWithYou(Watch(id = "h4", titleId = a.id, day = today.minusDays(5).toEpochDay()), 5) to a,
        )
        shot(name) {
            WithNav {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        spots.forEach { (s, t) -> SpotCard(s, t) }
                        MemoryHero(d, two.copy(id = "h5", titleId = d.id, scores = mapOf("overall" to 81)), "3 years ago")
                    }
                }
            }
        }
        Images.fake = null
    }

    @Test @Config(sdk = [35], qualifiers = "w411dp-h1100dp-xxhdpi") fun heroCardsDark() = heroes("hero_cards_dark")

    /** The Diary's card slot with something pending (a recent watch without a score), and the year subtitle. */
    @Test fun diarySpotlightAction() {
        Fixtures.seed(); SpotPrefs.reset(); DiaryPrefs.reset()
        Store.saveWatch(Watch(id = "pending", titleId = Fixtures.sinners.id, day = java.time.LocalDate.now().minusDays(3).toEpochDay()))
        shot("diary_spotlight_action_dark") { RivediRoot(preview = true) }
    }

    /** Nothing pending: a memory from two years ago today, with its memo. */
    @Test fun diarySpotlightMemory() {
        Fixtures.seed(); DiaryPrefs.reset(); SpotPrefs.reset()
        Store.saveWatch(Watch(id = "memory", titleId = Fixtures.dunkirk.id, day = java.time.LocalDate.now().minusYears(2).toEpochDay(), why = "The sound did half the work; I held my breath for the last hour.", scores = mapOf("overall" to 85), memos = listOf(Memo("old.ogg", 42_000, 0))))
        // Hide whatever the fixtures leave pending, so the memory shows.
        while (true) {
            val s = Spotlight.pick(Store.diary(), Store.settings, java.time.LocalDate.now(), SpotPrefs.dismissed) ?: break
            if (s is Spot.Memory) break
            SpotPrefs.dismiss(ctx, s.key)
        }
        shot("diary_spotlight_memory_dark") { RivediRoot(preview = true) }
        SpotPrefs.reset()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigYear() {
        big()
        shot("big_year_dark") { RivediRoot(preview = true, startRoute = Route.RewindDetail("year")) }
        done()
    }

    @Test fun diaryEmpty() {
        Images.offline = true
        Store.seed(emptyList(), emptyList())
        shot("diary_empty", black = true) { RivediRoot(preview = true) }
    }

    /** 0.95.31: the first restore from Drive, in place of the empty Diary, and its failure on the Watchlist. */
    @Test fun diaryRestoring() {
        Images.offline = true
        Store.seed(emptyList(), emptyList())
        Drive.seed(on = true, email = "savar@gmail.com")
        Drive.restore.listed(localItems = 0, pulling = 80); Drive.restore.progress(34)
        shot("diary_restoring_dark") { RivediRoot(preview = true) }
        Drive.seed(on = false)
    }

    @Test fun rewindRestoring() {
        Store.seed(emptyList(), emptyList())
        Drive.seed(on = true, email = "savar@gmail.com")
        Drive.restore.listed(localItems = 0, pulling = 80); Drive.restore.progress(61)
        shot("rewind_restoring_dark") { RivediRoot(preview = true, startRoute = Route.RewindPage) }
        Drive.seed(on = false)
    }

    @Test fun watchlistRestoreFailed() {
        Store.seed(emptyList(), emptyList())
        WatchlistPrefs.query = ""; WatchlistPrefs.picks = emptyMap()
        Drive.seed(on = true, email = "savar@gmail.com")
        Drive.restore.listed(localItems = 0, pulling = 80); Drive.restore.failed(offline = true)
        shot("watchlist_restore_failed_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        Drive.seed(on = false)
    }

    @Test fun watchlist() {
        Fixtures.seed()
        WatchlistPrefs.query = ""; WatchlistPrefs.picks = emptyMap()
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("watchlist_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
    }

    @Test fun titlePage() {
        Fixtures.seed()
        shot("title_dark") { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.interstellar.id)) }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2600dp-xxhdpi")
    fun titlePageFull() {
        Fixtures.seed()
        shot("title_full_dark") { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.interstellar.id)) }
    }

    /** A show you haven't started, on a narrow phone with large text: both buttons keep their words. */
    @Test @Config(sdk = [35], qualifiers = "w360dp-h1100dp-xxhdpi") fun titleShowNew() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        Fixtures.seed(); Images.fake = { url -> if (url.isBlank()) null else fakePoster(url) }
        Store.putTitle(Title("wd:Qfr", Kind.TV, "Friends", 1994, qid = "Qfr", poster = "Friends", seasons = 10, endYear = 2004, scores = listOf(Score("Rotten Tomatoes", "78%"), Score("IMDb", "8.9"))))
        shot("title_show_new_dark") { RivediRoot(preview = true, startRoute = Route.TitlePage("wd:Qfr")) }
        org.robolectric.RuntimeEnvironment.setFontScale(1f); done()
    }

    @Test fun titleShow() {
        Fixtures.seed()
        shot("title_show_dark") { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.andor.id)) }
    }

    // ---------- 0.94: the new title page, five cases ----------

    private fun stage(name: String, id: String) {
        shot(name) { RivediRoot(preview = true, startRoute = Route.TitlePage(id)) }
    }

    /** A watched film with several entries: the latest as a card, two rows, Show all. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2600dp-xxhdpi")
    fun stageWatched() {
        Fixtures.seed()
        val i = Fixtures.interstellar.id
        Store.saveWatch(Watch(id = "w9", titleId = i, day = java.time.LocalDate.now().minusDays(800).toEpochDay(), scores = mapOf("overall" to 90), why = "First time in IMAX. Too loud and I loved it.", createdAt = 0))
        Store.saveWatch(Watch(id = "w10", titleId = i, day = java.time.LocalDate.now().minusDays(1200).toEpochDay(), scores = mapOf("overall" to 85), thoughts = "Watched it on a laptop on a train. Still got me.", createdAt = 0))
        stage("stage_watched_dark", i)
    }

    /** A film on the watchlist: no entries, the waiting line. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2600dp-xxhdpi")
    fun stageWatchlist() {
        Fixtures.seed()
        Store.putTitle(Fixtures.godfather.copy(runtime = 175, released = "1972-03-24", genres = listOf("Crime film", "Drama"), cast = listOf("Marlon Brando", "Al Pacino", "James Caan"), scores = listOf(Score("Rotten Tomatoes", "97%"), Score("Metacritic", "100"))))
        stage("stage_watchlist_dark", Fixtures.godfather.id)
    }

    /** A very long name, balanced over lines; a year-month release date. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2600dp-xxhdpi")
    fun stageLongTitle() {
        Fixtures.seed()
        val t = Title("wd:Q1", Kind.MOVIE, "Spider-Man: Brand New Day", 2026, qid = "Q1", credit = "Destin Daniel Cretton", runtime = 133, released = "2026-07",
            genres = listOf("Superhero film", "Adventure"), cast = listOf("Tom Holland", "Zendaya"), watchlistAt = System.currentTimeMillis() - 9L * 86_400_000,
            detailsAt = Long.MAX_VALUE / 2, detailsV = Wiki.DETAILS_V)
        Store.putTitle(t)
        stage("stage_long_dark", t.id)
    }

    /** A show with only an IMDb rating: one centred column, seasons on the date line, Created by. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2600dp-xxhdpi")
    fun stageShow() {
        Fixtures.seed()
        Imdb.seed(mapOf("tt0816692" to "8.7", "tt9253284" to "8.6"))
        Store.putTitle(Fixtures.andor.copy(imdb = "tt9253284", released = "2022-09-21", genres = listOf("Science fiction television series", "Thriller"), cast = listOf("Diego Luna", "Stellan Skarsgård", "Genevieve O'Reilly", "Adria Arjona")))
        stage("stage_show_dark", Fixtures.andor.id)
    }

    /** Added by hand, nothing known: still a poster, the name and Log. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2600dp-xxhdpi")
    fun stageBare() {
        Fixtures.seed()
        val t = Title("custom:bare", Kind.MOVIE, "Grandpa's wedding tape")
        Store.putTitle(t)
        stage("stage_bare_dark", t.id)
    }

    // ---------- 0.94.1: the quieter subheading, the date in the credits, steadier long-presses ----------

    /** A film with a full release date: "23 May 1980 · 2h 24m" under the name (0.94.2). */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun stageFullDate() {
        Fixtures.seed()
        val t = Title("wd:Q2", Kind.MOVIE, "The Shining", 1980, qid = "Q2", credit = "Stanley Kubrick", runtime = 144, released = "1980-05-23",
            genres = listOf("Horror film", "Drama"), cast = listOf("Jack Nicholson", "Shelley Duvall", "Danny Lloyd"), glow = listOf(0xFF8A3B2E.toInt(), 0xFF3B4A6A.toInt()),
            scores = listOf(Score("Rotten Tomatoes", "83%"), Score("Metacritic", "68")), watchlistAt = System.currentTimeMillis() - 20L * 86_400_000,
            detailsAt = Long.MAX_VALUE / 2, detailsV = Wiki.DETAILS_V)
        Store.putTitle(t)
        stage("stage_fulldate_dark", t.id)
    }

    /** A film with only a year: the year alone up top. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun stageYearOnly() {
        Fixtures.seed()
        val t = Title("wd:Q3", Kind.MOVIE, "Stalker", 1979, qid = "Q3", credit = "Andrei Tarkovsky", released = "1979", detailsAt = Long.MAX_VALUE / 2, detailsV = Wiki.DETAILS_V)
        Store.putTitle(t)
        stage("stage_yearonly_dark", t.id)
    }

    /** An ended show (0.94.2): "2010 – 2017 · 4 seasons · 1h 28m episodes", on two lines if it must. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun stageEnded() {
        Fixtures.seed()
        Imdb.seed(mapOf("tt1475582" to "9.1"))
        val t = Title("wd:Q4", Kind.TV, "Sherlock", 2010, qid = "Q4", credit = "Mark Gatiss, Steven Moffat", seasons = 4, endYear = 2017, released = "2010-07-25",
            runtime = 88, imdb = "tt1475582", genres = listOf("Crime television series", "Drama"), cast = listOf("Benedict Cumberbatch", "Martin Freeman", "Una Stubbs"),
            watchlistAt = System.currentTimeMillis() - 3L * 86_400_000, detailsAt = Long.MAX_VALUE / 2, detailsV = Wiki.DETAILS_V)
        Store.putTitle(t)
        stage("stage_ended_dark", t.id)
    }

    /** An ongoing show: "2022 – Present · 2 seasons · 45m episodes". */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun stageOngoing() {
        Fixtures.seed()
        val t = Title("wd:Q5", Kind.TV, "Severance", 2022, qid = "Q5", credit = "Dan Erickson", seasons = 2, ongoing = true, runtime = 50, released = "2022-02-18",
            watchlistAt = System.currentTimeMillis(), detailsAt = Long.MAX_VALUE / 2, detailsV = Wiki.DETAILS_V)
        Store.putTitle(t)
        stage("stage_ongoing_dark", t.id)
    }

    /** A show without a runtime: the run and seasons only. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun stageNoRuntime() {
        Fixtures.seed()
        val t = Title("wd:Q6", Kind.TV, "The Office", 2005, qid = "Q6", credit = "Greg Daniels", seasons = 9, endYear = 2013,
            watchlistAt = System.currentTimeMillis(), detailsAt = Long.MAX_VALUE / 2, detailsV = Wiki.DETAILS_V)
        Store.putTitle(t)
        stage("stage_noruntime_dark", t.id)
    }

    /** Hold a Gallery poster, drag over Pin and let go: Pin runs, and the wall hasn't moved an inch. */
    @Test
    fun galleryPressDragRelease() {
        big(); WatchlistPrefs.segment = Kind.MOVIE; WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        val before = nav().peek
        compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(80f * d, 350f * d)) }
        compose.mainClock.advanceTimeBy(800)
        val spec = nav().peek!!
        val id = spec.title.id
        val pinned = Store.title(id)!!.pinnedAt != null
        val wall = spec.from
        compose.mainClock.advanceTimeBy(600)
        // Find Pin / Unpin and drag onto it, passing over the wall below first (it must not scroll).
        val pin = compose.onNode(androidx.compose.ui.test.hasText(if (pinned) "Unpin" else "Pin")).fetchSemanticsNode().boundsInRoot
        compose.onRoot().performTouchInput { moveTo(androidx.compose.ui.geometry.Offset(80f * d, 600f * d)) }
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().performTouchInput { moveTo(pin.center) }
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "gallery_press_drag_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1_000)
        org.junit.Assert.assertNull(before)
        org.junit.Assert.assertEquals(!pinned, Store.title(id)!!.pinnedAt != null)
        org.junit.Assert.assertNull(nav().peek)
        // The same poster is still exactly where it was.
        compose.onRoot().performTouchInput { down(wall.center) }
        compose.mainClock.advanceTimeBy(800)
        org.junit.Assert.assertEquals(wall, nav().peek!!.from)
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(600)
        // Released without a drag: the window stays open for taps.
        org.junit.Assert.assertNotNull(nav().peek)
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); done()
    }

    /** 0.94.4: a Gallery poster half under the tab bar slides up into view, its window above it, nothing cut off. */
    @Test
    fun galleryPeekBottomEdge() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(200f * d, 845f * d)) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onNode(androidx.compose.ui.test.hasText("Remove")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "gallery_peek_bottom_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); done()
    }

    /** 0.94.27: the top-centre poster of an unscrolled Watchlist stays put, its window below it. */
    @Test
    fun galleryPeekTopUnscrolled() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(205f * d, 300f * d)) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onNode(androidx.compose.ui.test.hasText("Remove")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "gallery_peek_top_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); done()
    }

    /** 0.94.24: a Gallery poster behind the floating button moves up clear of it, its window right above it. */
    @Test
    fun galleryPeekUnderFab() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        // Right column, in the strip between the button and the tab bar: that poster is mostly behind the button.
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(360f * d, 846f * d)) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onNode(androidx.compose.ui.test.hasText("Remove")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "gallery_peek_fab_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); done()
    }

    /** The Diary row's action pill on the bottom-most row: the row slides up clear of the tab bar and the button, the pill still under it. */
    @Test
    fun diaryPillBottom() {
        big(); DiaryPrefs.set(ctx, DiarySort.RATING)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        // The big title collapsed first (a short swipe springs back), then a row nudged partly behind the tab bar and pressed
        // on the part that shows.
        compose.onRoot().performTouchInput { swipeUp(startY = 700f * d, endY = 640f * d, durationMillis = 1_500) }
        compose.mainClock.advanceTimeBy(1_000)
        fun place() = compose.onAllNodes(androidx.compose.ui.test.hasText("Sinners") and androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().firstOrNull()
            ?.let { it.positionInRoot.y / d to it.size.height / d } ?: (9_999f to 0f) // Not laid out yet: further down.
        var row = place()
        var tries = 0
        while (row.first >= 840f && tries++ < 12) {
            compose.onRoot().performTouchInput { swipeUp(startY = 700f * d, endY = 670f * d, durationMillis = 300) }
            compose.mainClock.advanceTimeBy(1_000)
            row = place()
        }
        org.junit.Assert.assertTrue("partly behind the bar: $row", row.first < 843f && row.first + row.second > 853f)
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(200f * d, (row.first + 6f) * d)) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNode(androidx.compose.ui.test.hasText("Select")).assertExists()
        val kept = compose.onAllNodes(androidx.compose.ui.test.hasText("Sinners")).fetchSemanticsNodes().last().boundsInRoot
        val actions = compose.onNodeWithText("Story").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("clear of the bar, the actions still under it: $kept $actions", kept.bottom <= actions.top && actions.bottom / d < 851f)
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "diary_pill_bottom_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        DiaryPrefs.set(ctx, DiarySort.DATE); done()
    }

    /** The top-most visible Diary row, scrolled under the bar: the pill goes below it, or the row slides down. */
    @Test
    fun diaryPillTop() {
        big(); DiaryPrefs.set(ctx, DiarySort.RATING)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { swipeUp(startY = 700f * d, endY = 300f * d, durationMillis = 600) }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(200f * d, 150f * d)) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNode(androidx.compose.ui.test.hasText("Story")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "diary_pill_top_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        DiaryPrefs.set(ctx, DiarySort.DATE); done()
    }

    @Test fun pastSheet() {
        Fixtures.seed()
        shot("past_sheet_dark") { RivediRoot(preview = true, startRoute = Route.Search(SearchFor.PAST)) }
    }

    @Test fun logShowWatching() {
        Fixtures.seed()
        shot("log_show_watching_dark") { WithNav { LogScreen(Fixtures.andor.id, "w6") } }
    }

    @Test fun logRecording() {
        Fixtures.seed()
        shot("log_recording_dark") { WithNav { LogScreen(Fixtures.interstellar.id, "w1", previewRecording = true) } }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h3400dp-xxhdpi")
    fun logFull() {
        Fixtures.seed()
        shot("log_full_dark") { WithNav { LogScreen(Fixtures.interstellar.id, "w1") } }
    }

    /** A new log with Advanced off (the default since 0.40): what and when, one score, the mic, then the optional fields. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2200dp-xxhdpi")
    fun logQuick() {
        Fixtures.seed()
        shot("log_quick_dark") { WithNav { LogScreen(Fixtures.dunkirk.id, null) } }
    }

    @Test fun logNewShow() {
        Fixtures.seed()
        shot("log_new_show_dark") { WithNav { LogScreen(Fixtures.arcane.id, null) } }
    }

    @Test fun settingsDrive() {
        Fixtures.seed()
        Drive.seed(on = true, email = "savar@gmail.com", inDrive = 23, lastSync = System.currentTimeMillis() - 120_000, usedBytes = 48_300_000, usedMemos = 23)
        shot("settings_drive_dark", black = true) { RivediRoot(preview = true, startRoute = Route.SettingsPage) }
        Drive.seed(on = false)
    }

    @Test fun settings() { Fixtures.seed(); shot("settings_dark", black = true) { RivediRoot(preview = true, startRoute = Route.SettingsPage) } }

    /** 0.52's Settings: the whole page in light and dark, and the font and language pages. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun settingsTall() { Fixtures.seed(); shot("settings_tall_dark") { RivediRoot(preview = true, startRoute = Route.SettingsPage) } }



    @Test fun changelogPage() { Fixtures.seed(); shot("changelog_page_dark") { RivediRoot(preview = true, startRoute = Route.ChangelogPage) } }

    // ---------- speech test v1: from here to its end ----------

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2400dp-xxhdpi")
    fun speechTestPick() {
        val two = mapOf("four1.m4a" to SpeechTest.Two("I watched this one with mom she was in gauge the whole time", "I watched this one with mom. She was engaged the whole time.", flip = false))
        try {
            fourNotes(); SpeechTest.seed(two)
            shot("log_speech_test_dark") { WithNav { LogScreen(Fixtures.interstellar.id, "w1") } }
            compose.onAllNodesWithText("This one")[1].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
            compose.onNodeWithText("She was engaged the whole time.", substring = true).assertExists()
            compose.onNodeWithText("Which is closer to what you said?").assertDoesNotExist()
            org.junit.Assert.assertEquals(1, SpeechTest.tally.parakeet)
        } finally { SpeechTest.seed() }
    }

    /** Saved before picking: the entry asks, and the pick is what it keeps. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2400dp-xxhdpi")
    fun speechTestOnAnEntry() {
        try {
            fourNotes(); SpeechTest.seed(mapOf("four3.m4a" to SpeechTest.Two("I do think its as rewatchable", "It isn't as rewatchable for me.", flip = true)))
            shot("entry_speech_test_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w1")) }
            compose.onAllNodesWithText("This one")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
            org.junit.Assert.assertEquals("It isn't as rewatchable for me.", Store.watch("w1")!!.memos.last().transcript)
            org.junit.Assert.assertTrue(Store.watch("w1")!!.thoughts.endsWith("It isn't as rewatchable for me."))
        } finally { SpeechTest.seed() }
    }

    // ---------- speech test v1: end ----------

    // ---------- chapters v1: from here to its end ----------

    private fun chapters() {
        Fixtures.seed(); DiaryPrefs.reset(); SpotPrefs.reset()
        val today = java.time.LocalDate.now().toEpochDay()
        val long = System.currentTimeMillis() - 40L * 24 * 3600 * 1000
        Chapters.seed(listOf(
            Chapter(id = "c1", name = "Waiting on the offer", from = today - 45, about = "Placements, two rejections in a week, barely sleeping. I watched films to get out of my own head.", createdAt = long),
            Chapter(id = "c2", name = "Last months on campus", from = today - 300, to = today - 60, ending = "It ended quietly. Packed on a Sunday and left.", createdAt = long),
        ))
    }

    @Test fun chaptersPages() {
        try {
            chapters()
            val at = androidx.compose.runtime.mutableStateOf<Route>(Route.Chapters)
            shot("chapters_dark") { androidx.compose.runtime.key(at.value) { RivediRoot(preview = true, startRoute = at.value) } }
            compose.onNodeWithText("Waiting on the offer").assertExists()
            at.value = Route.ChapterPage("c1"); settle(); compose.mainClock.advanceTimeBy(1_000); capture("chapter_dark")
            compose.onNodeWithText("It's over").assertExists()
            at.value = Route.ChapterEdit("c1", ending = true); settle(); compose.mainClock.advanceTimeBy(1_000); capture("chapter_edit_dark")
            compose.onNodeWithText("How did it end?").assertExists()
            compose.onNodeWithText("Save").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
            org.junit.Assert.assertEquals(java.time.LocalDate.now().toEpochDay(), Chapters.get("c1")!!.to)
        } finally { Chapters.seed(emptyList()) }
    }

    @Test fun chaptersEmpty() {
        Fixtures.seed(); Chapters.seed(emptyList())
        shot("chapters_empty_dark") { RivediRoot(preview = true, startRoute = Route.Chapters) }
    }

    /** The Diary asks once a month, and an entry says which chapter it's in. */
    @Test fun chapterInTheDiary() {
        try {
            chapters()
            shot("diary_chapter_dark") { RivediRoot(preview = true) }
            compose.onNodeWithText("Is this still going?").assertExists()
            compose.onNodeWithText("Yes").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
            compose.onNodeWithText("Is this still going?").assertDoesNotExist()
        } finally { Chapters.seed(emptyList()) }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun chapterOnAnEntry() {
        try {
            chapters()
            shot("entry_chapter_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w1")) }
            compose.onNodeWithText("During Waiting on the offer", substring = true).assertExists()
        } finally { Chapters.seed(emptyList()) }
    }

    // ---------- chapters v1: end ----------

    /** Speech to text: Google by default; Parakeet on its way, and in use. */
    @Test fun speechPage() {
        Fixtures.seed()
        org.robolectric.shadows.ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
        try {
            Parakeet.preview(Parakeet.State.ABSENT, on = false); compose.mainClock.autoAdvance = false
            shot("speech_page_dark") { RivediRoot(preview = true, startRoute = Route.SpeechPage) }
            compose.onNodeWithText("Google").assertExists()
            Parakeet.preview(Parakeet.State.DOWNLOADING, 0.43f); settle()
            compose.onNodeWithText("Downloading, 43%").assertExists(); capture("speech_page_downloading_dark")
            Parakeet.preview(Parakeet.State.NO_WIFI, 0.43f); settle(); capture("speech_page_wifi_dark")
            Parakeet.preview(Parakeet.State.READY); settle()
            compose.onNodeWithText("Delete Parakeet").assertExists(); capture("speech_page_ready_dark")
        } finally { Parakeet.preview(Parakeet.State.ABSENT, on = false) }
    }

    /** Saved before its words were ready: the entry says so, then has them. */
    @Test fun entryWaitsForWords() {
        fourNotes()
        val w = Store.watch("w1")!!
        Store.saveWatch(w.copy(thoughts = w.thoughts.removeSuffix(". " + w.memos.last().transcript), memos = w.memos.dropLast(1) + w.memos.last().copy(transcript = "")))
        Parakeet.pending += w.memos.last().file
        try {
            shot("entry_waiting_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w1")) }
            compose.onNodeWithText("Writing it down…").assertExists()
            Parakeet.pending.clear()
            Store.written(w.memos.last().file, "Well worth it.")
            settle()
            compose.onNodeWithText("Well worth it.").assertExists()
            org.junit.Assert.assertTrue(Store.watch("w1")!!.thoughts.endsWith("\n\nWell worth it."))
        } finally { Parakeet.pending.clear() }
    }

    @Test fun languagePage() { Fixtures.seed(); shot("language_page_dark") { RivediRoot(preview = true, startRoute = Route.LanguagePage) } }



    @Test fun update() {
        Fixtures.seed()
        Updater.force(Updater.State.Available(Updater.Release("0.1.1", "- Faster", "", 2_740_000)))
        shot("diary_update") { RivediRoot(preview = true) }
        Updater.force(Updater.State.Idle)
    }

    /** The year in film card (0.46), from the big fixtures with a few IMDb ratings and memorable scores. */
    @Test fun yearCard() {
        big()
        val year = java.time.LocalDate.now().year
        val r = Insights.recap(Store.diary(), Store.titles, "overall", { t -> 7.2 + (t.name.length % 5) * 0.3 }, year).let {
            it.copy(grew = it.grew ?: ChangeRow("Past Lives", 7.5, 8.7), word = it.word ?: "haunting")
        }
        val bmp = runBlocking { Story.yearCard(ctx, r.copy(top = r.top?.let { (t, s) -> t.copy(poster = "https://example/${t.name}") to s })) }
        File(out, "year_card.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        done()
    }

    /** A line you kept as a story card (0.94.51), Placard style. */
    @Test fun lineCard() {
        big(); keepLines()
        val t = Store.title(Fixtures.bigSeen[0].id)!!
        val line = t.lines.first { it.id == "l0" }.copy(who = "Cooper")
        val bmp = runBlocking { Story.lineCard(ctx, t.copy(poster = "https://example/${t.name}"), line) }
        File(out, "line_card.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val long = runBlocking { Story.lineCard(ctx, t.copy(poster = "https://example/${t.name}"), t.lines.first { it.id == "m1" }) }
        File(out, "line_card_long.png").outputStream().use { long.compress(Bitmap.CompressFormat.PNG, 100, it) }
        done()
    }

    @Test fun storyCard() {
        Fixtures.seed()
        Images.fake = { url -> if (url.isBlank()) null else fakePoster(url) }
        val w = Fixtures.watchInterstellar
        val show = Fixtures.watches.first { it.titleId == Fixtures.arcane.id }
        val sinners = Fixtures.watches.first { it.titleId == Fixtures.sinners.id }
        val all = StoryOptions(score = true)
        listOf(
            Triple("story_poster", StoryOptions(StoryTemplate.POSTER), Fixtures.interstellar to w),
            Triple("story_ticket", all.copy(template = StoryTemplate.TICKET), Fixtures.interstellar to w),
            Triple("story_placard", all.copy(template = StoryTemplate.PLACARD), Fixtures.interstellar to w),
            Triple("story_ticket_sinners", StoryOptions(StoryTemplate.TICKET), Fixtures.sinners to sinners),
            Triple("story_placard_show", StoryOptions(StoryTemplate.PLACARD), Fixtures.arcane to show),
            Triple("story_poster_show", StoryOptions(), Fixtures.arcane to show),
            Triple("story_glow", all.copy(template = StoryTemplate.GLOW), Fixtures.interstellar to w),
            Triple("story_glow_show", StoryOptions(StoryTemplate.GLOW), Fixtures.arcane to show),
        ).forEach { (name, opt, tw) ->
            val (t, watch) = tw
            val bmp = runBlocking { Story.render(ctx, t.copy(poster = "https://example/${t.name}"), watch, opt) }
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        listOf(
            "invite_card" to Fixtures.interstellar.copy(released = "2014-11-07", scores = listOf(Score("Rotten Tomatoes", "73%"), Score("Metacritic", "74"))),
            "invite_card_upcoming" to Fixtures.sinners.copy(name = "The Further Mis-Adventures of Cliff Booth", released = "2099-11-26", scores = emptyList()),
        ).forEach { (name, t) ->
            val bmp = runBlocking { Story.invite(ctx, t.copy(poster = "https://example/${t.name}")) }
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // 1.0.3: the Lobby card with your score, a long name, and the ticket.
        val inter = Fixtures.interstellar.copy(poster = "https://example/Interstellar", released = "2014-11-07", scores = listOf(Score("Rotten Tomatoes", "73%"), Score("Metacritic", "74")))
        listOf(
            Triple("invite_lobby_score", InviteOptions(score = "9.2"), inter),
            Triple("invite_ticket", InviteOptions(style = InviteStyle.TICKET), inter),
            Triple("invite_ticket_score", InviteOptions(style = InviteStyle.TICKET, score = "9.2"), inter),
            Triple("invite_lobby_long", InviteOptions(), Fixtures.sinners.copy(name = "The Further Mis-Adventures of Cliff Booth", poster = "https://example/cliff", released = "2099-11-26", scores = emptyList())),
            Triple("invite_ticket_show", InviteOptions(style = InviteStyle.TICKET), Fixtures.arcane.copy(poster = "https://example/Arcane")),
        ).forEach { (name, o, tt) ->
            val bmp = runBlocking { Story.invite(ctx, tt, o) }
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        Images.fake = null
    }

    /** A stand-in one-sheet: dusk gradient, a sun, the title. Real posters come from Wikipedia on the phone. */
    private fun fakePoster(url: String): Bitmap {
        val b = Bitmap.createBitmap(500, 750, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val h = url.hashCode()
        val top = android.graphics.Color.rgb(20 + (h and 31), 30, 60 + (h shr 5 and 63))
        c.drawRect(0f, 0f, 500f, 750f, android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, 750f, intArrayOf(top, 0xFFC86A3C.toInt(), 0xFF120C0A.toInt()), floatArrayOf(0f, 0.62f, 1f), android.graphics.Shader.TileMode.CLAMP)
        })
        c.drawCircle(250f, 430f, 120f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF3D3A0.toInt() })
        c.drawRect(0f, 520f, 500f, 750f, android.graphics.Paint().apply { color = 0xFF120C0A.toInt() })
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFEFE6D8.toInt(); textSize = 40f; letterSpacing = 0.3f; textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true
        }
        c.drawText(url.substringAfterLast('/').uppercase(), 250f, 640f, p)
        return b
    }

    // Frame strips of how the app moves (1.0.8, [Motion]), so it can be checked without a phone. Each strip is the
    // screen at the times printed above it (ms after the change), a third of its size.
    private fun strip(name: String, times: List<Long>, act: () -> Unit) {
        act()
        val frames = mutableListOf<Pair<Long, Bitmap>>()
        var at = 0L
        times.forEach { t ->
            compose.mainClock.advanceTimeBy(t - at); at = t
            frames += t to compose.onRoot().captureToImage().asAndroidBitmap()
        }
        val w = frames.first().second.width / 3
        val h = frames.first().second.height / 3
        val gap = 12
        val head = 54
        val out = Bitmap.createBitmap(frames.size * (w + gap) + gap, h + head + gap, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawColor(android.graphics.Color.rgb(60, 60, 60))
        val text = android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 34f; isAntiAlias = true }
        frames.forEachIndexed { k, (t, b) ->
            val x = gap + k * (w + gap)
            c.drawText("$t ms", x.toFloat(), 40f, text)
            c.drawBitmap(Bitmap.createScaledBitmap(b, w, h, true), x.toFloat(), head.toFloat(), null)
        }
        File(this.out, "$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        compose.mainClock.advanceTimeBy(1_000)
    }

    private val pageTimes = listOf(16L, 33L, 50L, 66L, 83L, 100L, 133L, 166L, 200L, 250L)

    private fun tapTab(name: String) = compose.onNode(androidx.compose.ui.test.hasText(name) and androidx.compose.ui.test.hasClickAction())
        .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)

    private fun tapText(text: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(text) and androidx.compose.ui.test.hasClickAction())[0]
        .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)

    /**
     * 1.1.0: scrolling down, the title and the search bar leave and the tab bar stays; a slow scroll up leaves them
     * away, a flick brings them back, and at the top the big title is there. In the Gallery and in the List.
     */
    @Test
    fun headerHides() {
        big()
        val frames = mutableListOf<Pair<String, Bitmap>>()
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        DiaryPrefs.set(ctx, DiarySort.DATE)
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        settle()
        val h = compose.onRoot().fetchSemanticsNode().size.height.toFloat()
        // The tests' fingers move on the test clock; the bar times real ones, so its speed is told apart by the flick.
        fun drag(from: Float, to: Float, ms: Long) {
            compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.4f, h * from), androidx.compose.ui.geometry.Offset(width * 0.4f, h * to), ms) }
            settle()
        }
        fun bar() = compose.onNode(androidx.compose.ui.test.hasContentDescription("Sort, ", substring = true)).fetchSemanticsNode().positionInRoot.y / d()
        fun check(name: String) {
            val top = bar()
            frames += "$name top" to compose.onRoot().captureToImage().asAndroidBitmap()
            drag(0.8f, 0.2f, 400); drag(0.8f, 0.3f, 400)
            org.junit.Assert.assertTrue("$name: gone going down (${bar()})", bar() < 0f)
            compose.onNode(androidx.compose.ui.test.hasText("Watchlist") and androidx.compose.ui.test.hasClickAction()).assertExists()
            frames += "$name down" to compose.onRoot().captureToImage().asAndroidBitmap()
            drag(0.4f, 0.7f, 150)
            // In the title's row, beside the buttons, and it can be tapped there.
            org.junit.Assert.assertEquals("$name: back in one row after a flick", 10f, bar(), 6f)
            val sort = compose.onNode(androidx.compose.ui.test.hasContentDescription("Sort, ", substring = true)).fetchSemanticsNode().boundsInRoot
            val menu = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("More")).fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.top < 64 * d() && it.left >= 0f && it.right <= compose.onRoot().fetchSemanticsNode().size.width }
            org.junit.Assert.assertTrue("$name: clear of the buttons ($sort, $menu)", menu.all { sort.right <= it.left + 1f })
            frames += "$name flick up" to compose.onRoot().captureToImage().asAndroidBitmap()
            repeat(4) { drag(0.2f, 0.9f, 150) }
            org.junit.Assert.assertEquals("$name: whole again at the top", top, bar(), 2f)
            frames += "$name at the top" to compose.onRoot().captureToImage().asAndroidBitmap()
        }
        check("Gallery")
        tapTab("Diary"); settle()
        check("Diary")
        sheet("header_hides", frames)
        done()
    }

    /** Films and shows each come back where you left them, under the row; a new sort starts both over. The menu opens at the page's edge, clear of the row. */
    @Test
    fun watchlistKeepsPlaces() {
        big(); repeat(18) { Store.putTitle(Title(id = "custom:show$it", name = "Show $it", kind = Kind.TV)); Store.setWatchlist("custom:show$it", true) }
        ThemePrefs.force(false); compose.mainClock.autoAdvance = false
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); WatchlistPrefs.choose(ctx, Kind.MOVIE)
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        settle()
        val h = compose.onRoot().fetchSemanticsNode().size.height.toFloat()
        fun go(k: Kind) { WatchlistPrefs.choose(ctx, k); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle() }
        fun drag(from: Float, to: Float, ms: Long) { compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.4f, h * from), androidx.compose.ui.geometry.Offset(width * 0.4f, h * to), ms) }; settle() }
        val button = androidx.compose.ui.test.hasContentDescription("Sort, ", substring = true)
        fun bar() = compose.onNode(button).fetchSemanticsNode().positionInRoot.y / d()
        /** Which posters are on screen, and where. */
        fun look() = compose.onAllNodes(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasScrollAction())).fetchSemanticsNodes()
            .map { n -> ((n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { it.text }).joinToString()) to n.positionInRoot }.filter { it.second.x in 0f..(411 * d()) && it.second.y in (66 * d())..(760 * d()) }.map { it.first to (it.second.y / d()).toInt() }.toSet()
        fun menu(name: String, row: Float) {
            compose.onNode(button).performTouchInput { click() }; settle()
            val item = compose.onNodeWithText("Oldest added").fetchSemanticsNode()
            var top = item; while (top.parent != null) top = top.parent!!
            val panel = top.positionOnScreen.x to top.positionOnScreen.x + top.size.width
            org.junit.Assert.assertEquals("$name: ends with the posters", 395f, panel.second / d(), 1f)
            org.junit.Assert.assertEquals("$name: just under the row", row + 12f, top.positionOnScreen.y / d(), 3f)
            tapText(ListSort.ADDED_NEW.label); settle()
        }
        menu("top", bar() + 42)
        repeat(3) { drag(0.8f, 0.2f, 700) }; drag(0.4f, 0.5f, 100)
        val row = bar(); org.junit.Assert.assertEquals("in its row", 10f, row, 6f)
        menu("row", row + 42)
        val films = look(); org.junit.Assert.assertTrue(films.isNotEmpty())
        go(Kind.TV)
        val showsTop = look(); org.junit.Assert.assertEquals("the row stays", row, bar(), 1f)
        drag(0.6f, 0.45f, 700); val shows = look(); org.junit.Assert.assertNotEquals(showsTop, shows)
        go(Kind.MOVIE); org.junit.Assert.assertEquals("films where they were", films, look()); org.junit.Assert.assertEquals("under the row", row, bar(), 1f)
        go(Kind.TV); org.junit.Assert.assertEquals("shows too", shows, look())
        go(Kind.MOVIE)
        // A search in between doesn't disturb either.
        fun ask(q: String) { WatchlistPrefs.query = q; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle() }
        ask("a"); go(Kind.TV); ask(""); org.junit.Assert.assertEquals("shows after a search", shows, look())
        go(Kind.MOVIE); org.junit.Assert.assertEquals("films after a search", films, look())
        // From the whole title at the top, back down to where the films were.
        go(Kind.TV); repeat(3) { drag(0.3f, 0.8f, 150) }; org.junit.Assert.assertTrue("whole", bar() > 60f)
        go(Kind.MOVIE); org.junit.Assert.assertEquals(films, look()); org.junit.Assert.assertEquals("in the row again", row, bar(), 1f)
        WatchlistPrefs.set(ctx, ListSort.ADDED_OLD); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle()
        go(Kind.TV); val fresh = look(); go(Kind.MOVIE); go(Kind.TV); org.junit.Assert.assertEquals(fresh, look())
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); WatchlistPrefs.choose(ctx, Kind.MOVIE); done()
    }

    /** Scrolling down from the top: the search bar goes up with the page into the buttons' row, clear of them, and only then does the row leave. */
    @Test
    fun headerSlidesIn() {
        big()
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); DiaryPrefs.set(ctx, DiarySort.DATE)
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        settle()
        for (t in listOf("Watchlist", "Diary")) {
            tapTab(t); settle()
            fun box(m: androidx.compose.ui.test.SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().first { it.positionInRoot.x in 0f..(411 * d()) }.let { it.positionInRoot to it.size }
            val sort = androidx.compose.ui.test.hasContentDescription("Sort, ", substring = true)
            val more = androidx.compose.ui.test.hasContentDescription("More")
            val beside = if (t == "Watchlist") androidx.compose.ui.test.hasContentDescription("Tonight", substring = true) else more
            val rest = box(more).first.y
            val frames = mutableListOf<Pair<String, Bitmap>>()
            val way = mutableListOf<Pair<Float, Float>>()
            compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.4f, height * 0.75f)) }
            for (i in 1..44) {
                compose.onRoot().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, -7f * d()), 40) }
                compose.mainClock.advanceTimeByFrame(); compose.mainClock.advanceTimeByFrame()
                val (at, size) = box(sort); val row = box(more).first.y; val next = box(beside)
                way += at.y / d() to (row - rest) / d()
                if (row >= rest - 1f && at.y < next.first.y + next.second.height) org.junit.Assert.assertTrue("$t: clear of the buttons at ${at.y / d()}", at.x + size.width <= next.first.x + 1f)
                if (i % 3 == 0) frames += "${i * 7} dp" to compose.onRoot().captureToImage().asAndroidBitmap().let { Bitmap.createBitmap(it, 0, 0, it.width, (330 * d()).toInt()) }
            }
            compose.onRoot().performTouchInput { up() }; settle()
            sheet("header_slides_$t", frames)
            org.junit.Assert.assertTrue("$t: never faster than the finger: $way", way.zipWithNext().all { (a, b) -> b.first <= a.first + 0.5f && a.first - b.first <= 7.6f })
            org.junit.Assert.assertTrue("$t: the row waits for the search bar: $way", way.all { (bar, row) -> row > -1f || bar < 16f })
            org.junit.Assert.assertTrue("$t: then it leaves: $way", way.last().second < -60f)
        }
        done()
    }

    /** The row stays put when the list under it changes: the other kind, a sort, a search, down to one result; and it's never left between. */
    @Test
    fun headerHolds() {
        big()
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); WatchlistPrefs.choose(ctx, Kind.MOVIE); DiaryPrefs.set(ctx, DiarySort.DATE)
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        settle()
        val h = compose.onRoot().fetchSemanticsNode().size.height.toFloat()
        val button = androidx.compose.ui.test.hasContentDescription("Sort, ", substring = true)
        fun bar() = compose.onNode(button).fetchSemanticsNode().positionInRoot.y / d()
        fun drag(from: Float, to: Float, ms: Long) {
            compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.4f, h * from), androidx.compose.ui.geometry.Offset(width * 0.4f, h * to), ms) }
            settle()
        }
        fun row() { repeat(2) { drag(0.8f, 0.2f, 700) }; drag(0.4f, 0.5f, 100); org.junit.Assert.assertEquals("in its row", 10f, bar(), 6f) }
        val frames = mutableListOf<Pair<String, Bitmap>>()
        fun grab(name: String) { frames += name to compose.onRoot().captureToImage().asAndroidBitmap().let { Bitmap.createBitmap(it, 0, 0, it.width, (330 * d()).toInt()) } }
        fun changes(name: String, change: () -> Unit) {
            val from = bar(); grab("before $name"); change(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            var off = 0f
            repeat(40) { i ->
                compose.mainClock.advanceTimeByFrame()
                off = maxOf(off, kotlin.math.abs(bar() - from))
                if (i == 1 || i == 6 || i == 39) grab("$name ${i * 16} ms")
            }
            org.junit.Assert.assertEquals("$name: the search bar doesn't move", 0f, off, 1f)
        }
        val top = bar()
        row()
        changes("Shows") { WatchlistPrefs.choose(ctx, Kind.TV) }
        changes("Films") { WatchlistPrefs.choose(ctx, Kind.MOVIE) }
        row()
        changes("search") { WatchlistPrefs.query = "a" }
        changes("one result") { WatchlistPrefs.query = "Oldboy" }
        changes("cleared") { WatchlistPrefs.query = "" }
        sheet("header_holds_Watchlist", frames); frames.clear()
        // To the top from a held list, and from a drag that stops just short of it.
        WatchlistPrefs.choose(ctx, Kind.TV); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); settle()
        drag(0.4f, 0.5f, 600); settle(); org.junit.Assert.assertEquals("pulled open", top, bar(), 1f)
        tapTab("Diary"); settle()
        val topDiary = bar()
        row()
        changes("Rating") { DiaryPrefs.set(ctx, DiarySort.RATING) }
        changes("Date") { DiaryPrefs.set(ctx, DiarySort.DATE) }
        sheet("header_holds_Diary", frames)
        tapTab("Diary"); settle(); org.junit.Assert.assertEquals("tapped to the top", topDiary, bar(), 1f)
        for (dp in listOf(-30, -70, 20, 200, -110, 60, 90, 200, -170)) {
            drag(0.6f, 0.6f + dp * d() / h, 500); settle()
            val at = bar(); org.junit.Assert.assertTrue("after $dp dp: at the top, in the row or gone, not $at", kotlin.math.abs(at - topDiary) < 1f || kotlin.math.abs(at - 10f) < 6f || at < 0f)
        }
        done()
    }

    /** Back after a flick, the search bar is in the title's row; dragged on to the top, it slides out under the title again. */
    @Test
    fun headerDocks() {
        big()
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); DiaryPrefs.set(ctx, DiarySort.DATE)
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        settle()
        val h = compose.onRoot().fetchSemanticsNode().size.height.toFloat()
        fun drag(from: Float, to: Float, ms: Long) {
            compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.4f, h * from), androidx.compose.ui.geometry.Offset(width * 0.4f, h * to), ms) }
            settle()
        }
        for (t in listOf("Watchlist", "Diary")) {
            tapTab(t); settle()
            val frames = mutableListOf<Pair<String, Bitmap>>()
            fun grab(name: String) { frames += name to compose.onRoot().captureToImage().asAndroidBitmap() }
            drag(0.8f, 0.45f, 700); grab("down"); drag(0.4f, 0.5f, 100); grab("flicked")
            val sort = compose.onNode(androidx.compose.ui.test.hasContentDescription("Sort, ", substring = true))
            sort.performTouchInput { click() }; settle()
            tapText(if (t == "Diary") DiarySort.DATE.label else ListSort.ADDED_NEW.label); settle() // the one it's on: that closes the menu
            // A finger that stays down, a little at a time.
            compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.4f, h * 0.3f)) }
            repeat(26) { i ->
                compose.onRoot().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, 14f * d()), 60) }
                compose.mainClock.advanceTimeByFrame(); compose.mainClock.advanceTimeByFrame()
                if (i % 2 == 1) grab("${(i + 1) * 14} dp")
            }
            compose.onRoot().performTouchInput { up() }; settle()
            if (t == "Watchlist") {
                val tonight = compose.onNode(androidx.compose.ui.test.hasContentDescription("Tonight", substring = true)).fetchSemanticsNode().boundsInRoot.center.y
                val more = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("More")).fetchSemanticsNodes().first { it.positionInRoot.x in 0f..(411 * d()) }.boundsInRoot.center.y
                org.junit.Assert.assertEquals("the buttons are level", more, tonight, 2f)
            }
            sheet("header_docks_$t", frames.map { (n, b) -> n to Bitmap.createBitmap(b, 0, 0, b.width, (330 * d()).toInt()) })
        }
        done()
    }

    /** With the header away, posters and rows run up under the clock and fade there (1.1.0). A status bar is played in. */
    @Test
    fun topFades() {
        big(); busy()
        val frames = mutableListOf<Pair<String, Bitmap>>()
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        DiaryPrefs.set(ctx, DiarySort.DATE)
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        var view: android.view.View? = null
        compose.setContent { view = androidx.compose.ui.platform.LocalView.current; RivediTheme { RivediRoot(preview = true) } }
        compose.runOnUiThread {
            val bars = androidx.core.view.WindowInsetsCompat.Builder()
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, (44 * d()).toInt(), 0, 0)).build()
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(view!!.rootView, bars)
        }
        settle()
        val h = compose.onRoot().fetchSemanticsNode().size.height.toFloat()
        fun drag(from: Float, to: Float) {
            compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.4f, h * from), androidx.compose.ui.geometry.Offset(width * 0.4f, h * to), 700) }
            settle()
        }
        fun grab(name: String) { frames += name to compose.onRoot().captureToImage().asAndroidBitmap() }
        grab("Diary, top")
        drag(0.8f, 0.3f); drag(0.8f, 0.5f)
        grab("Diary, scrolled")
        val field = compose.onNode(androidx.compose.ui.test.hasContentDescription("Sort, ", substring = true)).fetchSemanticsNode()
        org.junit.Assert.assertTrue("the search bar is right off the screen", field.positionInRoot.y + field.size.height <= 0f)
        // The header on its way back, out of the fade.
        compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.4f, h * 0.4f), androidx.compose.ui.geometry.Offset(width * 0.4f, h * 0.6f), 120) }
        val back = mutableListOf<Pair<String, Bitmap>>()
        for (i in 1..6) { compose.mainClock.advanceTimeBy(48); back += "back ${i * 48} ms" to compose.onRoot().captureToImage().asAndroidBitmap() }
        settle(); back += "there" to compose.onRoot().captureToImage().asAndroidBitmap()
        sheet("top_back", back)
        sheet("top_fades", frames)
        done()
    }

    /** The Diary's list (1.1.0) through a busy month, by rating, and selecting. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2400dp-xxhdpi")
    fun diaryLists() {
        big(); busy()
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        val frames = mutableListOf<Pair<String, Bitmap>>()
        fun grab(name: String) { settle(); frames += name to compose.onRoot().captureToImage().asAndroidBitmap() }
        grab("By date")
        compose.runOnUiThread { DiaryPrefs.set(ctx, DiarySort.RATING) }
        grab("By rating")
        compose.runOnUiThread {
            DiaryPrefs.set(ctx, DiarySort.DATE)
            Select.start(SELECT_DIARY); Select.toggle("d:" + Store.diary().first { !it.watching }.id)
        }
        grab("Selecting")
        compose.runOnUiThread { Select.end() }
        sheet("diary_lists", frames)
        done()
    }

    /** Long names take a second line, so the films of a series can be told apart; short ones stay as they are. */
    @Test
    fun diaryLongNames() {
        val names = listOf("Harry Potter and the Prisoner of Azkaban", "Harry Potter and the Deathly Hallows: Part 2", "Dune", "The Lord of the Rings: The Fellowship of the Ring",
            "Dr. Strangelove or: How I Learned to Stop Worrying and Love the Bomb", "Heat")
        val today = java.time.LocalDate.now()
        val titles = names.mapIndexed { i, n -> Title("wd:long$i", Kind.MOVIE, n, 2004 + i, poster = "https://example/$n") } +
            Title("wd:longS", Kind.TV, "The Lord of the Rings: The Rings of Power", 2022, seasons = 2)
        Store.seed(titles, titles.mapIndexed { i, t -> Watch(id = "l$i", titleId = t.id, day = today.withDayOfMonth(1).toEpochDay() - (i + 1) / 2, createdAt = 100L - i, scores = mapOf("overall" to 70 + i * 4),
            seasons = if (t.kind == Kind.TV) listOf(2) else emptyList(), memos = if (i % 2 == 0) listOf(Memo("m$i.opus", 150_000, 0)) else emptyList()) })
        shot("diary_long_names_dark") { RivediRoot(preview = true) }
        fun height(s: String) = compose.onNode(androidx.compose.ui.test.hasText(s, substring = true) and androidx.compose.ui.test.hasClickAction()).fetchSemanticsNode().size.height / d()
        org.junit.Assert.assertTrue("a long one grows", height("Azkaban") > height("Dune"))
        done()
    }

    /** Two films on one day: the day is said once, and pressing the second doesn't add it. */
    @Test
    fun diarySameDayPress() {
        val day = java.time.LocalDate.now().withDayOfMonth(1).minusDays(5)
        val titles = listOf(Title("wd:a", Kind.MOVIE, "The Shining", 1980), Title("wd:b", Kind.MOVIE, "The Green Mile", 1999), Title("wd:c", Kind.MOVIE, "Heat", 1995))
        Store.seed(titles, titles.mapIndexed { i, t -> Watch(id = "s$i", titleId = t.id, day = day.toEpochDay() - i / 2, createdAt = 100L - i, scores = mapOf("overall" to 84)) })
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        settle()
        val n = day.dayOfMonth.toString()
        fun days() = compose.onAllNodesWithText(n, useUnmergedTree = true).fetchSemanticsNodes().size
        val before = days()
        val row = compose.onNode(androidx.compose.ui.test.hasText("The Green Mile") and androidx.compose.ui.test.hasClickAction()).fetchSemanticsNode().boundsInRoot
        compose.onRoot().performTouchInput { longClick(row.center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "diary_same_day_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        org.junit.Assert.assertEquals(1, before)
        org.junit.Assert.assertEquals("still once", before, days())
        done()
    }

    /** A Diary row opens that watch, not the film (1.1.0); its other watches and the film are a tap from there, and Back
     *  never piles the same two pages up. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun diaryOpensEntry() {
        Fixtures.seed()
        DiaryPrefs.set(ctx, DiarySort.DATE)
        shot("diary_names_dark") { RivediRoot(preview = true) }
        fun wait() { compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }
        val old = Route.Entry("w0").toString(); val new = Route.Entry("w1").toString(); val film = Route.TitlePage(Fixtures.interstellar.id).toString()
        tapText("Interstellar ↺"); wait()
        org.junit.Assert.assertEquals(new, nav().openKey)
        capture("entry_others_dark")
        compose.onNodeWithText("First watch", substring = true).assertExists()
        nav().toOrBack(Route.Entry("w0")); wait()
        org.junit.Assert.assertEquals(old, nav().openKey)
        nav().toOrBack(Route.Entry("w1")); wait() // where we came from: Back
        org.junit.Assert.assertEquals(new, nav().openKey)
        compose.onNode(androidx.compose.ui.test.hasText("Interstellar", substring = true) and androidx.compose.ui.test.hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); wait()
        org.junit.Assert.assertEquals(film, nav().openKey)
        nav().back(); wait(); nav().back(); wait()
        org.junit.Assert.assertEquals("tabs", nav().openKey)
        done()
    }

    /** A slow scroll up leaves the header away; near the top it comes in with the list; a fast one brings it back. */
    @Test
    fun headerBySpeed() {
        val s = QuickBarState(8f, 24f, 1_000f)
        s.bar = 64f; s.search = 60f
        val list = androidx.compose.foundation.lazy.LazyListState(20, 0)
        s.list = list
        fun scroll(dy: Float, every: Long) { repeat(12) { Thread.sleep(every); s.connection.onPostScroll(androidx.compose.ui.geometry.Offset(0f, dy), androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) } }
        // Not laid out yet, so it counts as the top: give it a place away from it.
        compose.setContent { androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), state = list) { items(100) { Box(Modifier.height(80.dp)) } } }
        compose.waitForIdle()
        org.junit.Assert.assertFalse(s.pinned)
        scroll(-20f, 1)
        org.junit.Assert.assertTrue("gone", s.hidden)
        org.junit.Assert.assertFalse(s.fabExpanded)
        scroll(4f, 12) // about 300 a second
        org.junit.Assert.assertTrue("still gone", s.hidden && !s.returning && !s.fabExpanded)
        scroll(60f, 12) // about 4,500
        org.junit.Assert.assertTrue("on its way back", s.returning && s.fabExpanded)
        scroll(-2f, 1)
        org.junit.Assert.assertFalse("a scroll down calls it off", s.returning)
    }

    /** 1.1.0: a swipe moves between the tabs, with their neighbours kept ready; the Watchlist asks nothing unseen. */
    @Test
    fun swipeTabs() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        TonightAsk.now = { java.time.LocalDate.now().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.TUESDAY)).plusDays(14).atTime(20, 0) }
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, ready = true) } }
        repeat(4) { settle() }
        fun on(name: String) = compose.onNode(androidx.compose.ui.test.hasText(name) and androidx.compose.ui.test.hasClickAction()).assertIsSelected()
        on("Diary")
        fun tonight() = compose.onNode(androidx.compose.ui.test.hasContentDescription("Tonight")).fetchSemanticsNode().boundsInRoot.width / d()
        val frames = mutableListOf<Pair<String, Bitmap>>()
        compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.85f, height * 0.5f)) }
        repeat(6) { i ->
            compose.onRoot().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(-width * 0.11f, 0f)) }
            compose.mainClock.advanceTimeBy(16)
            if (i % 2 == 1) frames += "held ${i + 1}" to compose.onRoot().captureToImage().asAndroidBitmap()
        }
        compose.onRoot().performTouchInput { up() }
        for (t in listOf(33L, 33L, 66L, 133L)) { compose.mainClock.advanceTimeBy(t); frames += "after" to compose.onRoot().captureToImage().asAndroidBitmap() }
        settle(); settle()
        on("Watchlist")
        org.junit.Assert.assertTrue("it asks once you're there", tonight() > 150f)
        sheet("tabs_swipe", frames)
        // Tapped, the names change weight over the same 150 ms as the pill.
        val names = mutableListOf<Pair<String, Bitmap>>()
        fun bar(label: String) { val b = compose.onRoot().captureToImage().asAndroidBitmap(); val h = (68 * d()).toInt(); names += label to Bitmap.createBitmap(b, 0, b.height - h, b.width, h) }
        bar("before"); tapTab("Diary")
        for (i in 1..7) { compose.mainClock.advanceTimeBy(32); bar("${i * 32} ms") }
        sheet("tabs_names", names)
        tapTab("Watchlist"); settle()
        // The last tab: a swipe goes no further.
        repeat(2) { compose.onRoot().performTouchInput { swipeLeft(startX = width * 0.9f, endX = width * 0.3f, durationMillis = 200) }; settle(); settle() }
        on("Watchlist")
        // While selecting, a swipe stays put.
        tapTab("Watchlist"); settle()
        compose.runOnIdle { Select.start(SELECT_WATCHLIST) }; settle()
        compose.onRoot().performTouchInput { swipeLeft(startX = width * 0.9f, endX = width * 0.3f, durationMillis = 200) }; settle()
        on("Watchlist")
        tapTab("Diary"); settle()
        org.junit.Assert.assertNull("leaving ends it", Select.scope)
        done()
    }

    @Test
    fun motionTabs() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("motion_tabs_start_dark") { RivediRoot(preview = true) }
        strip("motion_tabs_to_watchlist", listOf(0L, 16L, 33L, 50L, 66L, 83L, 100L, 150L)) { tapTab("Watchlist") }
        done()
    }

    /** One rule for every page: from a poster, a menu, a search and a card alike it slides in, and Back slides it off. */
    @Test
    fun motionPages() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("motion_start_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        val size = compose.onRoot().fetchSemanticsNode().size
        strip("motion_poster_open", pageTimes) {
            compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(size.width * 0.17f, size.height * 0.45f)) }
        }
        org.junit.Assert.assertTrue(nav().openKey.startsWith("TitlePage"))
        strip("motion_poster_back", pageTimes) { nav().back() }
        strip("motion_search_open", pageTimes) { nav().open(Route.Search(SearchFor.WATCHLIST)) }
        // Search → Log: the log slides over the search, and Back from it goes to the Watchlist, not the search.
        nav().replace(Route.Log(Fixtures.bigWatchlist.first().id))
        compose.mainClock.advanceTimeBy(1_000)
        org.junit.Assert.assertEquals(1, nav().layers.size)
        nav().back()
        compose.mainClock.advanceTimeBy(1_000)
        org.junit.Assert.assertEquals("tabs", nav().openKey)
        org.junit.Assert.assertEquals(listOf("tabs"), nav().layers.map { it.key })
        done()
    }

    /** A page you've left forgets where its list was, so opening it again starts at the top (1.0.8). */
    @Test
    fun poppedPageForgetsItsScroll() {
        big(); feedLines()
        shot("motion_lines_start_dark") { RivediRoot(preview = true) }
        nav().open(Route.AllLines)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.3f, durationMillis = 300) }
        compose.mainClock.advanceTimeBy(1_500)
        nav().open(Route.SettingsPage)
        compose.mainClock.advanceTimeBy(1_000)
        org.junit.Assert.assertTrue("kept while a page is over it", (nav().lists.get("AllLines|lines") ?: (0 to 0)) != (0 to 0))
        nav().back(); compose.mainClock.advanceTimeBy(1_000)
        nav().back(); compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        org.junit.Assert.assertNull("forgotten once it's closed", nav().lists.get("AllLines|lines"))
        done()
    }

    /** Pressed quickly, a move carries on from where things are: open, Back half way, open again, two at once. */
    @Test
    fun motionInterrupted() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("motion_interrupted_start_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        val a = Route.TitlePage(Fixtures.bigSeen[0].id)
        val b = Route.TitlePage(Fixtures.bigSeen[1].id)
        fun wait(ms: Long) = compose.mainClock.advanceTimeBy(ms)
        nav().open(a); wait(100); nav().back(); wait(60); nav().open(a); wait(100)
        nav().open(b); wait(60); nav().back(); wait(30); nav().back(); wait(30); nav().open(b); wait(1_000)
        org.junit.Assert.assertEquals(b.toString(), nav().openKey)
        org.junit.Assert.assertEquals(listOf(b.toString()), nav().layers.map { it.key })
        nav().back(); wait(50); nav().back(); wait(1_000) // one Back too many does nothing
        org.junit.Assert.assertEquals(listOf("tabs"), nav().layers.map { it.key })
        capture("motion_interrupted_end_dark")
        done()
    }

    /** Android's back swipe: the page follows the finger with the Watchlist showing under it; let go and it settles back,
     *  carry it through and it goes. */
    @Test
    fun motionBackSwipe() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("motion_swipe_start_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        nav().open(Route.TitlePage(Fixtures.bigSeen[0].id))
        compose.mainClock.advanceTimeBy(1_000)
        val swipe = kotlinx.coroutines.flow.MutableSharedFlow<androidx.activity.BackEventCompat>(replay = 1)
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate)
        fun at(p: Float) = androidx.activity.BackEventCompat(0f, 0f, p, androidx.activity.BackEventCompat.EDGE_LEFT)
        val job = scope.launch { nav().backSwipe(swipe) }
        val frames = mutableListOf<Pair<String, Bitmap>>()
        for (p in listOf(0f, 0.1f, 0.25f, 0.5f, 1f)) {
            swipe.tryEmit(at(p)); compose.mainClock.advanceTimeBy(32)
            frames += "held ${(p * 100).toInt()}%" to compose.onRoot().captureToImage().asAndroidBitmap()
        }
        job.cancel()
        compose.mainClock.advanceTimeBy(1_000)
        frames += "let go" to compose.onRoot().captureToImage().asAndroidBitmap()
        sheet("motion_back_swipe", frames)
        org.junit.Assert.assertEquals(1, nav().layers.size)
        org.junit.Assert.assertTrue(nav().openKey.startsWith("TitlePage"))
        scope.launch { nav().backSwipe(kotlinx.coroutines.flow.flowOf(at(0f), at(0.4f))) }
        compose.mainClock.advanceTimeBy(1_000)
        org.junit.Assert.assertEquals(listOf("tabs"), nav().layers.map { it.key })
        done()
    }

    /** The log's date page slides over the log, as a page does. */
    @Test
    fun motionDatePage() {
        Fixtures.seed()
        shot("motion_date_start_dark") { RivediRoot(preview = true, startRoute = Route.Log(Fixtures.dunkirk.id)) }
        strip("motion_date_open", pageTimes) {
            compose.onNode(androidx.compose.ui.test.hasText("Today", substring = true) and androidx.compose.ui.test.hasClickAction())
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        }
        compose.onNodeWithText("When did you watch it?").assertExists()
    }

    /** Tapping the open tab again takes its list, and its big title, back to the top. */
    @Test
    fun tabTappedAgain() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("tab_again_start_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.2f, durationMillis = 300) }
        compose.mainClock.advanceTimeBy(1_500)
        capture("tab_again_scrolled_dark")
        tapTab("Watchlist")
        compose.mainClock.advanceTimeBy(2_000)
        capture("tab_again_top_dark")
        done()
    }

    /** The Watchlist tab held switches between films and shows and leaves the search bar in its row; from another tab it opens on the other one. */
    @Test
    fun watchlistHeld() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); WatchlistPrefs.choose(ctx, Kind.MOVIE)
        shot("watchlist_held_start_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        val h = compose.onRoot().fetchSemanticsNode().size.height.toFloat()
        fun hold() { compose.onNode(androidx.compose.ui.test.hasText("Watchlist") and androidx.compose.ui.test.isSelectable()).performTouchInput { longClick(center) }; settle() }
        fun drag(from: Float, to: Float, ms: Long) { compose.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.4f, h * from), androidx.compose.ui.geometry.Offset(width * 0.4f, h * to), ms) }; settle() }
        fun bar() = compose.onNode(androidx.compose.ui.test.hasContentDescription("Sort, ", substring = true)).fetchSemanticsNode().positionInRoot.y / d()
        repeat(2) { drag(0.8f, 0.2f, 700) }; drag(0.4f, 0.5f, 100)
        val row = bar(); org.junit.Assert.assertEquals("in its row", 10f, row, 6f)
        hold()
        org.junit.Assert.assertEquals(Kind.TV, WatchlistPrefs.segment)
        org.junit.Assert.assertEquals("the row stays", row, bar(), 1f)
        capture("watchlist_held_dark")
        hold()
        org.junit.Assert.assertEquals(Kind.MOVIE, WatchlistPrefs.segment)
        tapTab("Watchlist"); settle(); tapTab("Watchlist"); settle()
        org.junit.Assert.assertEquals("taps only go to the top", Kind.MOVIE, WatchlistPrefs.segment)
        org.junit.Assert.assertTrue("at the top", bar() > 60f)
        tapTab("Diary"); settle(); hold()
        org.junit.Assert.assertEquals(Kind.TV, WatchlistPrefs.segment)
        compose.onNode(androidx.compose.ui.test.hasText("Watchlist") and androidx.compose.ui.test.isSelectable()).assertIsSelected()
        WatchlistPrefs.choose(ctx, Kind.MOVIE); done()
    }

    /**
     * Closed and opened again while Android still has the process: every tab starts at its top. The lists used to come
     * back part way down under a big title that was open again (the title's state goes with the screen, theirs didn't).
     */
    @Test
    fun reopenedAtTheTop() {
        big(); DiaryPrefs.set(ctx, DiarySort.DATE)
        val run = androidx.compose.runtime.mutableIntStateOf(0)
        fun bar() = compose.onNode(androidx.compose.ui.test.hasContentDescription("Sort, ", substring = true)).fetchSemanticsNode().positionInRoot.y / d()
        shot("reopened_first_dark") { androidx.compose.runtime.key(run.intValue) { RivediRoot(preview = true) } }
        val top = bar()
        repeat(2) {
            compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.2f, durationMillis = 300) }
            compose.mainClock.advanceTimeBy(1_500)
        }
        org.junit.Assert.assertTrue("scrolled away", bar() < top - 60f)
        val before = nav()
        compose.runOnUiThread { run.intValue = 1 }
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(2_000)
        capture("reopened_again_dark")
        org.junit.Assert.assertNotSame("a new screen, not the old one", before, nav())
        org.junit.Assert.assertEquals("at its top again", top, bar(), 1f)
        done()
    }

    /** 60 fps frames of [act] (plus one before it), as a sheet of whole screens and one close up around [around]. */
    private fun frameSheets(
        name: String,
        around: androidx.compose.ui.geometry.Rect,
        times: List<Long> = listOf(0L, 17L, 33L, 50L, 67L, 83L, 100L, 117L, 133L, 167L, 200L, 233L, 267L, 300L, 333L, 367L, 420L, 500L),
        act: () -> Unit,
    ) {
        val frames = mutableListOf<Pair<Long, Bitmap>>()
        frames += -1L to compose.onRoot().captureToImage().asAndroidBitmap()
        act()
        var at = 0L
        times.forEach { t ->
            compose.mainClock.advanceTimeBy(t - at); at = t
            frames += t to compose.onRoot().captureToImage().asAndroidBitmap()
        }
        fun sheet(file: String, crop: android.graphics.Rect, scale: Float) {
            val w = (crop.width() * scale).toInt()
            val h = (crop.height() * scale).toInt()
            val gap = 12
            val head = 54
            val cols = 5
            val rows = (frames.size + cols - 1) / cols
            val sheet = Bitmap.createBitmap(cols * (w + gap) + gap, rows * (h + head + gap) + gap, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(sheet)
            c.drawColor(android.graphics.Color.rgb(60, 60, 60))
            val text = android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 34f; isAntiAlias = true }
            frames.forEachIndexed { i, (t, b) ->
                val x = gap + (i % cols) * (w + gap)
                val y = gap + (i / cols) * (h + head + gap)
                c.drawText(if (t < 0) "before" else "$t ms", x.toFloat(), y + 40f, text)
                c.drawBitmap(b, crop, android.graphics.Rect(x, y + head, x + w, y + head + h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            }
            File(out, "$file.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val full = frames.first().second
        sheet("${name}_frames", android.graphics.Rect(0, 0, full.width, full.height), 1f / 3f)
        val pad = (around.width * 0.3f).toInt()
        val crop = android.graphics.Rect(
            (around.left.toInt() - pad).coerceAtLeast(0), (around.top.toInt() - pad).coerceAtLeast(0),
            (around.right.toInt() + pad).coerceAtMost(full.width), (around.bottom.toInt() + pad).coerceAtMost(full.height),
        )
        sheet("${name}_closeup", crop, 0.5f)
        compose.mainClock.advanceTimeBy(1_000)
    }

    /** Tapping what you held closes the menu and opens nothing (1.1.0): a Gallery poster and a Diary row. */
    @Test
    fun heldTapCloses() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW); compose.mainClock.autoAdvance = false
        val tab = androidx.compose.runtime.mutableStateOf(Tab.WATCHLIST)
        compose.setContent { RivediTheme { androidx.compose.runtime.key(tab.value) { RivediRoot(preview = true, startTab = tab.value) } } }
        val d = ctx.resources.displayMetrics.density
        listOf(Tab.WATCHLIST to 450f, Tab.DIARY to 690f).forEach { (t, y) ->
            compose.runOnUiThread { tab.value = t }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(1_500)
            val open = nav().openKey
            compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(80f * d, y * d)) }
            compose.mainClock.advanceTimeBy(1_000)
            val held = nav().peek
            org.junit.Assert.assertNotNull("$t: held", held)
            compose.onRoot().performTouchInput { click(held!!.from.center) }
            compose.mainClock.advanceTimeBy(1_000)
            org.junit.Assert.assertNull("$t: closed", nav().peek)
            org.junit.Assert.assertEquals("$t: nothing opened", open, nav().openKey)
        }
        done()
    }

    /** Opening a lifted Gallery poster (1.0.8): the page slides in while the lift settles back under it. */
    @Test
    fun galleryLiftOpen() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("gallery_lift_open_start_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(80f * d, 350f * d)) }
        compose.mainClock.advanceTimeBy(1_000)
        val spec = nav().peek!!
        val name = compose.onAllNodes(androidx.compose.ui.test.hasText(spec.title.name)).fetchSemanticsNodes().map { it.boundsInRoot }.first { it.width > 0f && !spec.from.contains(it.center) }
        strip("gallery_lift_open", pageTimes) {
            compose.onRoot().performTouchInput { click(name.center) }
        }
        org.junit.Assert.assertNull("the lift is gone once the page is in", nav().peek)
        done()
    }

    /**
     * 1.0.3 (the owner): a long-press on a Gallery tile under the Add button. The tile slides out from behind the
     * button; the button stays sharp, with its shadow, in front of it until the tile is clear, then joins the blur.
     * 60 fps frames of the lift, then of the close.
     */
    @Test
    fun galleryLiftUnderFab() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW)
        shot("gallery_lift_fab_start_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        val size = compose.onRoot().fetchSemanticsNode().size
        val w = size.width.toFloat(); val h = size.height.toFloat()
        val corner = androidx.compose.ui.geometry.Rect(w * 0.4f, h * 0.45f, w, h)
        frameSheets("gallery_lift_fab", corner) {
            compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(w * 0.83f, h * 0.84f)) }
        }
        compose.mainClock.advanceTimeBy(1_000)
        // A tap on the dimmed screen above everything closes it.
        frameSheets("gallery_lift_fab_close", corner) { compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.03f)) } }
        nav().peek = null
        done()
    }
}
