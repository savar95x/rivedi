# Rivedi: handoff for AI agents

Android **watch journal** for films and shows: a watchlist, a diary of every watch with private voice and text
thoughts, one headline score, and story cards that announce a watch without revealing the review. Kotlin + Compose,
package `dev.savar.rivedi`, minSdk 29 · targetSdk 36 · compileSdk 37. Owner: Savar Verma (GitHub `savar95x`), daily
driver **OnePlus 13s, OxygenOS 16**, IST. Personal use. Siblings with the same conventions: `savar95x/regista`
(template for this repo), `savar95x/hiatus`, `savar95x/minutia`, `savar95x/aria-player`.

**This file is how things are now.** Looks are in `DESIGN.md`. The reasons, the versions and everything that was tried
are in `docs/history/` (`handoff-1.0.9.md`, `design-1.0.9.md`) and `CHANGELOG.md`: search there before redesigning
something or when a choice looks odd. Where history disagrees with this file or `DESIGN.md`, history loses. Keep it that
way: when something changes, rewrite the line here; don't append its story.

## Golden rules
1. **Never change the signing key or `applicationId` (`dev.savar.rivedi`):** installed copies couldn't update. The key
   (alias `rivedi`, SHA-1 `93:36:A0:CC:FF:6C:49:78:22:9B:F2:17:D5:3A:2D:F5:7E:15:DD:FF`) lives only with the owner and in
   the Actions secrets `RIVEDI_KEYSTORE_BASE64`, `RIVEDI_KEYSTORE_PASSWORD`, `RIVEDI_KEY_ALIAS`, `RIVEDI_KEY_PASSWORD`.
   `build.yml` fails an APK signed with anything else. Never commit a keystore or a password.
2. **Every shipped change = version bump (`version.properties`) + `CHANGELOG.md` entry in the same push.** CI publishes
   `Rivedi-X.Y.Z.apk` when the tag doesn't exist yet; otherwise it only build-checks. **Bump PATCH for every ordinary
   release;** MINOR only for a big redesign, and only when the owner says so. MINOR and PATCH are capped at 99. Keep the
   changelog's `## [x.y.z] - date` + `- ` shape: the app's What's new page parses it.
3. **Commit as** `Savar Verma <102670483+savar95x@users.noreply.github.com>`.
4. **Reviews are private.** No review text on any card, except a line the owner chose to share. The journal and its audio
   go only to the user's own Google Drive app folder (opt-in, `drive.appdata`) or their backup zip. Never to a server the
   developer controls. Supabase sync was removed: don't bring it back.
5. **The headline score is the rating, and nothing is averaged.** The first score in `Axes` (Overall) is what the Diary
   sorts by, in `Band`s: 9+ Goated, 8+ Great, 7.5+ Good, 7+ Worth it, under 7 Not for me, else unrated. Scores are 0.0–10.0,
   stored as Int tenths (missing = unrated, never 0), shown with one decimal, except a perfect score, which reads
   "10" (the owner's choice, not a bug). Every score goes through `Scores.text`. No averaged score anywhere, no big
   standalone number (the ending page aside), no verdict tiers (an old file's `"tier"` is ignored). **Memorable** is how memorable a film was,
   not a rescore: never compare it with Overall.
6. **One view and at most 3 sorts per screen,** and every option must serve a real job. Most people never change the
   default, so the default is the design. Don't add views, sorts or filters. **The Watchlist is about the films, so it's
   a wall of posters; the Diary is about you, so it's a list that says what you scored and how much you said.** Films and shows never share a watchlist.
7. **Minimal: only what makes the app useful.** Material 3 Expressive, minimal copy, and `DESIGN.md` on every change.
8. **Don't claim it works on a phone** unless you ran it there (Rivedi Dev over adb). Otherwise ask for screenshots.

## Working here
Pull `main` first. **Is there an Android SDK (`local.properties` with `sdk.dir`, git-ignored)?**
- **Yes, his laptop: try it in Rivedi Dev, release once he likes it.** `scripts/dev.sh` builds the `dev` build type and
  installs it over Wi-Fi or USB (`--build` only builds). Dev is the release build (R8) as `dev.savar.rivedi.dev`, with
  its own icon, shortcuts (`app/src/dev/res`: a change to `res/xml/shortcuts.xml` goes there too) and data, no updater,
  and no Drive. Never publish it, and never uninstall the real Rivedi: that deletes its journal. Run the tests a change
  touches (`:app:testDebugUnitTest --tests '…'`) and all of them before a release. Gradle peaks near 9 GB on a 15 GB
  laptop with no swap: never two runs at once, `gradle --stop` when done. No wrapper in the repo; the script finds the
  Gradle in `~/.gradle/wrapper/dists`.
- **No (his phone chats): GitHub Actions is the compiler.** Commit and push to `main`. `screenshots.yml` runs the tests,
  renders screens and force-pushes PNGs, `gradle.log` and test XML to the tag `shots`; `scripts/shots.sh` waits for it and
  prints compile errors and failing tests. A failed release build pushes its log to the tag `ci-log`
  (`git fetch origin refs/tags/ci-log`).

**One branch, `main`.** Don't create others; if a risky experiment truly needs one, delete it once merged or dropped.
Toolchain, copied from Regista: AGP 9.5.1, Compose compiler plugin 2.4.21, BOM 2026.09.00, material3 pinned to
1.5.0-alpha27 for the Expressive APIs.

## Architecture (`app/src/main/java/dev/savar/rivedi`)
Folders by area, all in `package dev.savar.rivedi`. `logic/` is pure and tested. `MainActivity.kt` holds the tabs and the
route stack (`Route`, `Nav`, `LocalNav`); `Updater.kt` updates from GitHub Releases.

**`data/`**
- `Model.kt`: `Title` (id `wd:<QID>` / `custom:<uuid>`), `Watch` (one sitting; a rewatch is a new watch), `Memo`, `Line`,
  `Axes`, `HowWatched`, JSON. **Option keys in `Opts` are frozen: never change one.** Every older format must load and
  round-trip untouched (`ModelTest`), and old values stay in the files and in Export even where the UI no longer shows
  them. Reading, and background fills (glow, runtimes, episodes, posters), never bump `updatedAt`, or Drive re-uploads.
- `Store.kt`: all state as Compose state in `files/journal.json`. Deletes are tombstones so they sync; `merge()` is last
  write wins per item, memos unioned. `putTitle` keeps lines through refreshes.
- **The bin** (`Bin`, `Store.bin…`): a user's delete or remove always goes through `binWatches`, `binTitle` or `unlist`,
  with Undo, and is purged after 30 days. `deleteWatch`, `deleteTitle` and `setWatchlist(false)` are only the bin's own
  "for good" and undo paths. Every read hides what's `gone`.
- `Drive.kt`: all sync, one JSON file per title and watch beside the memo audio, a local index, incremental listings.
  `Restore.kt`: the first-restore screen shows only when this phone has nothing and Drive has files, never from a guess.
- `Backup.kt` zip, merged on import. `Export.kt`: schema in `docs/export-schema.md`; bump `Export.SCHEMA` on breaking changes.

**`sources/`**
- `Wiki.kt`: film and show data from Wikipedia and Wikidata, no key. Search merges several queries and ranks by
  `similarity` + `popularity`, tuned on ~45 real queries with typos: re-test live before changing weights. Bump
  `DETAILS_V` to refresh old titles once.
- `Maze.kt`: TVmaze, shows only (posters, runs, average episode length, cast). CC BY-SA: Settings → About must keep its
  credit and link. `Imdb.kt`: weekly ratings file, unmetered networks unless "Use mobile data" is on (`Net.mobileData`).
- `Extras.kt`: ratings, trailer, cast (3 names shown). Rivedi is a logger: **no plot, premise, tagline, crew, awards or
  more-by.** No TMDB or iTunes (terms).
- `HiresV1.kt`: temporary IMDb posters, **not for a public release**; removal steps are in its header.

**`audio/`**
- `Voice.kt`: recorder, transcriber (on-device when the phone has the language, else online; told the film's, director's and
  cast's names), player. It fails soft: the memo is always saved. `OggPack.kt` packs memos into `.opus`; older `.ogg` and `.m4a` still play.
- `Waves.kt`: `Brand` colours, waveforms, memo players. `HoldToSay.kt`: speech for a line, no recording kept.
- `Parakeet.kt`: NVIDIA's Parakeet through sherpa-onnx, English only, all on the phone. **The owner's trial beside Google's
  recognizer (Settings → Speech to text; Google stays the default):** he'll say which he prefers. Android's downloader
  fetches the model (482 MB, 660 unpacked) from the sherpa-onnx project's GitHub, checked against a pinned hash: if they
  replace the file, test the new one and change `SHA` and `BYTES`. A memo is written down after it's recorded, also after
  Save (`pending`, then `Store.written`), in pieces of at most 24 s (`Pieces`): longer ones run a phone out of memory.
  Saying "quote" to keep a line works only with Google. The library is why the APK holds native code, for arm64 only.
- `SpeechTest.kt`: **speech test v1, temporary.** With Parakeet installed, both write every note down and he taps the closer one, unnamed;
  Settings → Speech to text counts. **"Remove speech test v1" means:** delete the file and everything marked `speech test v1` (grep it). Until
  he picks, the note holds Google's words. When it's settled, the winner is the default and the loser may go.
- **Each note has its own words** (`Memo.transcript`), shown and corrected under that note, never as one long text.
  `Watch.thoughts` still holds everything as one text (typed, then each note's words), because search, Rewind, Export and
  the web app read it. `logic/Said.kt` takes it apart for the log and the entry page (`split`), puts it together on Save
  (`whole`) and joins speech across pauses (`join`: a pause isn't a full stop).

**`chapters/`: chapters v1, the owner's trial.** A named stretch of your life ("Waiting on TransUnion"); entries fall in it by date, nothing is
tagged. **"Remove chapters v1" means:** delete the folder and everything marked `chapters v1` (grep it: code, tests, this file, `DESIGN.md`).
It has its own `chapters.json` (phone, Drive, backup zip) and never touches the journal, so nothing else changes. Diary ⋮ → Chapters; ticking two
or more entries offers Chapter; "During …" on the entry and the log; the Diary's card slot asks once a month if it's still going.

**`ui/`**
- `Motion.kt` (`PageStack`, `OverPage`), `Peek.kt` (long-press), `Select.kt`, `Browse.kt` (lists, rows, search bar, fast
  scroller), `Components.kt` (`Page`, `ScorePill`, `SwitchBar`), `Glow.kt`, `Theme.kt`, `Fonts.kt`, `ShareParts.kt`.
- `Posters.kt`: posters on disk are 600 px WebP, at most 100 MB, never the raw download. Search rows and cards load with
  `persist = false`. A 429 or 503 pauses every download and retries before a poster counts as failed.

**Icon:** drawables come from `docs/icon/make.py --write`; never hand-edit them.

## Things that break easily
- **Composed isn't seen.** Neighbouring tabs stay composed, so anything that acts on being open checks `LocalTabOpen`.
- **Sideways means "next tab":** no page may use a sideways swipe for something else.
- `PageLayer.hashCode` must stay the route's: `rememberSaveable` files a page's state under it.
- A page's own `BackHandler` is only for when Back would lose something. A page whose film is gone uses `BackWhenGone()`,
  never `LaunchedEffect { nav.back() }`. One that opens with the keyboard uses `FocusWhenIn`.
- The Diary's and Watchlist's lists start over through `QuickBarState.startOver` (`ListManners`), in the same frame as the change, never a bare
  `scrollToItem(0)`: that leaves the header between its two places.
- Lists keep their place with `rememberKeptListState` (the title page opens at its top) and pad their top by
  `headerHeight()` + `QuickBarSpace`. The Diary and Watchlist end in `EndCount`, which is also their bottom room.
- After Save only the Log route comes off (`Nav.afterSave`): nothing is pushed for the title.
- Deleting a memo in the log only takes it out of the draft; files go on Save or Discard.
- The log's date page is `MonthCalendar`, not Material's `DatePicker`, which cut off Saturday on his phone.
- Fonts: serif for page titles, kept lines and story cards; `MonoFont` for numbers only: dates, counts, scores and lines made of them, never a label or a name; the sans for the rest, names and menus too. Use `QuoteFont`, never `FontFamily.Serif`: that's a sans on OxygenOS. `MonoFont` is cut to Latin with a plain zero swapped in.
- The lists must stay smooth with thousands of entries (`ModelTest.scalesToThousands`).

## Screens
**Tabs: Diary · Watchlist.** Each tab's ⋮ has only what belongs there: Select, Lines you kept and Add past watches on the Diary, Select on the Watchlist, and Settings on both. Every ⋮ at the top right is `MoreMenu`.

- **Diary** (`DiaryScreen.kt`): finished watches only. Update card, year line, one card slot (`Spotlight.kt`: an action, else
  a memory or a line you kept), then the list, its only view: a thin timeline with the day (`railDay`), the
  name on up to two lines ("S2" for part of a show), under it a film or TV mark, the release year and a mic with the number of voice
  notes, or a pen if you only typed (`SaidLine`), and your score in a quiet pill. No posters. Months, days, years, counts and scores are in `MonoFont` (Fragment Mono, plain zeros), names never. Sorts Date watched and Rating. Only each month's best is filled coral (`monthBest`: two titles scored
  that month, and at least 7.0).
  Undated watches come last, under "Date unknown". By rating it's the same row with its place in the whole diary (`ratingRanks`) where the day was:
  no line (it means time), date or filled pill. Your best five come first under a heading of their own (`bestFirst`), with a slightly larger name, once more than ten are rated; the scrollbar's bubble says the score.
- **Watchlist** (`WatchlistScreen.kt`): always the Gallery, one list for films and one for shows (`WatchlistPrefs.segment`,
  films first), chosen in the top row of the search bar's menu, or by holding the Watchlist tab (each keeps its scroll, `ListManners`' `part`), and remembered. The menu's icon wears a dot until it's first
  opened. Shows you're watching come first, then pinned. Sorts Newest added, Oldest added, IMDb rating (which puts the
  rating on the posters). A search that also hits the other list says so. Adding a title opens the list it went to.
- **Tonight** (`ExploreScreen.kt`, `TonightAsk.kt`): opened from the Watchlist's icon, which asks at most once an evening, and only with the list at its top.
  A looping stage of posters, moods and Shuffle; kind, length and Unseen · Seen · Both are in its one menu. It always
  opens on Unseen. A swipe on the name turns one title.
- **Rewind** (`RewindScreen.kt`, `RewindCharts.kt`, `RewindStats.kt`): not a tab for now (the owner's ask), it opens from the first row of Settings (`Route.RewindPage`). One page, for any year or All time (`RewindPeriod` beside the title and on its pages: an arrow back a year, one forward, All time after this year). A year that's over (`InsightInput.past`) is worked out as of 31 December, in the past tense. **The Diary is your words, so it has no posters;
  Rewind looks back at the films, so it has boxes and posters.** Each box says one thing in a headline and shows the rest; no explanations. **No serif here but the page title:** words in the sans, numbers in `MonoFont`. In this order: the year (headline, films, shows and hours, bars per month
  or year; opens Your year, as the Diary's year line does), On this day, **Your taste** (`TasteCard`: your four best building up to the first, `PosterStack`, and the band strip), then a row for each other answer; **Your habits** (`RhythmCard` first:
  "Fridays are for films.", the weekday circles, the year's grid); **Your words** (`WordsCard`, one box for one page: a waveform and your words, larger the more you say them).
  A row (`RewindFact`) is a fan of posters, a short answer ("Drama", "2h 30m+") over the two words it answers ("Top genre", "Best length") and a count. **It never wraps** (`rewindLargeText`): keep answers short, a long
  name is set smaller. **Posters that don't open their film are never alone or side by side,** or they look like films to press: rows hold up to three like a hand of cards (`PosterFan`), any number of them. Each fan leads
  with a film no other leads with, while there is one.
  **The watchlist's row and page are about what you watched from it** (watched first, then the three waiting longest, each heading with its one number), never "2 of 150": a list of a thousand is normal, not a target.
  **No other chart on the front page:** the rest open on the page behind their row (`RewindDetails.kt`; the year's sticks are on Score bands). **Every page is built the same way:** a sentence, one chart, then lists of the
  Diary's rows, with a card to share. A bar in the chart jumps to its films (never a line of names cut off with dots). A list sorted by score has each film's place where the day was (`Row.rank`), so one without an exact
  date looks like any other. **Directors are always all time,** on the row and the page: hardly anyone sees two films by one director in a year. No section of plain numbers: a number goes at the end of the heading it's about.
  Counts only. A row without enough to say is hidden, with no "not enough data" text.
- **Lines** (`LinesScreen.kt`, `KeepLineScreen.kt`): lines you typed or said, never fetched. **A line belongs to its film:** it's on the title page and on the entry it was kept with (`KeepLine.of`), under your own words; all of
  them are in "Lines you kept" in the Diary's ⋮, on a timeline by the day you kept them, starred ones first. One a day may be the Diary's card (`LinesFeed.ofDay`), when nothing else needs the slot. Never on Rewind. One page, `Route.KeepLine`, adds, edits
  and shares them from everywhere, and a new one offers its story card once, in the snackbar.
- **Title page** (`TitleScreen.kt`): in one order, and it's meant to be scrolled. The film (a large poster on stage, its name, one line of numbers, `TitlePage.under`), what you'd do next (Log it is cream, Log again is
  quiet), yours (your watches as Diary rows, `ListRowContent(own = true)`, and lines), then what the world says: ratings side by side (never called "critics": IMDb is viewers), genre, director and cast (`TitlePage.about`), Search on Google. A show you're on has its
  progress line (opens `ProgressPage`), + Episode and Log it.
  Nothing about the story. **Entry page** (`EntryPage`): one watch as a diary page. The day is the title, in `MonoFont`, its weekday the page's only coral, then the film
  with its poster (the way to its page) and your score, what you typed, then your voice: each note on its own, with its words under it. The rest is a few quiet lines at the
  end: state of mind and how you watched (`EntryWords.how`), Memorable, your other watches. Edit and Share are icons in the bar. With nothing said it asks, and Talk or Write open
  the log on just that (`LogStart`). **The Diary opens entries, not titles;**
  `Nav.toOrBack` keeps an entry and its film from piling up.
- **Log** (`LogScreen.kt`): on the page, no boxes: the film as a Diary row with its date and From memory as words under it, Talk about it, Overall, then the optional rest: Thoughts, Energy, Mood
  (how you felt, apart from energy: `HowWatched.mood`), Setup, Attention, With. **One place for words:** `TALK_PROMPT` reminds you what to say, on the
  recording page and in Thoughts; Why this score and State of mind show only on entries that already have them. Talk first, rate after. Memorable is asked from two days on. Recording is
  full screen, the signature moment: the questions under the film's name, the time over a large waveform in the middle, and none of your words on it; they're under the note once you stop, where a tap corrects them. A log for today goes on to the ending page, a backfill to its story card.
- **Shows** (`Shows.kt`): an entry is the whole show unless seasons are picked (`Shows.part` is the only way coverage is
  shown). Episodes are progress, never reviewed. `ProgressPage` moves you on.
- **Search** (`Search.kt`): for a log, your watchlist comes first, then the web.
- **Story and share** (`story/`, `ui/ShareParts.kt`): the card is the screen, with its looks as thumbnails under it. It is
  the app's reason to exist: keep it discoverable and beautiful. The friends card has no note, and your score is off by
  default.
- **Settings, Bin:** Material list groups, no coral, no sheets.
- **Long-press** opens a few plain words on the page, no card, pill or icons. Tapping what you held closes it again. A poster lifts, with its name and facts over them. A
  Diary row stays as it is, with them under it, and slides up only from behind the Log button or a bar. Diary: Story · Edit · Select (it ticks what you held, then you tap more; Delete is in the bar). Watchlist: Pin · Log · Remove. Watching: + Episode · Log · Remove. Select is in the Diary's and Watchlist's ⋮ too.

## Turned down, don't bring back
The owner tried or rejected each of these. `docs/history/` has the why.
- **Looks:** light mode, dynamic or wallpaper colour, a font choice, coral-tinted surfaces, page glow on the log, blurred
  bars, serif or cream scores, a ring on score pills, a big score number, smaller text in lists.
- **Tab bar and headers:** any ripple on a tab (its whole third, feathered, in a capsule), a glow under it, its name dipping, a tab bar of names alone with a coral pill, icons alone, a slim title bar, sticky list headings, a fade under or behind the search bar, the title and the search bar both coming back.
- **Movement:** posters or cards that zoom, fly or grow into pages, fade-through, any transition of a page's own.
- **Diary rows:** posters, cards behind the rows, the score as a tile in front, voice notes in words, a month's total on its heading, serif months, the director or review text on a row, scores in the film's own colour, plain numbers without a pill,
  a ticket or coral line for a score, by rating: dates, the score on the timeline, nothing at all on the left, a wall of posters, names sized or dimmed by score, a huge bold top five, a stack of cards to swipe through, rows lit by their poster, a poster filling the row, two across, a page per month.
- **Lists:** a choice of views (List, With dates, Gallery and Posters in the Diary; List in the Watchlist), filters, sorting by release year, captions on the Gallery.
- **Watchlist:** films and shows in one list (All), a Films / Shows switch, tabs or pill under the search bar, a separate "All" button, swiping between them,
  headings over Pinned and Watching.
- **Tonight:** a blurred poster across the page, scrubbing through titles on the name, chips, sliders, decades, search, a
  grid, a `SwitchBar` for films and shows, strong haptic ticks.
- **Rewind:** a front page with a chart for every stat, answers as plain text with no boxes or posters, one poster on a row, posters side by side on the taste card, blank cards filling a stack, a sentence under each answer or no words at all (it felt empty), answers long enough to wrap, serif headlines, answers or words, a line you kept, two boxes that open one page, the rhythm only behind a row, a full-width bar or the title itself as the period switch, a menu or a bar of years to pick from (it looked swipeable), a year page of boxes, film names in a row cut off with dots, a section of plain numbers, monospace labels, averaged scores, poster tints on cards, a 2 by 2 grid of stats, words inside the scatter, month names or
  stacked blocks in the rhythm grid, "grew on you / faded", plain words as a period switch.
- **Recording:** your words appearing as you speak (wrong ones made you stop and repeat yourself), a thin waveform under an empty page (it looked like a placeholder). **Voice notes:** all their words as one text.
- **Log:** boxes for Why this score and State of mind (he says both as he talks), the Advanced switch, extra or custom scores, detailed viewing dimensions, what it asks, best with, story line
  and line fields, boxed fields. Old data keeps them, read-only.
- **Long-press:** a card or a pill of buttons for the menu, its words in monospace, a cream outline on the poster, a Diary row in a box with an outline, a coral score or a poster's colour, posters scaled past 1.14, a window that drags or follows the finger, the iOS-style menu, a grown card, Log
  again in it. **Select:** an All button.
- **Title page:** plot, tagline, streaming links, a wall of full entries, everything in the first screen (facts, genre and critics under the name), a page that won't scroll. **Entry page:** the title page's poster on stage, your words in the serif, the day in the serif, a coral score or play mark.
- **Elsewhere:** bottom sheets, switchable launcher icons, a note on the friends card, IMDb or TVmaze switches in Settings,
  the one-off memo migrations, raw poster downloads on disk.

## Google Drive setup (owner's Google Cloud project, done)
Sync works only because Google knows the app: Drive API enabled, Audience External and in production since 2026-12-16,
scopes `drive.appdata` + `email` (non-sensitive, no scope review), and an Android client for `dev.savar.rivedi` with the
SHA-1 in rule 1. The old public key's client (`15:E0:C9:…:28:89`) is to be deleted once he's on the new key. No client id
goes in the code. An unregistered build shows "isn't registered" (ApiException 10).

Home page savar.is-a.dev/work/rivedi/, privacy policy /work/rivedi/privacy/ (his Hugo site, repo
`savar95x/savar95x.github.io`), verified in Search Console by `static/google3c5a5099e524b9ca.html` there: never delete it.
`Drive.needsConsent` and Settings' "Reconnect Google Drive" handle a revoked approval.
