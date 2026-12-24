package dev.savar.rivedi

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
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

    /** Each shot starts at the top: list positions kept between pages (0.81) aren't kept between tests. */
    @org.junit.Before fun freshLists() = ListMemory.clear()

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
        compose.onRoot().performTouchInput { swipeDown(startY = bottom * 0.5f, endY = bottom * 0.62f, durationMillis = 300) }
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

    /** One memo whose transcript isn't in Thoughts (0.74): offered folded; opened, tidied at full width. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun titleTranscript() {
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
        compose.setContent { RivediTheme { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.interstellar.id)) } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onAllNodesWithText("Transcript", useUnmergedTree = true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File(out, "title_transcript_dark.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2400dp-xxhdpi")
    fun titleLongWatch() { longWatch(); shot("title_long_dark") { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.interstellar.id)) } }

    /** The entry page (0.94.35): the title page's language for one watch, long and plain. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun entryPage() { longWatch(); shot("entry_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w1")) } }

    @Test fun entryPageScrolled() { longWatch(); shotScrolledBack("entry_scrolled_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w1")) } }

    @Test fun entryPageBare() { Fixtures.seed(); shot("entry_bare_dark") { RivediRoot(preview = true, startRoute = Route.Entry("w0")) } }

    @Test fun titleScrolled() { longWatch(); shotScrolledBack("title_scrolled_dark") { RivediRoot(preview = true, startRoute = Route.TitlePage(Fixtures.interstellar.id)) } }

    /** The search bar back after scrolling up (0.43: its padding under the collapsed bar). */
    @Test fun bigDiaryScrolledBack() { big(); shotScrolledBack("big_diary_scrolled_back_dark") { RivediRoot(preview = true) }; done() }

    @Test fun bigWatchlistScrolledBack() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST)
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

    @Test fun diaryCompact() {
        Fixtures.seed()
        DiaryPrefs.reset(); DiaryPrefs.set(ctx, view = DiaryView.LIST)
        shot("diary_compact_dark") { RivediRoot(preview = true) }
        DiaryPrefs.reset()
    }

    @Test fun diaryPostersRating() {
        Fixtures.seed()
        DiaryPrefs.reset(); DiaryPrefs.set(ctx, DiarySort.RATING, DiaryView.GALLERY)
        shot("diary_posters_rating_dark") { RivediRoot(preview = true) }
        DiaryPrefs.reset()
    }

    // The browsing screens with a lived-in journal (45 to watch, two years of diary) and stand-in posters.
    private val posters = HashMap<String, Bitmap>()
    private fun big() {
        Fixtures.seedBig()
        Images.fake = { url -> posters.getOrPut(url) { fakePoster(url) } }
        DiaryPrefs.reset(); SpotPrefs.reset()
        WatchlistPrefs.query = ""; WatchlistPrefs.picks = emptyMap(); WatchlistPrefs.segment = Kind.MOVIE
        ctx.getSharedPreferences("folds", Context.MODE_PRIVATE).edit().clear().commit()
    }
    private fun done() { Images.fake = null; DiaryPrefs.reset(); Imdb.ratings.clear(); LinesPrefs.query = ""; LinesPrefs.view = 0; LinesPrefs.shuffled = false }
    private fun nav() = lastNav!!

    @Test fun bigDiary() { big(); shot("big_diary_dark") { RivediRoot(preview = true) }; done() }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2400dp-xxhdpi")
    fun bigDiaryTall() { big(); shot("big_diary_tall_dark", black = true) { RivediRoot(preview = true) }; done() }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun bigDiaryCompact() { big(); DiaryPrefs.set(ctx, view = DiaryView.LIST); shot("big_diary_list_dark") { RivediRoot(preview = true) }; done() }

    /** The top of the Diary with the card slot and Watching (0.79): even gaps from the search bar down. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1200dp-xxhdpi")
    fun bigDiaryCardCompact() {
        big(); pending(); DiaryPrefs.set(ctx, view = DiaryView.LIST)
        shot("big_diary_card_list_dark") { RivediRoot(preview = true) }; done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1200dp-xxhdpi")
    fun bigDiaryCardPosters() {
        big(); pending(); DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.GALLERY)
        shot("big_diary_card_posters_dark") { RivediRoot(preview = true) }; done()
    }

    /**
     * The List view (0.82) through a busy month (10+ entries, some unrated, a show in full and one season of another),
     * a sparse one, and watches with no date, beside the Watchlist's List.
     */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h3200dp-xxhdpi")
    fun bigDiaryListBusy() {
        big(); DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.LIST); busy()
        shot("big_diary_list_busy_dark") { RivediRoot(preview = true) }; done()
    }

    /** Posters by year (0.90) through the same busy month, year-only watches and undated ones. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h4000dp-xxhdpi")
    fun bigDiaryPostersBusy() {
        big(); DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.GALLERY); busy()
        val films = Store.titles.values.filter { it.kind == Kind.MOVIE && !it.deleted }.drop(9).take(2)
        films.forEachIndexed { i, t -> Store.saveWatch(Watch(id = "yearOnly$i", titleId = t.id, day = java.time.LocalDate.of(2025, 1, 1).toEpochDay(), precision = Precision.YEAR)) }
        shot("big_diary_posters_busy_dark") { RivediRoot(preview = true) }; done()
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
    @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun bigDiaryCompactRating() { big(); DiaryPrefs.set(ctx, DiarySort.RATING, DiaryView.LIST); shot("big_diary_list_rating_dark") { RivediRoot(preview = true) }; done() }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun bigDiaryPosters() { big(); DiaryPrefs.set(ctx, DiarySort.RATING, DiaryView.GALLERY); shot("big_diary_posters_rating_dark") { RivediRoot(preview = true) }; done() }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun bigDiaryPostersDate() { big(); DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.GALLERY); shot("big_diary_posters_date_dark") { RivediRoot(preview = true) }; done() }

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

    /** Tonight with Shows (0.76): what you're watching first, at its next episode, then unstarted shows. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigTonightShows() {
        big(); ExplorePrefs.reset(); ExplorePrefs.kind = Kind.TV
        shot("big_tonight_shows_dark") { RivediRoot(preview = true, startRoute = Route.Tonight) }
        ExplorePrefs.reset(); done()
    }

    /** The Watchlist's Shows segment (0.76); Films is the default in the other watchlist shots. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigWatchlistShows() {
        big(); WatchlistPrefs.segment = Kind.TV; WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST)
        shot("big_watchlist_shows_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        WatchlistPrefs.segment = Kind.MOVIE; done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigWatchlistFilms() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST)
        shot("big_watchlist_films_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        done()
    }

    /** Posters views (0.78): headings flush with the first poster column, the pill at the inset. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigWatchlistFilmsPosters() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        shot("big_watchlist_films_posters_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST); done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigWatchlistShowsPosters() {
        big(); WatchlistPrefs.segment = Kind.TV; WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        shot("big_watchlist_shows_posters_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST); WatchlistPrefs.segment = Kind.MOVIE; done()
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
        big(); DiaryPrefs.set(ctx, view = DiaryView.LIST)
        Select.start(SELECT_DIARY)
        Store.diary().filter { !it.watching }.sortedByDescending { it.day }.take(3).forEach { Select.toggle("d:" + it.id) }
        shot("big_diary_selecting_dark") { RivediRoot(preview = true) }
        Select.end(); done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
    fun bigWatchlistSelectingPosters() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        Select.start(SELECT_WATCHLIST)
        Store.watchlist().filter { it.kind == Kind.MOVIE }.take(2).forEach { Select.toggle("t:" + it.id) }
        shot("big_watchlist_selecting_posters_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        Select.end(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST); done()
    }

    // ---------- 0.94.9: Films | Shows as pinned tabs over a pager ----------

    private fun watchlistRoot() {
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun capture(name: String) =
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    /** The expanded header: large title, search bar, the tabs under it. Then collapsed: the tabs pinned under the bar. */
    @Test
    fun watchlistTabsHeader() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST)
        watchlistRoot()
        capture("watchlist_tabs_expanded_dark")
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { swipeUp(startY = 800f * d, endY = 250f * d, durationMillis = 500) }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNode(androidx.compose.ui.test.hasText("Shows")).assertExists()
        capture("watchlist_tabs_collapsed_dark")
        // 0.94.12: mid-list, a quick scroll back up brings the search bar back and pushes the tabs down over the
        // posters: they must stay solid, nothing showing through.
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().performTouchInput { swipeUp(startY = 800f * d, endY = 150f * d, durationMillis = 400) }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onRoot().performTouchInput { swipeDown(startY = 300f * d, endY = 420f * d, durationMillis = 80) }
        compose.mainClock.advanceTimeBy(2_000)
        capture("watchlist_tabs_midlist_dark")
        done()
    }

    /** Swipe the content sideways to Shows and back (List and Gallery); tap a tab to go to it. Each page keeps its place. */
    @Test
    fun watchlistTabsSwipe() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        watchlistRoot()
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { swipeLeft(startX = 380f * d, endX = 40f * d, durationMillis = 300) }
        compose.mainClock.advanceTimeBy(1_500)
        org.junit.Assert.assertEquals(Kind.TV, WatchlistPrefs.segment)
        capture("watchlist_tabs_shows_gallery_dark")
        compose.onRoot().performTouchInput { swipeRight(startX = 40f * d, endX = 380f * d, durationMillis = 300) }
        compose.mainClock.advanceTimeBy(1_500)
        org.junit.Assert.assertEquals(Kind.MOVIE, WatchlistPrefs.segment)
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST)
        compose.mainClock.advanceTimeBy(500)
        // 0.94.17: at the top, a tap on a word switches; tap back.
        compose.onNode(androidx.compose.ui.test.hasText("Shows")).performTouchInput { click() }
        compose.mainClock.advanceTimeBy(1_500)
        org.junit.Assert.assertEquals(Kind.TV, WatchlistPrefs.segment)
        capture("watchlist_switch_shows_top_dark")
        compose.onNode(androidx.compose.ui.test.hasText("Films")).performTouchInput { click() }
        compose.mainClock.advanceTimeBy(1_500)
        org.junit.Assert.assertEquals(Kind.MOVIE, WatchlistPrefs.segment)
        // Films scrolled down (the line has scrolled away); a swipe to Shows: the collapsed bar says "Shows" and Shows
        // lines up under it (0.94.14). Swipe back: Films is where it was, the bar says "Films".
        compose.onRoot().performTouchInput { swipeUp(startY = 800f * d, endY = 400f * d, durationMillis = 500) }
        compose.mainClock.advanceTimeBy(1_500)
        compose.onRoot().performTouchInput { swipeLeft(startX = 380f * d, endX = 40f * d, durationMillis = 300) }
        compose.mainClock.advanceTimeBy(1_500)
        org.junit.Assert.assertEquals(Kind.TV, WatchlistPrefs.segment)
        capture("watchlist_tabs_to_shows_dark")
        compose.onRoot().performTouchInput { swipeRight(startX = 40f * d, endX = 380f * d, durationMillis = 300) }
        compose.mainClock.advanceTimeBy(1_500)
        org.junit.Assert.assertEquals(Kind.MOVIE, WatchlistPrefs.segment)
        capture("watchlist_tabs_back_dark")
        WatchlistPrefs.segment = Kind.MOVIE; done()
    }

    /**
     * 0.95.17: the Films | Shows pill rides in the search bar. Frames at 60 fps (16 ms apart) of a finger dragging from
     * Films, scrolled down with the bar brought back, to Shows at its top, then letting go; and of a tap on Shows from
     * the top. The pill stays put while its thumb follows the finger; the lists move under it.
     */
    @Test
    fun watchlistPillFrames() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST)
        watchlistRoot()
        capture("watchlist_pill_top_dark")
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { swipeUp(startY = 800f * d, endY = 250f * d, durationMillis = 500) }
        compose.mainClock.advanceTimeBy(2_000)
        // A slow scroll back up brings the bar (and the pill) back 1:1, the list stays mid-way.
        compose.onRoot().performTouchInput { swipeDown(startY = 400f * d, endY = 520f * d, durationMillis = 600) }
        compose.mainClock.advanceTimeBy(2_000)
        capture("watchlist_pill_midlist_dark")
        val frames = mutableListOf<Pair<String, Bitmap>>()
        fun grab(label: String) { frames += label to compose.onRoot().captureToImage().asAndroidBitmap() }
        grab("0")
        compose.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(360f * d, 600f * d)) }
        compose.mainClock.advanceTimeByFrame()
        for (k in 1..12) {
            compose.onRoot().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(-24f * d, 0f), delayMillis = 16) }
            compose.mainClock.advanceTimeByFrame()
            if (k % 2 == 0) grab("${k * 16}")
        }
        compose.onRoot().performTouchInput { up() }
        for (k in 1..16) {
            compose.mainClock.advanceTimeByFrame()
            if (k % 3 == 0) grab("up+${k * 16}")
        }
        compose.mainClock.advanceTimeBy(1_500)
        grab("settled")
        org.junit.Assert.assertEquals(Kind.TV, WatchlistPrefs.segment)
        sheet("watchlist_pill_swipe_frames", frames)
        capture("watchlist_pill_shows_dark")
        // Back to Films at the top, then a tap on Shows: the thumb slides with the pages.
        compose.onNode(androidx.compose.ui.test.hasText("Films") and androidx.compose.ui.test.hasClickAction()).performTouchInput { click() }
        compose.mainClock.advanceTimeBy(1_500)
        compose.onRoot().performTouchInput { swipeDown(startY = 300f * d, endY = 900f * d, durationMillis = 200) }
        compose.mainClock.advanceTimeBy(2_000)
        val tap = mutableListOf<Pair<String, Bitmap>>()
        compose.onNode(androidx.compose.ui.test.hasText("Shows") and androidx.compose.ui.test.hasClickAction()).performTouchInput { click() }
        for (k in 0..10) {
            tap += "${k * 32}" to compose.onRoot().captureToImage().asAndroidBitmap()
            compose.mainClock.advanceTimeByFrame(); compose.mainClock.advanceTimeByFrame()
        }
        sheet("watchlist_pill_tap_frames", tap)
        WatchlistPrefs.segment = Kind.MOVIE; done()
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

    /** Searching on Films for something only a show matches: the counts follow, Films stays, with its no-matches line. */
    @Test
    fun watchlistTabsSearch() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST)
        WatchlistPrefs.query = "Mourinho"
        watchlistRoot()
        org.junit.Assert.assertEquals(Kind.MOVIE, WatchlistPrefs.segment)
        capture("watchlist_tabs_search_dark")
        WatchlistPrefs.query = ""; done()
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
        big(); ExplorePrefs.reset(); ExplorePrefs.pool = Pool.SEEN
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
        shot("big_rewind_dark") { RivediRoot(preview = true, startTab = Tab.REWIND) }
        done()
    }

    /** The whole of Rewind in one tall shot: the taste card, its tiles, how you watch, your rhythm, watchlist and voice. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h4400dp-xxhdpi")
    fun bigRewindWhole() {
        rewindSeed()
        shot("big_rewind_whole_dark") { RivediRoot(preview = true, startTab = Tab.REWIND) }
        done()
    }

    /** All time: the years as bars, every section counting everything. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h4400dp-xxhdpi")
    fun bigRewindAllTime() {
        rewindSeed(); InsightPrefs.span = Span.ALL
        shot("big_rewind_alltime_dark") { RivediRoot(preview = true, startTab = Tab.REWIND) }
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

    /** A detail page as a story card (0.94.60). */
    @Test
    fun detailCards() {
        rewindSeed()
        val input = insightInput(Span.YEAR)
        for (id in listOf("crowd", "genre")) {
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
        LinesPrefs.seed = 3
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

    @Test fun rewindEmpty() {
        Fixtures.seed(); Store.seed(emptyList(), emptyList())
        shot("rewind_empty_dark") { RivediRoot(preview = true, startTab = Tab.REWIND) }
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
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST)
        shot("big_watchlist_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }; done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
    fun bigWatchlistTitles() {
        big(); WatchlistPrefs.set(ctx, ListSort.IMDB, ListView.LIST)
        shot("big_watchlist_list_top_dark", black = true) { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }; done()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun bigDiaryGallery() {
        big(); DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.GALLERY)
        shot("big_diary_gallery_dark") { RivediRoot(preview = true) }
        DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.LIST); done()
    }

    /** 0.93.1: hiding the card shows a message at the bottom, the Log button risen above it. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h900dp-xxhdpi")
    fun snackbarLift() {
        big(); pending(); DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.LIST)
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

    /** 0.93.1: long-press a poster in the Diary's Gallery opens the peek card. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h1800dp-xxhdpi")
    fun galleryPeek() {
        big(); DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.GALLERY)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(78f * d, 330f * d)) }
        // Mid-flight (0.93.2): the poster on its way out of the wall.
        compose.mainClock.advanceTimeBy(140)
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "gallery_peek_mid_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        compose.mainClock.advanceTimeBy(1_000)
        // The first poster is a rewatch of Interstellar.
        compose.onNode(androidx.compose.ui.test.hasText("Rewatch", substring = true)).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "gallery_peek_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.LIST); done()
    }

    /** Long-press on a Diary List row (0.93.11): the row lifts and the same window opens. */
    @Test
    fun diaryRowPeek() {
        big(); DiaryPrefs.set(ctx, DiarySort.RATING, DiaryView.LIST)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        // Oppenheimer's row, by rating.
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(200f * d, 690f * d)) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNode(androidx.compose.ui.test.hasText("Delete")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "diary_row_peek_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.LIST); done()
    }

    /** A show lifted from the Diary's Gallery (0.93.7): long lines get the card's full width. */
    @Test
    fun galleryPeekShow() {
        big(); DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.GALLERY)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(77f * d, 490f * d)) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "gallery_peek_show_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.LIST); done()
    }

    /** 0.94.31: long-press on a Watchlist List row gets the Diary's action pill (Pin · Log · Remove). */
    @Test
    fun watchlistRowPeek() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(200f * d, 450f * d)) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onNode(androidx.compose.ui.test.hasText("Remove")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "watchlist_row_peek_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        done()
    }

    /** The Watchlist's lifted card (0.93.6): details in the card, Pin / Remove in the menu under it. */
    @Test
    fun watchlistPeek() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(80f * d, 350f * d)) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onNode(androidx.compose.ui.test.hasText("Remove")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "watchlist_peek_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST); done()
    }

    @Test fun bigWatchlistGallery() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        shot("big_watchlist_gallery_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST); done()
    }

    @Test fun bigWatchlistImdb() {
        big(); WatchlistPrefs.set(ctx, ListSort.IMDB, ListView.LIST)
        shot("big_watchlist_imdb_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST); done()
    }

    @Test fun bigWatchlistGrid() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_OLD, ListView.GALLERY)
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
        shot("big_year_dark") { RivediRoot(preview = true, startRoute = Route.YearPage(java.time.LocalDate.now().year)) }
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
        shot("rewind_restoring_dark") { RivediRoot(preview = true, startTab = Tab.REWIND) }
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
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        shot("watchlist_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
    }

    @Test fun watchlistList() {
        Fixtures.seed()
        WatchlistPrefs.query = ""; WatchlistPrefs.picks = emptyMap()
        WatchlistPrefs.set(ctx, ListSort.ADDED_OLD, ListView.LIST)
        shot("watchlist_list_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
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
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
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
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST); done()
    }

    /** 0.94.4: a Gallery poster half under the tab bar slides up into view, its window above it, nothing cut off. */
    @Test
    fun galleryPeekBottomEdge() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(200f * d, 845f * d)) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onNode(androidx.compose.ui.test.hasText("Remove")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "gallery_peek_bottom_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST); done()
    }

    /** 0.94.27: the top-centre poster of an unscrolled Watchlist stays put, its window below it. */
    @Test
    fun galleryPeekTopUnscrolled() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true, startTab = Tab.WATCHLIST) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(205f * d, 300f * d)) }
        compose.mainClock.advanceTimeBy(1_200)
        compose.onNode(androidx.compose.ui.test.hasText("Remove")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "gallery_peek_top_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST); done()
    }

    /** 0.94.24: a Gallery poster behind the floating button moves up clear of it, its window right above it. */
    @Test
    fun galleryPeekUnderFab() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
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
        WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.LIST); done()
    }

    /** The Diary row's action pill on the bottom-most row: the row slides up clear of the tab bar, the pill above it. */
    @Test
    fun diaryPillBottom() {
        big(); DiaryPrefs.set(ctx, DiarySort.RATING, DiaryView.LIST)
        ThemePrefs.force(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { RivediTheme { RivediRoot(preview = true) } }
        compose.mainClock.advanceTimeBy(1_000)
        val d = ctx.resources.displayMetrics.density
        // Just above the tab bar: the row there is partly under it.
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(200f * d, 845f * d)) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNode(androidx.compose.ui.test.hasText("Delete")).assertExists()
        compose.onRoot().captureToImage().asAndroidBitmap().let { b -> File(out, "diary_pill_bottom_dark.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.LIST); done()
    }

    /** The top-most visible Diary row, scrolled under the bar: the pill goes below it, or the row slides down. */
    @Test
    fun diaryPillTop() {
        big(); DiaryPrefs.set(ctx, DiarySort.RATING, DiaryView.LIST)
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
        DiaryPrefs.set(ctx, DiarySort.DATE, DiaryView.LIST); done()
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

    private val pageTimes = listOf(16L, 48L, 80L, 112L, 144L, 176L, 224L, 272L, 336L, 420L)

    private fun tapText(text: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(text) and androidx.compose.ui.test.hasClickAction())[0]
        .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)

    @Test
    fun motionTabs() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        shot("motion_tabs_start_dark") { RivediRoot(preview = true) }
        strip("motion_tabs_to_watchlist", listOf(0L, 16L, 33L, 50L, 66L, 83L, 100L, 150L)) { tapText("Watchlist") }
        done()
    }

    /** One rule for every page: from a poster, a menu, a search and a card alike it slides in, and Back slides it off. */
    @Test
    fun motionPages() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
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
        shot("motion_lines_start_dark") { RivediRoot(preview = true, startTab = Tab.REWIND) }
        nav().open(Route.AllLines)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.3f, durationMillis = 300) }
        compose.mainClock.advanceTimeBy(1_500)
        nav().open(Route.SettingsPage)
        compose.mainClock.advanceTimeBy(1_000)
        org.junit.Assert.assertTrue("kept while a page is over it", (ListMemory.get("AllLines|lines") ?: (0 to 0)) != (0 to 0))
        nav().back(); compose.mainClock.advanceTimeBy(1_000)
        nav().back(); compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        org.junit.Assert.assertNull("forgotten once it's closed", ListMemory.get("AllLines|lines"))
        done()
    }

    /** Pressed quickly, a move carries on from where things are: open, Back half way, open again, two at once. */
    @Test
    fun motionInterrupted() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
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
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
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
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        shot("tab_again_start_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.2f, durationMillis = 300) }
        compose.mainClock.advanceTimeBy(1_500)
        capture("tab_again_scrolled_dark")
        tapText("Watchlist")
        compose.mainClock.advanceTimeBy(2_000)
        capture("tab_again_top_dark")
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

    /** Opening a lifted Gallery poster (1.0.8): the page slides in while the lift settles back under it. */
    @Test
    fun galleryLiftOpen() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        shot("gallery_lift_open_start_dark") { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
        val d = ctx.resources.displayMetrics.density
        compose.onRoot().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(80f * d, 350f * d)) }
        compose.mainClock.advanceTimeBy(1_000)
        val spec = nav().peek!!
        strip("gallery_lift_open", pageTimes) {
            compose.onRoot().performTouchInput { click(spec.from.center) }
        }
        org.junit.Assert.assertNull("the lift is gone once the page is in", nav().peek)
        done()
    }

    // ---------- 1.0.3: the Films | Shows switch apart from the search bar ----------

    /** Films | Shows with its coral bar, and the tab bar without a mark (1.0.5), in Pure black and dark; Shows too. */
    private fun switchBar(black: Boolean) {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
        val name = "watchlist_switch_${if (black) "black" else "dark"}"
        try {
            shot(name, black) { RivediRoot(preview = true, startTab = Tab.WATCHLIST) }
            compose.onNode(androidx.compose.ui.test.hasText("Shows")).performTouchInput { click() }
            compose.mainClock.advanceTimeBy(1_500)
            capture("${name}_shows")
        } finally {
            WatchlistPrefs.segment = Kind.MOVIE; done()
        }
    }

    @Test fun watchlistSwitchBlack() = switchBar(true)
    @Test fun watchlistSwitchDark() = switchBar(false)

    /**
     * 1.0.3 (the owner): a long-press on a Gallery tile under the Add button. The tile slides out from behind the
     * button; the button stays sharp, with its shadow, in front of it until the tile is clear, then joins the blur.
     * 60 fps frames of the lift, then of the close.
     */
    @Test
    fun galleryLiftUnderFab() {
        big(); WatchlistPrefs.set(ctx, ListSort.ADDED_NEW, ListView.GALLERY)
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
