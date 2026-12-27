> **History, not instructions.** `CLAUDE.md` as it stood on 2026-12-25, before it was cut down. It mixes what is true now
> with what was tried and dropped. Where it disagrees with today's `CLAUDE.md`, today's wins. Don't add to it.

# Rivedi: handoff for AI agents

Android **watch journal** for films and shows: a watchlist, a diary of every watch with private voice/text
thoughts, a headline score (Memorable asked later), where and with whom, and an Instagram story card that announces
the watch without revealing the review. Kotlin + Compose, package `dev.savar.rivedi`, minSdk 29 · targetSdk 36 ·
compileSdk 37. Owner: Savar Verma (GitHub `savar95x`), daily driver **OnePlus 13s, OxygenOS 16**, IST. Personal use.
Sibling projects with the same conventions: `savar95x/regista` (template for this repo), `savar95x/hiatus`,
`savar95x/minutia`, `savar95x/aria-player`.

## Golden rules
1. **Never change the signing key or `applicationId` (`dev.savar.rivedi`).** Installed copies couldn't update.
   The key is **not in the repo**: the owner retired the old public one (`app/release.jks`, alias `mise`) in 0.95.29
   because anyone could sign a fake update with it, which meant one fresh install. The new key (alias `rivedi`,
   SHA-1 `93:36:A0:CC:FF:6C:49:78:22:9B:F2:17:D5:3A:2D:F5:7E:15:DD:FF`) lives only with the owner and in the Actions
   secrets `RIVEDI_KEYSTORE_BASE64`, `RIVEDI_KEYSTORE_PASSWORD`, `RIVEDI_KEY_ALIAS`, `RIVEDI_KEY_PASSWORD`;
   `build.yml` writes it to a temp file, and fails a build whose APK isn't signed with that SHA-1. Never commit a
   keystore or a password. The app was called Mise (`dev.savar.mise`) until 0.8.0; renamed in 0.9.0 (fresh install).
2. **Every shipped change = version bump (`version.properties`) + `CHANGELOG.md` entry in the same push.**
   CI publishes `Rivedi X.Y.Z` with `Rivedi-X.Y.Z.apk` when the tag doesn't exist yet; otherwise it only build-checks.
   **Bump conservatively (the owner's rule, 0.93): PATCH for every ordinary release (0.93.0 → 0.93.1 → 0.93.2 …);
   MINOR only for a big redesign, and only when the owner says so.** The build caps MINOR and PATCH at 99.
3. **Commit as** `Savar Verma <102670483+savar95x@users.noreply.github.com>`.
4. **Reviews are private.** Only the optional "line for your story" ever appears on the card. The journal and its
   audio only ever go to the user's own Google Drive app folder (opt-in, `drive.appdata`, readable by Rivedi alone)
   or their backup zip. Never to a server the developer controls. (Supabase sync existed until 0.9.0; the owner
   removed it in 0.10.0 so there is one sign-in and nothing to host: don't bring it back.)
5. **The headline score is the rating; verdict tiers were deleted (0.40, the owner's call; hidden since 0.22).** The
   *first* score in Settings → Scores is the **headline** (Overall since 0.15, rated by hand). It's what the Diary
   sorts and filters by, in `Band`s (0.94.67, the owner's, one set of words everywhere: 9+ Goated, 8+ Great, 7.5+ Good, 7+ Worth it, under 7 Not for me, unrated; counts say "3 at 8+"; a score shows its pill or its word, never both, never a range). Scores are 0.0–10.0, shown
   with one decimal ("7.0", "8.5"), except a perfect score, which reads "10": **the owner's choice (0.79), not a bug,
   don't "fix" it to "10.0"**. Every score on screen and on the cards goes through `Scores.text` (Int tenths, or a
   Double for averages; `Insights.f1` delegates to it), never a format string of its own; the slider snaps to halves, − / + move a tenth. Keep it small beside the title: the owner
   rejected a big standalone number; there is no computed average (Rewind shows counts, never an averaged score).
   `Tier`/`Watch.tier` no longer exist; an old file's `"tier"` is ignored on read. Don't bring verdicts back.
   **Lighter logging (0.93.16, the owner's call: collect only what's worth collecting).** A log asks for the headline
   (Overall), the date / From memory, voice memos and Thoughts, Why this score, lines you kept, the story line, and
   **Setup** (Cinema · Home theatre · TV / laptop · Phone, 0.93.19, replacing Where; each implies how immersive it
   was; a new log starts on the setup last chosen, `HowWatched.lastSetup`), **Attention** (Locked in · Mostly ·
   Half-watching, 0.93.19) and **With** (Alone · Someone · Group), all optional, one tap each (`HowWatched`,
   `WatchPlace` / `WatchAttention` / `WatchCompany`, stored in `Watch.context` as `setup` / `focus` / `with`, `none` =
   cleared; 0.93.16–0.93.18's `where` reads cinema → Cinema, home → TV / laptop, on_the_go → Phone, never written).
   **0.93.17, the owner brought back** Energy going in (Fresh · Tired · Distracted, one tap, `Watch.energy`) and State
   of mind (free text, a "+" chip, `Watch.mood`); the title page shows them in its muted notes line (`oldNotes`).
   **Memorable is not a rescore** (0.93.17): it's how memorable a film was, whatever its score; no insight compares it
   with Overall ("grew on you / faded" is gone; the year card's "grew on me" is a rewatch scored higher). The prompt
   reads "How memorable was it?". **0.93.18:** no story line and no line fields on the log any more (the owner); lines are kept
   on their own page (**Keep a line**, 0.94.47, see Lines below); the log shows only "The line you kept goes with this
   watch." when it will adopt one, and a spoken "quote" still becomes a line. Old
   story lines stay in the data and still show (title page, story cards, the ending page).
   Memorable isn't on a new log: it's the later "Rate how it's stayed" prompt (card slot + title page, Edit lists it
   from 2 days on). **Removed from the UI, never from the data:** the Advanced switch, Settings → Scores and → How you
   watch (`JournalSettings.kt` deleted), extra and custom scores, Going in (wanted, energy), state of mind, What it asks
   (effort, best with), and the detailed dimensions (screen, sound, light, attention, place) and setups. Old values stay
   in the journal files and in Export (unchanged) and round-trip untouched (`ModelTest.oldFieldsLoadAndRoundTrip`).
   Old detail reads as Setup / Attention / With for display and analytics (`HowWatched.place` / `attention` / `company`:
   screen cinema/IMAX or place cinema → Cinema; projector → Home theatre; phone or travelling → Phone; any other screen
   or a room → TV / laptop; uninterrupted → Locked in, interruptions/people around → Mostly, half watching → Half; alone → Alone; partner →
   Someone; friends/family/crowd → Group; else empty). Old free-text notes (state of mind, a hand-typed "wanted") show
   read-only on the entry (`oldNotes`). Don't bring the removed inputs back.
6. **At most 2 views and 3 sorts per screen (owner's rule, 0.41); every option must serve a real job.** Most people
   never change the default, so the default is the design. Don't add views, sorts or filters back. **Views
   since 0.93.5: List and Gallery, in both the Diary and the Watchlist** (the Gallery replaced Posters, the owner's
   call: it's for skimming everything without bumps; Posters is gone from the app, don't bring it back).
7. **Material 3 (Expressive), minimal copy, same look as the siblings** (Group rows, Page large top bar, pure black).
   **`DESIGN.md` holds Rivedi's design constants** (neutral surfaces, coral as the one accent, serif rules, blur only
   from posters, every hex value and where it may be used). Follow it on every change; ask the owner before breaking it.
8. **Don't claim it works on a phone** unless you ran it there (Rivedi Dev over adb, below). Otherwise ask for screenshots.

## Two ways of working (since 2026-12-24)
**Which one: is there an Android SDK here (`local.properties`, git-ignored, has `sdk.dir`)?** Pull `main` first either
way: the owner uses both.
- **On his laptop (SDK, his phone reachable by adb): try it in Rivedi Dev, release once he likes it.** `scripts/dev.sh`
  builds the `dev` build type and installs it over Wi-Fi or USB (`--build` only builds). Rivedi Dev is the release build
  (R8, so animations feel the same) as `dev.savar.rivedi.dev`: its own name, graphite icon tile and shortcut
  (`app/src/dev/res`), its own data (Back up in Rivedi, Restore in Dev), no updater (`Updater.isDev`), and Drive won't
  connect (that id isn't registered). Never published, never uninstall the real Rivedi to make room: that deletes its
  journal. A change to `res/xml/shortcuts.xml` goes in the `dev` copy too. Run the tests a change touches with
  `:app:testDebugUnitTest --tests '…'`, all of them before a release (about 9 GB of RAM at the peak on a 15 GB laptop
  with no swap: never two Gradle runs at once, `gradle --stop` when done). There is no wrapper in the repo; the script
  finds the Gradle in `~/.gradle/wrapper/dists`.
- **Anywhere else (his phone chats, no SDK):** the working loop below, unchanged.

## Working loop (releases; and everything when there's no Android SDK)
GitHub Actions is the compiler. **The repo has one branch, `main` (since 0.94.22); keep it that way.** Commit
and push straight to `main` (each push with a new version publishes an APK he installs to test). Don't create
branches; if one is truly needed for a risky experiment, delete it (`git push origin --delete <name>`) as soon as
it is merged or dropped. Every push: `screenshots.yml` runs all unit tests + renders screens and force-pushes
PNGs, `gradle.log` and test XML to the tag `shots` (a tag, not a branch); `scripts/shots.sh` waits for it via git
and prints compile errors / failing tests. If the release build fails, `build.yml` pushes its log to the tag
`ci-log` (`git fetch origin refs/tags/ci-log`). Toolchain copied from Regista: AGP 9.5.1, Compose compiler plugin
2.4.21, BOM 2026.09.00, material3 pinned to 1.5.0-alpha27 for the Expressive APIs.

## Architecture (`app/src/main/java/dev/savar/rivedi`)
Files sit in folders by area (all still `package dev.savar.rivedi`, so moving one never changes a class name):
`data/` (model, store, backup, export, Drive sync), `sources/` (Wikipedia/Wikidata, TVmaze, IMDb, HTTP),
`logic/` (pure helpers: insights, ladder, tidy, formatting), `audio/`, `story/`, `ui/` (shared components, theme,
glow, posters, peek, list helpers) and `screens/`; `MainActivity.kt` and `Updater.kt` at the top.

| File | What it does |
|---|---|
| `Model.kt` | `Title` (id `wd:<QID>` / `custom:<uuid>`, `qid`, `imdb`, poster = image URL; `countries`/`languages`/`people` QIDs stored for analysis, never shown), `Watch` (one sitting; rewatches are new watches; `precision` DAY/YEAR/UNKNOWN, shows: `seasons`/`whole`/`episodes`/`watching`, and since 0.76 `progressSeason`/`progressEpisode` (where you are,
for the shelf; null in older files: `Shows.progress` falls back to the last season and an episode the `episodes` note
names) and `stoppedAt` (Stop watching: off the shelf, nothing lost); `scores` axis id → **Int tenths 0–100** (77 = 7.7, missing = unrated, never 0 as a stand-in), `scoredAt` axis id → time set (stamped in `Store.saveWatch`), `why` (0.37: why the score is what it is; private, shown as its own Part on the watch card, exported), `backfill` ("From memory"), `scaleVersion`, `context` dimension id → option **key**, `wanted`/`energy`/`effort`/`bestWith` keys), `Opts` (frozen option keys ↔ labels: never change a key), `Memo`, `Line` (`watchId` since 0.40), `AxisDef`/`Axes`, `Watching`, `Preset`, JSON. `Title.seasonEpisodes` (0.76): episodes per season from TVmaze (`Maze.episodes`, set by `Store.setEpisodes` without bumping updatedAt, like the glow). `Title.endYear`/`ongoing`: a show's run (TVmaze status/ended, else Wikidata P582), shown by `Fmt.years` ("2022 – Present", "2008 – 2013", always in full: spaced en dash with no-break spaces, `Fmt.RANGE`; the owner found the unspaced dash shabby and "now"/"13" clipped). Rating starts at 1.0 (slider 10..100 tenths). `Title.pinnedAt`: pinned to the top of the watchlist (long-press a tile, or ⋮ on the title page); cleared whenever the title leaves the watchlist. **Format v2 (0.16):** writes `scores10` (tenths) *and* legacy decimal `scores` (for 0.15 readers, drop after 0.18); reads every older format (pre-0.6 enum keys, halves, decimals, labels); `ModelTest` pins each. Reading never bumps `updatedAt`, so a format change doesn't re-upload Drive. |
| `Store.kt` | All state as Compose state in `files/journal.json`; tombstones (`deleted`) so deletes sync. `merge()` = last write wins per item, memos unioned. Settings (speech language, axes order/switches, extra dimension options, presets) in prefs, not synced. `changed()` → `Drive.soon` (3 s debounce). |
| `Wiki.kt` | Film/show data, no key. **Search** (`Wiki.search`, suspend) asks in parallel and merges: full-text search limited by `hastemplate:"Infobox film"` / `"Infobox television"`, the completion suggester (`prefixsearch`, profile `fuzzy`; `fuzzy-subphrases` is rejected by Wikipedia and silently found nothing until 0.94.46), always a typo (`~`) search and a last-word prefix (`*`) search over both infoboxes at once (`FILM_OR_TV`, the template list is an OR), Wikipedia's "did you mean" (`srinfo=suggestion`) searched as a second round when it differs, a re-spaced query for one long word ("spiderverse" → "spider verse"), and TVmaze. **Ranked (0.94.46) by `similarity`** (edit distance on `squash`ed titles, leading article ignored, a partly typed title by its start, a sequel's series name ×0.93, the suggestion ×0.97) **+ `popularity`** (0.1·log10 of 30-day page views, `prop=pageviews`; pages a batch returned without views get one follow-up request) − 0.004 per source position. Tuned on ~45 real queries with typos against live Wikipedia; re-test there before changing weights. Adult films are dropped by description (`ADULT`; adult *animation* stays). A credit after " by " never counts against a title (`notATitle`: Celine Song's films aren't songs). Short description decides film vs show. Details from Wikidata claims (P57 director, P170 creator, P577/P580 year, P2047 runtime, P136 genre, P2437 seasons, P495 country, P364 language) + article intro. Owner rejected TMDB (licence terms, blocked on Indian ISPs): don't bring it back. |
| `Maze.kt` | TVmaze (CC BY-SA, no key, ~20 calls/10 s; credited with a link in Settings → About): show search and IMDb lookup. **A show's `Title.runtime` is its average episode (0.93.3):** TVmaze's `averageRuntime` (else `runtime`) on add/refresh, preferred over Wikidata's P2047; shows saved before get it once in the background (`Shows.fillRuntimes` → `Maze.showFor` → `Store.setRuntime`, no updatedAt bump). Shown by `Fmt.length` ("4 seasons · 50m episodes") on title pages, the log's film card, Tonight and the lifted card. Shows take TVmaze's portrait poster (Wikipedia's lead image for a series is usually a wide title card); shows only TVmaze has become `custom:tvmaze-<id>` titles. Shows only, never films. |
| `Extras.kt` | Parses the few title-page extras from the Wikidata entity `Wiki.details` already fetched: Rotten Tomatoes/Metacritic (P444 by P447), trailer (P1651), IMDb id (P345). Saved on the `Title` (`scores`, `trailer`, `imdb`, `detailsAt`) so the page never waits or shifts; refreshed once a month on open. **Cast (0.94, the owner's ask):** `Title.cast`, top-billed names only (≤ 5 stored, 3 shown, no characters or photos): films from the English Wikipedia infobox's Starring (`Wiki.starring`, billing order, tested), else Wikidata P161; shows from TVmaze `/shows/{id}/cast` (`Maze.cast`; TVmaze-only shows fetch it on their page, `Store.setCast`). `DETAILS_V` 8 refreshes old titles once. Still no crew lists, awards or more-by: Rivedi is a logger, don't add encyclopedia sections. The page shows nothing about the story: no plot, no premise, and no tagline either (tried Wikiquote taglines in 0.5–0.7.1; owner found even those reveal too much). Don't bring any of them back. `Title.detailsV` < `Wiki.DETAILS_V` triggers a one-time refresh. |
| `Imdb.kt` | IMDb ratings from IMDb's non-commercial `title.ratings.tsv.gz` (Wikidata has none): downloaded weekly on unmetered networks only, scanned for the journal's IMDb ids into a small local map (`imdb-ratings.json`), not synced. |
| `Updater.kt` (`.dm`), `Images.keepAll` | **1.0.9.** Each release also carries `Rivedi-X.Y.Z.dm` (AGP's baseline profile, `baselineProfiles/0`); the updater puts it in the install session as `base.dm`, so Android compiles the app as it installs (`speed-profile`, reason `install-dm`, instead of `verify`); refused or missing, the APK goes alone. `keepAll` stores the journal's missing posters in the background, on Wi-Fi. |
| `HiresV1.kt` | **Hires v1 (1.0.3, the owner's ask, temporary, NOT for a public release):** a film's poster is downloaded from IMDb (suggestion endpoint by `Title.imdb` → Amazon CDN image at `._V1_SX<w>.jpg`) instead of Wikipedia's ~260 px file, behind the same `Title.poster` URL (journal, sync, cache keys and glow unchanged). Hooks only in `ui/Posters.kt` (search `HiresV1`); falls back to Wikipedia. Unlicensed (IMDb: personal use only), so drop it before any launch: steps in the file's header. `HiresV1Shots` renders real before/after posters in CI. |
| `Voice.kt` | `Recorder` (pause/resume since 0.37: while paused the mic is read and dropped, timestamps follow samples written so the memo has no gap, the transcriber is fed silence; AudioRecord 16 kHz → Opus at 16 kbps via MediaCodec/MediaMuxer, packed into .opus by `OggPack` (0.94.64), AAC .m4a fallback, PCM tee), `Transcriber` (SpeechRecognizer with `EXTRA_AUDIO_SOURCE` pipe + segmented session; Android 13+; on-device only when `SpeechSupport` says the phone has the language, else the online recognizer; 0.94.36: if the on-device one refuses the language before any words, it switches to the online one and replays the audio so far), `SpeechSupport` (`checkRecognitionSupport` once per run: installed / downloading / downloadable languages; `download` = `triggerModelDownload`), `Pcm.decode` (transcribe a saved memo; `To16k` brings Opus's 48 kHz down), `Player`. Untested on hardware beyond CI: the recognizer path is the least certain piece and fails soft (memo still saved). |
| `Drive.kt` | All sync, in the user's own Google Drive app folder: Google Identity `AuthorizationClient` (scope `drive.appdata` + `email`, non-sensitive) and plain Drive REST v3. One JSON file per title/watch (`title-<id>.json`, `watch-<id>.json`, `appProperties.u` = updatedAt) beside the memo audio files; local index `files/drive-index.json` (ids, u, cursor), incremental `modifiedTime >` listings, a full listing daily (dedupe, orphan memos older than a week). Pull newer → `Store.merge`, push newer, then audio. Other phones download a memo on first play (`fetch`). **First restore (0.95.31, the owner's ask):** `Drive.restore` (`RestoreTracker`, data/Restore.kt, pure, `RestoreTest`) shows `RestoringJournal` in place of the Diary/Watchlist/Rewind empty state only when, after the listing, this phone has no titles or watches at all (tombstones count) and Drive has journal files to pull; cleared at the merge, Failed + Try again if the downloads throw, cleared by a sync that runs to its end or turning sync off. Never show it from a guess (busy, usedBytes). Needs the Cloud setup below. |
| `OggPack.kt` | **Memos packed (0.94.64, the owner's ask):** Android's MediaMuxer Ogg writer puts every 20 ms Opus packet in its own page (28-byte header each: ~40 % of a memo, measured on the owner's memos). `OggPack` (pure, tested against `src/test/resources/ogg/`, whose `packed.ogg` was made by an independent script and decodes identically with ffmpeg) rereads the pages and writes the same packets about a second (`PER_PAGE` 50) a page; pages end only at a known granule; CRC checked on read. The Recorder muxes to `<name>.opus.mux` and packs into `<name>.opus` (`Recorder.extension` is "opus"; on failure the unpacked file is kept). Older `.ogg` and `.m4a` memos still play, sync and back up. The one-off force migrations (0.94.50–0.94.64: `OldMemos`, `MigrationBanner`, twin-following in Store and Drive) moved the owner's memos and were removed in 0.94.66, once he confirmed: don't bring them back. |
| `Backup.kt` | Zip export/import of journal.json + memos (merge on import). |
| `Export.kt`, `Ladder.kt` | Export for analysis: one flat JSON via the file picker, schema in `docs/export-schema.md` (bump `Export.SCHEMA` on breaking changes). `Ladder`: the "nearest films on this score" line under each slider (sorted once, binary search). Analytics UI: Rewind's insights (0.45). |
| `Story.kt`, `StorySheet.kt` | 1080×1920 story card drawn on a platform Canvas in the family palette, four `StoryTemplate`s (Poster, Glow, Ticket, Placard; Glow since 1.0.1), all clear of Instagram's top bar and reply bar; Instagram ADD_TO_STORY intent with share-sheet fallback; save to Pictures/Rivedi. **Share pages (1.0.3, rebuilt; the owner wanted them "completely revamped"):** `SharePage` in `ui/ShareParts.kt`, used by `StoryPage`, `InvitePage` and the year and line `CardPage`s. The card is the screen: the page's backdrop is the card itself shrunk and stretched under ink, the card sits large in the middle (swipe it for another look), the looks are thumbnails under it, what's on the card is one line of toggle pills, and a dock has the likely action as a wide cream button (Instagram story for reviews, Send for friends) with the others as round buttons. Share with friends has two looks (`InviteStyle` Lobby card: poster beside the facts, ratings in a band; Ticket: Admit two stub, name in the serif, year, runtime, and your score or IMDb's on the stub) and toggles for My score (off by default) and Ratings. No notes on the friends card: 1.0.1 had one on top and the owner found it cringe. Never the review either. Opens from the title page's Story button, from Share story on the ending page (0.62, `Route.Story`) and by itself after a backfill: the card is the app's reason to exist, keep it discoverable and beautiful. |
| `LogScreen.kt` (layers) | **Since 0.93.16 (lighter logging):** the film card and date, Talk about it, the score (the headline; Memorable too when editing 2+ days on or once given), "If you like" (Thoughts, Why this score, State of mind; 0.93.18: no lines or story line; 0.94.47: no hint either, see Lines), then Energy and How you watched: Setup, Attention and With as one-tap chips (`OneTap`). Nothing else. **1.0.7:** Save is `SaveBar`, fixed at the bottom (no Save in the top bar, none after the chips); `WhenPage` uses `SwitchBar` and `YearGrid` (shared with `MonthCalendar`). **Lines are a log field:** `Line.watchId` ties a line to its watch; the log edits that watch's lines (blank = delete on save) and saves them onto the title with `Store.saveLine`. A transcript segment starting with "quote" (`SPOKEN_LINE`, `END_QUOTE`, tested) goes to a line instead of Thoughts. |
| `LogScreen.kt` (calendar) | "When did you watch it?" uses `MonthCalendar` (0.36), not Material's `DatePicker`: the stock picker's fixed min width cut off Saturday on the owner's phone. Seven weight-1 columns, locale's first weekday, 6 fixed rows, tap the month for a year grid. Don't switch back. |
| `RewindScreen.kt` | The Rewind tab (0.40): `object Rewind` (on this day, numbers; pure, tested) and its screen. |
| `Glow.kt` | The poster glow (0.50); see **Shared look**. |
| `Motion.kt` | How pages move (1.0.8): `Motion` (the one rule and its numbers), `PageStack` (draws `Nav.layers`), `OverPage` (a page within a page), `BackWhenGone`, `FocusWhenIn`. See **One way to move**. |
| `Shows.kt` | Series with their own rhythm (0.76): `object Shows` (pure, tested: progress, next episode, start season, season counts, minutes), `ProgressPage` (`Route.Progress`), `Title.isOut`. |
| `Tidy.kt` | Transcripts tidied for reading (0.74): `Tidy.tidy` (display only, rules, on the phone) and `Tidy.covered` (is a memo's transcript already in Thoughts). Pure, tested. |
| `Waves.kt` | `Brand` palette, `Waves` (bars, wave from audio, cached), `LiveWave`, `WaveBars`, `MemoPlayer(s)`, `MemoChip` (0.44). |
| `RewindDetails.kt`, `RewindDetailScreen.kt` | Rewind's detail pages (0.94.60): one page per section or tile, You and the crowd, the share card. |
| `Insights.kt`, `RewindStats.kt`, `InsightsUi.kt` | Rewind's numbers: the 0.45 engine (year card, words, streaks), `RewindStats` (0.94.51: the page's sections, counts only), `rememberRewind` and its cache. |
| `Spotlight.kt` | The Diary's card slot (`Spotlight.pick`, pure and tested; `SpotlightCard`; `SpotPrefs`) and `YearPage`. See **Screens today**. |
| `DiaryScreen.kt`, `WatchlistScreen.kt`, `ExploreScreen.kt`, `TitleScreen.kt`, `LogScreen.kt`, `LinesScreen.kt`, `Search.kt`, `SettingsScreen.kt` | Screens; see **Screens today** below. `MainActivity.kt` holds the tabs + a small route stack (`Route`, `Nav`, `LocalNav`). |
| `Browse.kt` | Long-list helpers. The old `FilterPage`/`ActiveFilters` (0.21–0.24) were removed in the 0.94.22 cleanup; don't put filters back on the Diary or Watchlist (the only choosing is Tonight's chips and moods). `Genres.of` folds Wikidata genres into ~19 plain ones for display (compounds split, styles like "Flashback" dropped; stored data untouched). `narrow`/`facetOf` pure and tested (OR within a facet, AND across). Headings scroll with the list (`Indexer.header`; sticky headers were removed in 0.22: pinned under the collapsed bar they read as a second bar); `FastScroller` bubble labels from `Marks` (`Indexer.grid(mark = …)` marks rows, e.g. A–Z). `YearLine`: the same film/TV mark + year for both kinds. **Scale:** `Store.rewatchIds()` (one pass, cached), search haystacks prebuilt (the Diary's off the main thread, only while searching), names folded once for sorting; `ModelTest.scalesToThousands` (3,000 titles, 6,000 watches) guards it. |
| Launcher icon | One icon, the ticket (`ic_launcher_ticket`), on MainActivity itself. The owner removed the icon picker in 0.10.2: don't add switchable icons back. **Rivedi's own mark since 0.53, not the family palette:** a solid cream ticket with small notches and a three-dash perforation, tilted −12°, on a tonal gradient tile, coral-red `#FF6A55` → `#E23E4A` (0.66, the owner's pick t2; 0.55's coral → magenta felt cheap, its deep notches read as a camera); see **App icon** in `DESIGN.md`. The tile is a gradient vector background layer (`ic_bg_ticket`), not a colour. The bolder colours are for the icon only: in-app coral stays `Brand.Coral`. Drawables from `docs/icon/make.py --write` (`SHAPE_PICK` + `TILE_PICK` = the chosen mark and tile; ~80 px on OxygenOS + 10%, optically centred, safe-zone checked); never hand-edit them. `docs/icon/rivedi-512.png` is the 512 px Play Store/README icon. |
| `Theme.kt`, `Fonts.kt`, `Components.kt`, `Updater.kt`, `Posters.kt`, `Fmt.kt`, `Http.kt` | Shared with the siblings: theme, the fixed DM Sans (`Fonts.kt`), Group/Page, GitHub Releases updater; poster cache (+ `PosterBackdrop` and `Blur`: pre-blurred, cached poster backdrops). |

## Screens today (0.94.22)
Owner's direction (Dec 2026): **minimal, only what makes the app useful**; he dictates changes and tests each
release on his phone. History of what he tried and rejected is in `CHANGELOG.md`; the "don't" notes below are the
ones that matter.

**Shared look.** Material 3 Expressive, `Page` = large top bar that collapses, pure black option. **Identity (0.50), see `DESIGN.md`: "a dark cinema, and the films are the light".**
**Dark only (0.93.12, the owner's product decision):** `RivediDark` (Theme.kt) is the one scheme, whatever the phone's
setting (posters look wrong on white; two looks doubled design and testing; Letterboxd and Spotify ship one dark
look). `RivediLight`, paper, `GLOW_LIGHT`, `Glow.pastel`, `forceDark`, `isAppDark`, `ThemeMode` and the Theme setting are
gone; an old `theme` pref is ignored, no prompt. Status/navigation bar icons always light; the window and splash
background is ink (`res/values`, no `values-night`), so launch never flashes white. **Don't bring light mode back.**
The one look setting is **Pure black** (off by default; `ColorScheme.pureBlack()`: page #000, layers darkened but each
still a clear step above black). Text is cream (`onSurface` #EDEBE7, never pure white); muted text clears WCAG AA on
every surface (`ModelTest.mutedTextContrast`); long text near 1.5 line height. Story cards keep their cream/paper
looks (shared artifacts, not app UI). **One look only: dynamic colour and the Match wallpaper colours
setting were removed in 0.50, don't bring them back.** No hue on any surface (`Brand.Ink`, neutral greys), primary
cream, no secondary or tertiary hues, errors in coral. Coral only through `Accent` (pins, small highlights, the score
slider while editing) and `Brand` (signature moments). **Scores are the coral `ScorePill` (Components.kt):** one component
everywhere, **styled by what it sits on (0.93.13, `LocalPillSurface`, set by containers with `PillOn`; no screen picks
its own):** neutral surfaces (List rows, plain cards, the watch card) get the **tonal** pill (coral at 18 %, coral
number); tinted ones (the long-press window, `HeroCard`s with the poster glow, `Pill(glow = …)` rows) the **solid**
pill (`Brand.Coral`, ink number, bodyMedium like the text beside it, 4 dp above and below, no shadow), because tonal
coral went muddy and dim over a tint; posters the small solid pill with a soft shadow (0.86). 0.84 tried the serif in cream (reverted), 0.85 a filled pill with a dark ring on posters
(too heavy): don't bring either back. Poster tiles aren't focusable (0.86: a focused tile kept a grey state layer). Selected chips/segments use `chipColors()`/`segmentColors()`, the FAB `Accent.action`. Don't seed
a tonal scheme from coral again (0.47 tinted every surface). **Poster glow** (`Glow.kt`, 0.50): Palette colours stored
on the title (`Title.glow`/`glowOf`, never bumps updatedAt, `Glow.sweep` at start), on scrolling pages it scrolls with the
content and is gone within about a screen (no floor): `scrollingGlow` on the title page (LazyList), the ending page
(`ScrollState` overload) and Tonight (follows the pager *and* the list, 0.59). **Log/Edit have no page glow (0.64,
the owner's call: a warm tint behind grey cards looked muddy):** plain page, `Page(serif = true, small = true)` (small
fixed bar), and the colour lives only in `FilmCard`, styled exactly like the Diary's card slot (blurred poster under
the surface at 84 %). Static `filmGlow` only where
nothing scrolls: the recording view, the unwatched title page, inside a single-film insight card (`Insight.film`).
With a backdrop, `Page`'s bar is clear at the top and fills with the page colour once content scrolls under it.
Lists stay neutral. **Blur** only from posters, always pre-blurred and cached (`PosterBackdrop(blur =
…)` → `Images.blurred`, `Blur.of`), never a live `Modifier.blur`: title header (faded out by a DstIn mask so the glow
shows through), recording view, the Diary's card slot, the log's `FilmCard`. **Serif** (`QuoteFont`) for page titles (`Page(serif = true)`:
Diary, Watchlist, Rewind, Tonight, Lines, year page), the film's name on title pages and in recording, lines,
transcripts, insight sentences, "Talk about it". **Tab bar** = `TabBar` (0.50's, restored in 0.63 and again in 1.0.9): plain labels, the open one SemiBold (bold was too heavy a jump, Medium too quiet), a short thin coral pill (18 × 3 dp) low by the bar's bottom edge, standard ripple; never hides. **The pill goes along with a swipe between tabs** (`at`, drawn from the pager; the owner's ask) and grows out in 150 ms under a tab you tap. **The names thicken with it** (`TabName`, regular to semibold through the variable font, `Fonts.at`; the owner's ask), never in one jump. Keep it minimal, don't reinvent it, ask before changing it: icons were tried three times (0.60 in a pill, 1.0.8 over names, icons only in Dev in 1.0.9) and each time the owner went back to the names. Tapping the open tab again takes its list to the top (`Nav.toTop`, `TopOnReselect`, and `Page` opens its big title).
**Swiping between tabs (1.0.9, the owner's ask):** the tabs are a `HorizontalPager` in `RivediRoot`; a tap still switches at once (`goTo`). Once you've been still for 600 ms the neighbours are kept composed (`ready`, `warm`; off in tests unless asked), so **composed no longer means seen**: anything that acts on being open (Back, "to the top", Tonight's question) checks `LocalTabOpen`, and `PeekClear` keeps headers and buttons per `LocalTab`. No swiping while selecting or under a lift. Sideways means "next tab", so no page may use a sideways swipe for something else (that's why the Watchlist has no Films ↔ Shows swipe; the owner asked, the answer was no).
**The look is 1.0.0's (the owner, 1.0.9: "go back to the look of version 1.0.0. In fact, that was the best"; the look only, not how things work).** The tab bar, the scrolled header tint, chip corners, and Rewind's card spacing are 1.0.0's code. Don't redesign these unasked. Tried after it and dropped: 1.0.1–1.0.8's Films | Shows looks (outlined capsule, full-width tabs with a coral bar) and icons over names in the tab bar; and, in Rivedi Dev only, a slim title bar, Films and Shows as the page's title or as Material's connected buttons, Material's own tab bar, a text-only serif tab bar, DM Sans everywhere, Playfair and Instrument Serif in place of Newsreader, the Gallery edge to edge, one tint for the title and search bars.
**One way to move (1.0.8, the owner: "half of the places we allow the posters to zoom … and half of the times we just slide … I would want it to be uniform"):** every page, whatever opened it, slides in from the right over the page under it, which drifts a quarter left and dims; Back reverses it and follows the finger during Android's back swipe (`Motion`: 220 ms in, 180 ms back since 1.0.9, the owner: Instagram's is "a lot faster"). Pages are one stack: search, the story card and Share with friends are routes too (`Route.Search`, `Route.Story`, `Route.Invite`), not layers of their own. `Nav.layers` holds what's on screen; `open` / `replace` / `back` move them, and a move started before the last one ended carries on from there. The log's date page and recording view and Keep a line's film picker are `OverPage`s and move the same way. A tapped tab switches at once (the owner kept that in 0.95.10); the long-press lift is unchanged, and a page opened from it (`PeekAction(opens = true)`) comes in straight away while the lift settles under it. **Gone, don't bring back:** a Gallery poster's page zooming out of it (tried in Dev in 1.0.9; "we wanna keep the app uniform"), posters flying into pages (0.50–1.0.7, `Shared.kt`), cards growing into pages, the crowd's graph moving, scrolling a tile into view before it opens, fade-through, "fade animations v1" (`FadeV1`). Never give a page its own transition. `PageLayer.hashCode` must stay the route's: `rememberSaveable` files a page's state under it, and 1.0.8's identity hash made every page forget it on Back. A page's own `BackHandler` is only for when Back would lose something (enabled then, not always), or the swipe can't follow the finger. A page whose film or watch is gone uses `BackWhenGone()`, never `LaunchedEffect { nav.back() }`; one that opens with the keyboard uses `FocusWhenIn`.
**A lift under the Add button (1.0.3, the owner: the button blurred and lost its shadow while the poster was still behind it):** while the lifted copy overlaps the button, `PeekLayer` draws a still `FabCopy` of it in front (`PeekClear.fabFace`), the real one hides and keeps its shadow (`PeekClear.fabHeld`); once the copy is clear they cross-fade into the blur in 120 ms, and back on close. `Images.anySize` gives a poster not cached at its width the same picture at another width, and `Poster` cross-fades only from the empty tile.
**What you press:** buttons are fully round, chips have Material's corners; **the floating button is Material You's squircle** (`FAB_CORNER` 16 dp, 1.0.9; 1.0.8 made it a full pill and the owner disliked it). **Top bars** take Material's own scrolled tint, as in 1.0.0 (Pure black doesn't). **Rows with an icon** are `SettingRow` / `SettingSwitch`, in Settings and on the log.
Title pages take their look from
the blurred poster in both modes. **Lists are
Material list groups** (as in Android 16's notifications: `Browse.Pill`/`Surface` with `groupShape(i, n)`, big
corners at a section's ends, small between, `ListGap` = 2 dp), one LazyColumn item per row, never free-floating
cards. Section headings scroll with the list (sticky headers read as a second bar). **Every heading and inline line in lists
starts at `CONTENT_INSET` (20 dp from the card/grid edge, 0.77); in poster grids headings are flush with the first
poster column (`GRID_INSET`, 2 dp optical nudge, 0.78)**: Diary (both views), year line, shelf, Watchlist
groups and its row posters, Tonight's Mood, Rewind, Lines, year page, Group titles, the title page's sections; see
DESIGN.md. `FastScroller` on long lists.
**The end of a list (0.93.2, `EndCount` in Browse.kt):** the Diary and the Watchlist, in every view, end with the
count ("28 films · 2 shows", distinct titles; the Watchlist's segment counts its own), muted bodySmall, **on the
floating button's line, in the empty space to its left** (start at the view's heading inset). The item *is* the
list's bottom room (`LIST_END` 112 dp), so the list pads 0 at the bottom when it shows (not while searching: the
result line says it). Don't add it as a row above the button again.
**Messages (0.93.1, Gmail's way):** `RivediSnackbarHost` (Components.kt) puts snackbars at the very bottom (no
80 dp padding) and sets `Nav.lift` from its height; `FoldingFab` rises by it (animated) and settles back. A swipe to
the right dismisses one (`SwipeAway`). Toasts with Undo where an action leaves no visible trace: pin/unpin
(`togglePin`), Remove from watchlist (`removeFromWatchlist`, Undo restores date added and pin via
`Store.restoreWatchlist`), Add to watchlist on the title page, hiding the Diary's card (`SpotPrefs.undismiss`).
**Long-press (0.93.11, `Peek.kt`, the owner's design): an anchored floating window, the same everywhere**: Diary and
Watchlist, Gallery tiles and List rows, Watching too. The pressed poster/row stays exactly where it is and lifts (scale
1.14 for a poster since 0.94.27 (1.06 until 0.94.24, 1.10 in 0.94.25), its corners easing 4 → 12 dp, 1.03 for a row; a 1.5 dp `Brand.Cream` outline at 85 %; a soft shadow; a faint halo in the poster's
glow colour) and is drawn again over the rest, which blurs 10 dp (`peekBackdrop`, a live blur: the owner's call for
this moment only) and darkens 58 %. **Posters are low resolution: never scale one past 1.14 (the owner's ask, 0.94.27).** The floating button's shadow fades out with the lift (`FoldingFab` reads `Nav.peekAmount`): blurred, it read as a dark ring. One window, screen width
less 16 dp a side, 28 dp corners, 1 dp hairline (white 7 %), shadow; above the row if it's in the lower half, else
below, 14 dp away, inside the safe area; tinted with the poster's glow (~30 %, `heroAlpha`-capped) on the edge facing
the poster. Content: the name in the serif (26 sp, 2 lines), `peekMeta` (year · director · runtime; shows: run ·
seasons only since 1.0.9, the owner found creators and episode length too much for one line), your part (Diary: tonal `ScorePill` + "Watched 8 Dec 2026" / "Rewatched …"; Watchlist:
`PeekImdb` "IMDb 7.7", the number in cream; Watching: "At S2 · E3 · 3d ago"), then three equal buttons
(`PeekAction`, 54 dp, 16 dp corners, white 7 %, icon over label): **Diary** Story · Edit · Delete (0.94.41, the owner: into the bin with Undo; Log again went, it didn't fit the window); **Watchlist**
Pin/Unpin · **Log** (`PeekStyle.PRIMARY`: cream fill, ink) · Remove (`DESTRUCTIVE`: coral); **Watching** + Episode
(`Shows.plusOne`, Undo) · Log (finish) · Remove (stop watching, Undo). **The window adds only what the anchor doesn't show (0.93.14, `PeekAnchor`):** a lifted **poster** (Gallery) gets the
full header above; a lifted **row** (List) already shows the name, date and score, so its window is compact: one muted
line (`peekRowLine`: films year · director · runtime, shows years · seasons, the Watchlist adding " · IMDb 7.7") and the
buttons, no name, score or date (0.93.11 repeated them: two pills, the date twice). Only one score is ever visible.
Tap the lifted poster: its page; tap outside, Back or swipe the
window: dismiss. Remove (`collapses`) dismisses, shrinks the poster away, then removes with the Undo toast. Motion:
one no-overshoot spring (~200 ms), the window fading in and sliding 8 dp out from the poster's side. **Nothing changes
in a single frame (0.93.15):** a row's corners go from its grouped shape (24 / 6 dp, `rememberCorners`) to the lifted
24 dp each on its own (`LiftShape.at(t)`) on that same spring, and back on dismiss; the cream outline and the shadow
fade on it too. The copy is drawn square (`RectangleShape`) and clipped by the layer to the animated corners. **0.94.1, steadier:** the window's place is decided once at press time (`Placement`, `below` remembered) and never
follows the finger or flips; **press-drag-release** (`Modifier.liftDrag` on the element, outside its clickable: once
lifted it consumes the rest of the gesture, so the list never scrolls, and reports the finger to `PeekTouch`; the
button under it is lit, release on it runs it, release after a drag elsewhere closes, release without a drag leaves it
open). On the Gallery tiles and the Diary's rows. **Every List row uses the action pill instead (0.94.31: the Watchlist's and Watching too, `LiftedRow`; the
window's buttons are the pill's `PeekChip`, the main one a soft white 12 % fill since 0.94.33, not solid cream; a lifted row's score pill turns solid with the lift, `LocalPillLift`)
(`PeekAnchor.PILL`, `ActionPill`):** the row lifted on `#232327` with the cream outline (0.94.2; `Pill` sets its
content colour to cream, so the copy's text is never dark), lit from the poster's side in its glow colour (0.94.3,
`Pill(tint = …)`; 0.94.13: the surface and the glow blend from the row surface by `LocalLiftProgress`, out and back, so letting go never snaps), a round pill of Story · Edit · Log again 10 dp above (or below) it, styled like the Gallery's
window (0.94.3: its surface tinted by the glow on the edge facing the row, the white 7 % hairline), no meta line; a row that wouldn't fit with its pill between the top bar and the tab
bar slides there first (200 ms) and back on close. **0.94.4: every lifted element does this** (a Gallery poster half
under the tab bar slides up, its window above it): the plan is made at the window's first measure, when its height
is known, and the window shows once the slide has arrived. **0.94.5, the tab bar is always in front:** the layer draws the lifted
element, its window and its halo only above the tab bar (`clipRect` at its top), so an element pressed half under it
slides out from behind it. **0.94.24, the header and the floating button too:** `PeekClear` holds the live
coordinates of the `QuickReturnBar` and the `FoldingFab` (each registers itself); the layer reads them at the lift,
clips everything below the header's bottom (the search bar's while it shows, else the top bar's) and cuts out the
button's rect, and the plan keeps the element below the header and, in the button's column, above the button.
**0.94.27 (the owner):** only the element is kept behind them; the window may sit over the header and the button (only
the status bar and the tab bar limit it), so nothing slides unless it must; on a tie the window takes the natural side
(below in the upper half; 0.94.29: it wins unless it costs 48 dp more movement than the other side). A tap on the
window opens the page; **the window doesn't drag at all (0.94.29; 0.94.27's damped drag felt unfinished)**: tap outside or
Back closes it. **The halo is clipped only by the tab bar** (0.94.29: cutting the button out of it drew a dark ring). A
poster in the first or last column grows from its outer edge (`TransformOrigin` x 0 / 1), so it stays in line with the
window's edge; the middle column and rows from the centre. And
press-drag-release counts a drag only past max(2.5 × touch slop, 24 dp), since a finger rolling as it lifted closed
the window it had just opened. Elements opt in
with `rememberLiftAnchor` + `Modifier.liftAnchor` + `Nav.lift(PeekSpec)` (the anchor keeps the *full* rect, never
`boundsInRoot`, 0.93.8). The Watchlist's long-press `DropdownMenu` went with it. Don't bring back the grown card or the
iOS-style menu (0.93.2–0.93.10).
**Selecting several (0.94.37, `Select.kt`, the owner's ask):** ⋮ (`TabMenu(onSelect = …)`) → Select, in the Diary and the
Watchlist, both views; **never from a long-press** (the owner: long-press stays the lift and its menu, unchanged, also
while selecting). `object Select` holds the scope and keys (`d:` watch, `t:` watchlist title, `s:` a watching show's
watch); a tap ticks (`SelectMark` on the poster, the row a step lighter), and `SelectionBar` replaces the floating button:
Delete (Diary, confirm, into the bin, Undo) or Pin/Unpin · Log (date unknown, like Add past watches) · Remove (into the
bin) · Stop (Watchlist, Undo each). **No All (0.94.39, the owner).** ×, Back or leaving the tab ends it.
**The bin (0.94.39, the owner: deleting must never be unrecoverable at a tap):** `Watch.binnedAt`, `Title.binnedAt` and
`Title.unlistedAt/Was/Pin` (a watchlist removal, remembering date added and pin); `gone` = deleted or binned, and every
read hides `gone` (`Store.title/diary/watchlist/watch/lines`, Export, Ladder, Tonight's library). `Store.binWatches`,
`binTitle` (its watches binned at the same instant, restored with it), `unlist`; `restoreWatch/Title/Unlisted`;
`Store.bin()` lists `Bin.Item`s; `purgeBin` at load deletes for good after `Bin.DAYS` (30); memos stay on disk and in
Drive while binned. Settings → Your data → Bin (`BinScreen.kt`): Restore, Delete for good and Empty bin (both confirm). Rows say only what helps you remember the thing (0.94.41, the owner): a watch's date and score, a title's year and director (+ watches), then days left; no "Diary entry" / "Off your watchlist" labels. ⋮ → Select's icon is `Checklist`.
Screens never call `deleteWatch` / `deleteTitle` / `setWatchlist(false)` for a user's delete or remove: those are the
bin's own "for good" and internal undo paths only. Logging or re-adding a binned title takes it out of the bin.
**`SearchPage` (1.0.7):** the lists' `SearchField` and rows. For `SearchFor.LOG` it opens on your watchlist (pinned first, only what's out), narrowed as you type (three at most) above the web results; picking one there needs no lookup.
**No bottom sheets at all (0.81)** (the owner finds them jittery even at 120 Hz): "What did you watch?" is
`SearchPage`, the story card `StoryPage`, Share with friends `InvitePage` (pages like any other since 1.0.8), "When did you watch it?" `WhenPage` over the log; the sort/view menu is an
anchored `DropdownMenu`. **Scroll positions (0.81, `rememberKeptListState(name)` in Browse.kt):** every list (but the title page's, which opens at
its top every time since 0.94.7, the owner's call) keeps its index
and offset per page (`LocalRouteKey`, `ListMemory`, one per `Nav` so a reopened app starts at the top, `reopenedAtTheTop`; popped pages forget) and re-applies it once enough items have
laid out, so late rows (Rewind's insights) no longer leave it clamped lower. **Fast-scroll bubble:** labelled by the
row under the thumb, and stops `FAB_CLEARANCE` above the bottom so it never covers the floating button. **The track
starts below the floating search bar (0.93.13, `FastScroller(clearTop = headerHeight() + QuickBarSpace)`, Gmail's way):** the thumb,
bubble and drag strip never pass under the search bar, whether it's showing or slid away.
**Posters (0.81):** half the heap's size for decoded posters (`Images.mem`, 1.0.9: 128 MB on most phones; an eighth held one screen of the Gallery, so opening a film pushed the grid out and it loaded again on Back; `Images.trim` in the background; every Gallery tile loads at `galleryCellWidth()`, so a pixel's difference between columns isn't a second copy), `PrefetchPosters` loads a screen ahead in poster grids,
and a loading tile is plain (the title's name only when there's no poster to wait for). **Sharpness (0.90):** films
ask for the English Wikipedia file itself, not a scaled thumbnail (`Wiki.original`: non-free posters are ~220–300 px
by policy; Commons files and SVG thumbnails stay thumbnails, asked at 1000 px); `Store.sharpenPosters` moves the
journal's old thumbnail URLs once at start (no updatedAt bump; the glow follows). Shows keep TVmaze's `original`.
`Images.decode` subsamples, then scales once (bilinear, no sharpening) to the tile's width. **Disk (0.94.48):** `cache/images/` keeps each poster as a 600 px WebP (q80, `Images.STORED_PX`), never the raw download; at most 100 MB (`PosterDisk`: LRU by `lastModified`, trimmed to 90 MB, files of no journal title first, then journal posters; order tested in `PosterDiskTest`). Search rows (`Poster(persist = false)`) and the story / invite / year cards (`Images.load(…, 2000, persist = false)`) fetch into memory only. Don't write raw downloads to disk again. **Slow-down replies (0.94.49):** a 429 / 503 from the image host pauses every poster download for its Retry-After (else 2, 4, 8… s, `Images.backoffMs`) and retries, up to 5 times, before a poster counts as failed; 0.94.48's one-time wipe re-downloaded everything at once and Wikimedia's 429s left half the posters blank.
**Type sizes are as they stand (0.94.21):** 0.94.20 shrank the Diary rows, month headers, year line and the Watchlist's Films / Shows line and moved them to the large title's edge; on the owner's phone it was far too small, and 0.94.21 put back 0.94.19 exactly. Don't shrink text below these values again without the owner seeing it first. **List rows are lean (0.93.11, the owner: the List is for reading and scrolling, the Gallery shows posters):** a 44 dp poster (`ROW_POSTER`, was 52) and 10 dp above and below (`ROW_PAD`), 86 dp a row (was 102), in `PosterRow` and `WatchingRow`. **List rows are one family (0.93, the owner's ask):** every row's title is one line ending in "…" (`PosterRow`'s
`titleLines` = 1, `WatchingRow` too, and poster captions), and every muted second line uses `rowSub()` (Browse.kt:
bodySmall since 0.93.1, the owner preferred it to 0.93.0's bodyMedium; tabular figures): the Diary's day, the Watchlist's `YearLine(style = rowSub())`, Watching's "S2 · E3"
and its "3d". Don't give one list its own size again.
**List manners (0.51, `ListManners` in Browse.kt)** for the Diary and Watchlist: a new sort/direction/view scrolls to
the top; starting a search saves the position, clearing it restores it; Back with a search clears it first. Each tab
has its own saved state (`tabSaved` in MainActivity), Rewind's sections are cached (`RewindCache`) so the list is
whole on return. `FastScroller` (0.51, 0.52): position estimated in pixels from measured row heights (`Extent`; item-count fractions jittered because headings and rows differ), the same estimate for dragging, gentle fades, grab without a jump, one conflated scroll.
The **search bar** (`SearchField`): 44 dp pill, "Search N titles", and the sort/view as a plain sort icon at its end (0.94.7: `Sort`, 18 dp, 16 dp from the bar's end like the glass
from its start; 0.94.6 had a tune icon, before that a labelled "Date ⌄" capsule) opening `OptionsPanel` (0.94.24, leaner: sorts as plain text rows, the views one slim icon-and-name row, the choice a soft grey fill with cream text; 0.94.7: a choice applies and closes it). In the Diary and
Watchlist it's a **`QuickReturnBar`** that moves with the collapsed title as one header, driven by `QuickBarState` through `Page(header = …)` (1.0.9, the
owner's ask, after Instagram's; Rewind has the title alone): **down**, it leaves with the list 1:1 (`onPostScroll` consumed, so the large title collapsing doesn't move it) and only
the tab bar stays; **up slowly, it stays away**; it comes back, and the Log/Add `FoldingFab` opens, only when a scroll up is faster than `QUICK_OPEN_SPEED`
(1000 dp/s, smoothed, for 24 dp) or a flick; within reach of the list's top it arrives with the list (`shown()` never leaves a gap). Halfway it settles to the
nearer end (`onPostFling`). Pinned at the top and while searching. Both views, the owner's question, one rule. The content of such a page reaches up behind the header, so a list pads its top by
`headerHeight()`; a plain strip keeps the clock readable. (0.73–1.0.8 moved only the search bar and any scroll up brought it back; `FabState` still drives Lines' button.) Lists pad by `headerHeight()` + `QuickBarSpace` (60 dp: the field with
even 8 dp margins above and below). Keep it plain: a fade under it (0.43) was rejected as over-engineered.
Settings and "Add past watches" live in the ⋮ (`TabMenu`) on each tab.

**Settings** (`SettingsScreen.kt`, 0.52; 0.94.36 in the Diary's look): serif title, headings as the Diary's months
(`SettingsHeading`: labelLarge, cream, sentence case, at `CONTENT_INSET`; not `Group`'s grey caps), rows local to the
screen (`SettingRow` / `SettingSwitch`: plain muted 22 dp icon, no `RowIcon` circle, titleMedium over a muted
bodyMedium line, no chevron), no coral. Look (Pure black, since 0.93.12 the app is dark only) · Voice memos
(Transcription language → `Route.LanguagePage`, each language with its `SpeechSupport` status) · Sync (Drive; **`DriveRow`, 0.94.80, the owner's ask (three stacked lines looked cluttered):** the row's one line is the account (or Off / a connect error), then the split switch; while on, a slim strip under it aligned with the text, after an inset hairline: the sync state left ("Synced 2 min ago", Syncing… with the Sync icon turning, Waiting for Wi-Fi, Paused, an error), the space right ("4.6 MB · 26 memos"); 0.95.1: the state never wraps (only an error may take two lines); keep every row's description one line. The space Rivedi takes there ("4.6 MB · 26 voice memos", `Drive.measure`, 0.94.42: sums the app folder's file sizes, remembered in prefs, refreshed on opening Settings; its own "Space in your Drive" row was folded in in 0.94.69, the owner's ask; 0.94.76: a split switch, tapping the row syncs now and the space is measured again after every sync); **Use
mobile data** = `Net.mobileData` in Http.kt, governing Drive sync and the IMDb file) · Your data (Back up, Restore,
Export, each saying what it makes) · About (version/updates, **What's new** = `ChangelogPage`, 0.94.42: `Changelog.parse` (logic/Changelog.kt, tested) over CHANGELOG.md, which `changelogAsset` in app/build.gradle.kts copies into the APK's assets, so keep CHANGELOG.md's `## [x.y.z] - date` + `- ` bullet shape; source, the privacy line, data
credits; TVmaze's CC BY-SA needs the credit and link, keep it). No sheets in Settings. **Font: none (0.93.6, the owner's
call).** The sans is **DM Sans, fixed**: Google Fonts' variable file bundled in `assets/fonts/DMSans.ttf` (OFL, licence
beside it), one `wght` setting per weight (`Fonts.load` for Compose, `Fonts.typeface` for the story cards); the
serif is fixed too. 0.52–0.93.5's Settings → Font (downloaded Google Fonts) is gone, its files deleted once: don't
add a font choice back. `withFont` also sets the Expressive emphasized styles. No IMDb or TVmaze switches.

**Tabs: Diary · Watchlist · Rewind** (0.40; Lines was the third tab in 0.38–0.39, Explore a tab until 0.38).

**Films first, series with their own rhythm (0.76, after friends found films and shows mixed everywhere; take 2 in
0.80).** **The show, not seasons (0.80):** a show's Diary entry is the whole show by default (a new TV log starts
`whole = true`; Finished on the progress page opens the log with `whole = true`, seasons cleared); one season (or
several) can still be picked in the log's Seasons chips. `Shows.part(w, t)` is the only way an entry's coverage is
shown: nothing for `whole` or when `seasons` covers every season of `Title.seasons`, else "S3" / "S3–4" / "S1, S3"
(Diary rows "The Office · S3" + TV mark, title page, insights' `named`, story card). Stored data is never rewritten.
Episodes are progress only, never reviewed. **Watching lives in the Watchlist, first in the list (0.80, on Shows then; it was the Diary's shelf in
0.76–0.79):** a "Watching" section first (`Store.shelf()`, most recently moved on first, through the same search),
then the watchlist's groups. List = `WatchingRow` (poster, title, "S2 · E3", muted `Spotlight.since` on `updatedAt`
on the right: "Today", "Yesterday", "3d", "2w", "3mo"); Gallery = the poster, its lifted card saying "At S2 · E3". Starting a show takes it off the watchlist (`Store.saveWatch`), so the filter's Shows count
= unstarted watchlist shows + shows in progress. Tap → **`ProgressPage`** (a page, not a sheet: big
"+1 episode", which rolls into the next season past a known last episode (`Shows.bump`), becomes "Finished" at the
show's last known episode (`Shows.done`); Season/Episode steppers; a tonal Finished → `Route.Log(finish = true)`;
Stop watching with Undo). "Start watching" / "Watching · S2 · E5" on a show's title page (`Shows.start`: resumes a stopped watch,
else the season after the last finished, E1). `Spot.StillWatching` is gone from the card slot: the shelf replaces it.

**Diary** (`DiaryScreen.kt`) = the watches you finished, and nothing else (0.80: no Watching group; its headings are
only dates or rating bands). Show rows read "Arcane" + TV mark, or "Arcane · S2" for part of a show. Top of the list, in order: the
update card, the year line (`yearLine`: "14 films · 1 show in 2026 ›" → `Route.YearPage`; shows count as shows
since 0.81, as on the year page, the year card and the ending page; it replaced the "2026 so far" card in 0.41
and left the title bar in 0.42 so it scrolls away), then **one card slot** (`SpotlightCard`, hidden while
searching): an action first (`StillWithYou` = Memorable 2–14 days on, for any watch with its headline score (0.93.16: no Advanced switch); `Unrated` = finished in the
last 14 days without a headline score), else a
memory (`Memory`: Rewind's on-this-day, one with a memo first, memo playable on the card; or `KeptLine`, the line of
the day), else nothing (an empty diary never shows it). **Even spacing (0.67):** search bar → year line → card → first heading all 16 dp apart (0.94.28 / 0.94.30, matching the Watchlist's line; was 20, card → heading 12; the card pads 4 dp below, the first heading's top is 12 dp, later ones 20). Only action cards have × (`SpotPrefs.dismiss`, per watch);
memories rotate daily. **The card slot is a `HeroCard` (0.89, Spotlight.kt; `SpotCard` per kind, `MemoryHero` also
for Rewind's on-this-day):** one shell, fixed `HERO_HEIGHT` 152 dp for every kind (the page never jumps), the card
surface with `heroGlow` (poster glow colour from the left, capped by `heroAlpha` so it's never darker than the page;
0.87–0.88's blurred, darkened artwork was reverted), 120 dp poster, muted label, serif name (`HeroTitle`), then the
date + tonal pill (memory; a memo plays from the corner), the quote in serif italic (line you kept), or the button
(actions, × in the corner; 0.92: the label is the question alone, "Still with you?" / "No score yet", and when sits muted beside the button, "2 days ago", since the combined label was cut off beside the ×). No review text anywhere on it. Views: **List** (the default; 0.82 replaced Compact;
0.83 the Watchlist's row; 0.89 poster · title + day · score): `ListRow` = `PosterRow` (Browse.kt), the second line the
day muted (`whenOf`: "Fri 11" by date, "11 Dec 2026" by rating; 0.87 dropped dates and 0.88 tried your verdict there,
both reverted), a show's TV mark and "· S3" inline (`titleSuffix`), the coral `ScorePill` in a fixed 44 dp slot (no
pill when unrated). Films carry no kind mark; the Watchlist marks shows the same way on All, and nothing when it shows one kind. A
saved `COMPACT` reads as List, a saved `POSTERS` as Gallery (0.93.5: Posters was removed; its year groups, `PosterCell` and captions went with it). **The List row since 1.0.9 (the owner, after trying six sizes and ten score colours in Dev): poster (36 dp), name, score, one line, 73 dp a row.** No day, no TV mark ("S2" stays, muted): the old row was "so much text that's written". **The score warms as it gets better** (`ScorePill(tenths = …)`): grey under 8, soft coral from 8, full coral from 9, **and each month's best is always full coral** (`monthBest`, tested, of the whole diary; equal bests all; by date only), the owner's pick over a coral Log button or coral month names so a month of 7s keeps an accent; coral on every row looked "a bit cheap", all grey had "so much lack of accent". Turned down, don't bring back: scores in the film's own colour (bold, soft, a hint; "very cheap"), a ticket or a coral line for a score, rows lit by their poster, plain numbers without a pill, a poster filling the box, two across, the score beside the day, the day leading the row, the month as the group's top box, a page per month. **Undated watches sit under "Date unknown" (`UNDATED`, 0.93), last:** "Earlier" claimed they came before
everything else, and they could belong anywhere. **Gallery** (0.93; it replaced Posters in 0.93.5, the owner's call:
"seamlessly skim through all the movies"): every poster in the sort's order as one
grid, three across, `GALLERY_GAP` 2 dp, 4 dp corners (`GalleryTile` in Browse.kt), no captions, badges or headings
(the scrollbar bubble still names the month or band). **0.93.1:** the wall starts right under the search bar (no
year line or card slot in Gallery: they belong to reading the diary, in List), 16 dp below the search
bar (0.93.2, as the Watchlist's wall does); **long-press opens the anchored window** (0.93.11, the owner's design, "mockup v2", replacing 0.93.2–0.93.10's
peek; see **Long-press** above). Sorts: **Date watched** (months) and **Rating** (`Band`s named Goated/Great/Good/Worth it/Not for me/Unrated). Search covers your notes too (index built off the main thread).

**Year page** (`YearPage` in `Spotlight.kt`; 1.0.7): years as a `SwitchBar`, the numbers card on Rewind's surface (films and shows side by
side, each over its hours; shows' only where TVmaze counted the episodes), facts
(Goated, 9 or more, most watched genres, busiest month, rewatches), your best five as `PosterRow`s (the old `DiaryRow` is gone). **Share your year** (top bar, 0.46) →
`Route.YearCard` (`YearCardPage` in StorySheet.kt, a page, not a sheet): `Insights.recap` (tested; same thresholds as
the insights) → `Story.yearCard`, a 1080×1920 placard-style card in bundled Newsreader (`R.font.quote_*`): counts,
hours, top rated with poster, hot take, grew on me, most-used word. No review text.

**Watchlist** (`WatchlistScreen.kt`) = a herd that only grows. Pinned titles first (long-press: the window's Pin / Log / Remove).
**One list for films and shows (1.0.9, the owner: getting rid of the switch that "permanently stays there" under the
search bar "is the good idea", and "just one list lets you have the immersive experience").** All (the default), Films or Shows is the
top row of the search bar's menu, over the sorts and views (`OptionsPanel(kinds = …)`); a separate "All ⌄" in the bar
was tried for an hour and the owner disliked it: don't bring it back. The field says what the list is ("Search 140
titles", "119 films", `searchHint`) and the menu's icon gets a small coral dot (`SearchField(marked = …)`) when it hides
something. `WatchlistPrefs.segment` (null = All, pref `show`). Changing it goes to the top and
fades the list in; the collapsed bar says "Films" / "Shows" when filtered, "Watchlist" on All. No pager, no swiping
between lists, no `KindPill` (0.76–1.0.8 had a switch, pinned tabs, a line or a pill): don't bring a row back under the
search bar. Shows you're watching come first; in the Gallery they carry a small badge, "S2 · E3"
(`GalleryTile(badge = …)`, cream on see-through ink), pinned titles a small pin in the same place (`pinned`, the owner's ask), and in the List on All a show has the Diary's TV mark. The Gallery is
the default view. The list pads its top by `headerHeight()` + `WatchlistTop` (= `QuickBarSpace`).
**Pinned and Watching have no heading (0.94.32, the owner):** their rows identify themselves (pin badge; "S2 · E3"), so they sit under the search bar like the Diary's card (`gap`: 16 dp from the field, 16 between such groups; scrollbar marks kept); month and IMDb band headings stay.
Views: **List** (default: notification-style row with a small poster, title, `YearLine`) and **Gallery** (0.93;
it replaced Posters in 0.93.5, a saved `LARGE` reads as Gallery: Watching then
the watchlist as one poster grid, no headings or captions, `GALLERY_TOP` under the header; long-press opens the window, as everywhere).
**Sorts (0.94.30, the owner: three plain rows, no arrows or tap-again flips):** **Newest added** (the default,
`ADDED_NEW`), **Oldest added** (`ADDED_OLD`) and **IMDb rating** (`IMDB`; in the Diary's `Band`s on IMDb's score:
Goated, Great, Good, Worth it, "Below 7" (never "Not for me": it's IMDb's score), then "No IMDb rating"; Metascore and Tomatoes fill in late and sort badly). **The Pinned
section shows on Added, newest and oldest first** (0.94.28, the owner's ask; before, newest only); by IMDb, pinned titles sit in their place.
Month headings are the Diary's (`Fmt.month`: "December", "October 2025"; "This month"/"Last month" went in 0.93).
Release year (Newest/Oldest first) was removed in 0.91: don't bring it back. Removed enum names (`YEAR_NEW`,
`YEAR_OLD`) read as Recently added. **Tonight** is an icon in the top bar (1.0.9, the owner's idea; `TonightButton`: a coral clapperboard on a 40 dp coral circle at 15 %). **It asks at the right moment only (the owner: "a bit more intelligently"; `TonightAsk`, logic/, pure, `TonightAskTest`):** once an evening (5 pm to 3 am, pref `tonight_asked`), never once you've logged a watch or moved a show on that evening, or been in Tonight. It says what fits: "More of The Office?" (a show moved on in the last 10 days), "A film tonight?" (Friday and Saturday before 10 pm), "Something short tonight?" (after 10 pm, films under 2h), else "Something for tonight?". It springs open with a small bounce 0.7 s after you arrive and folds to the icon after 4 s or as soon as you scroll; tapped while asking, Tonight opens on just that (kind, and Under 2h). Otherwise it opens Tonight on films, or on shows when the list shows only those.

**Tonight** (`ExploreScreen.kt`, `Route.Tonight`, a page since 0.42). **Its look since 1.0.9 (the owner: "make it fit
the rest of the system better and also keep the stage view"):** the app's own pieces only. **Films or shows is chosen one way in the whole app: the top row of the sort icon's menu** (`TonightOptions`, the icon in the top bar; Films · Shows, then the length, then Unseen · Seen · Both; coral dot when it leaves something out). A `SwitchBar` for it lasted a day: the owner didn't want "a new design language" beside the Watchlist's. The page opens on the stage; the spotlight's genres, name and facts in the title page's order
and type (spaced capitals, serif, `DateLine`). No chips, no genre pills, no Reset beside them ("Nothing fits" has one).
**A swipe on the name turns one title (1.0.9, `nameTurn`, tested):** the fast scrub (0.31–1.0.8) "just goes through all
of the movies", the owner; don't bring it back. The **pool** (0.47, `Pool`: Unseen ·
Seen · Both, `pooled()`, tested) reset to Unseen every time Tonight opens (by the Watchlist's Tonight button; never
remembered: finding something new is the main job). Unseen: your order (pinned first). Seen/Both: by your score,
highest first (Both then adds unseen in your order); seen = a finished watch, still-watching counts as unseen. Seen
posters get the `ScorePill`; the spotlight adds "Last watched Dec 2026"
(`Found.last`, `lastWatched`) and a **Log a rewatch** button. Moods (tiles, counts, covers) follow the pool. On the **Stage**: a circular `HorizontalPager` like a
revolver cylinder (neighbours rotated/scaled). **0.95.16, the owner's pick ("poster as light"):** the spotlight is a
small sharp poster (`STAGE_POSTER` 140 dp, 14 dp corners, a soft shadow; Wikipedia posters are ~260 px, so it was
stretched ~2.5x and blurry at 214 dp), neighbours smaller and dimmer; **the page is plain (1.0.9, the owner:
"do we really need to color the whole background?"):** `stageGlow` is a round light in the poster's glow colours behind
the spotlight (190 dp), drawn by the stage itself so it scrolls with it. 0.95.16–1.0.8's `TonightBackdrop` (the blurred
poster across the page) sat on a layer of its own and slid apart from the page while the title folded: don't bring it
back. Then: the faintest tick per step (`Tick`: PRIMITIVE_LOW_TICK at 0.25, ≤ 1
per 90 ms; stronger ticks were rejected), flings up to 12 titles, two titles don't loop.
**Shuffle** spins it: always `Reel.SPIN` (16) posters, dealt ahead and loaded before it is pressed, landing on any title (1.0.9; it ran through the whole list until then, all empty tiles). `StageSpot` keeps the title in the spotlight for when you come back from its page. Choices: the **length** (films `TimeFit`: Under 2h, 2–3h, Over 3h; shows, 0.94.18, `EpisodeFit`
by the average episode: "~30m" (under 40) or "~1h", 0.94.30: no "About … episodes"), **Films | Shows** (0.94.18, the owner's call: Tonight
opens on films, or on shows when the Watchlist shows only shows, `ExplorePrefs.opened(kind)`, and Reset goes back to it; with Shows, what you're
watching comes first at its next episode, "Up next · S2 E6", tapping it opens the progress page; then unstarted shows;
nothing that isn't out yet, films or shows, `Title.isOut`), the **Mood** tiles (multi-select, animated), Reset. **No search** (removed in 0.51:
the Watchlist's job). `stageGlow` reads page and offset apart (`glowSpot`, tested), because the looping
pager sits near Int.MAX_VALUE / 2, where "page + offset" as a Float rounds to 128s. No grid, sorts, filters
page, seen filter, decades or sliders (all removed in 0.41; the owner rejected sliders as not subtle). **Mood covers
(0.43, `moods()`, tested):** the purest of your titles for that genre (first-listed genre first, then fewest other
genres; it must be first-listed or have at most one other genre), never an Animation title for a non-Animation mood
unless nothing else fits, a different title per tile where possible (dealt scarcest mood first; if all its fitting
titles are taken, the purest repeats); a mood with nothing fitting gets a plain tonal tile with the genre's icon
(`moodIcon`).

**Rewind** (`RewindScreen.kt`, one magazine-like page since 0.94.51, the owner's mockups): under the serif title the period
as a `SwitchBar` (1.0.9, the owner: "just uniformity in the whole app"; "2026 | All time", never "This year"; `Span` in
`InsightPrefs`, kept while the app is open). **`SwitchBar` is the one switch between views of a page:** the search bar's
44 dp pill and colour with a sliding soft pill; also Tonight, Rewind's detail pages, Lines, the year page and "When did
you watch it?". It replaced the quiet words (`QuietSwitch`): don't bring those back or invent another. **Rewind's grid
(1.0.9):** `SectionHeading` (54 dp, text 10 dp above its card, every section has one) and `CARD_PAD` 20 dp inside every
card, in line with the headings. Every section follows the period. Then **1. Your year so far** (`GlanceCard`:
since 0.94.70 the sentence first in the serif, then three big figures, films, shows and hours, counted as the year
page counts them via `Rewind.numbers`; 12 month bars, this month coral, or up to 12 years for All time; since 0.94.75 no footer: a chevron sits by the
sentence and the card opens `Route.YearPage`, which shows the rewatches), **2. On this day** (in earlier
years, falling back to ±3 days: "This week, years ago"; `MemoryHero(talked = true)` adds "You talked for 6 min"),
**3. A line you kept** (`LineCard`: one line in the serif's italic with its film's hero glow, who said it, the film,
the day kept on a line of its own under the film in 0.94.79, gone from the card since 0.94.82 (the owner: it "doesn't need to be there"), shown instead on the film's lines page (`keptOn`, after the byline); Shuffle (see-through round buttons since 0.94.75) deals another via `LinesPrefs.seed`/`nextDeal`, Share → `Route.LineCard` → `LineCardPage` →
`Story.lineCard`, Placard style; "All n" → `Route.AllLines`; lines kept in the period, or all of them when none),
**4. Your taste** (`TasteCard`: a serif sentence with the band word coral, a strip split by `Band` (since 0.94.75 each band a subtle tint, `BAND_TINTS`), and since
0.94.70 a one-line legend of band words and counts, no ranges (those are on the Score bands page); then up to four stats: most watched genre, your director (2+ films), sweet spot (the runtime bucket with the
highest share at 8+), decade; a stat hides below its bar; since 0.94.77 one grouped list, not 0.94.70's 2 by 2 tiles; since 0.94.79 `TasteRow` is laid out as a Diary row (its best
poster at 44 dp, `ROW_PAD`, the answer in titleMedium, "Most watched · 7 titles · 7 at 8+" muted, a chevron); director and sweet spot stay films only), then (0.94.75) **You and the crowd** (`CrowdCard` in
RewindDetailScreen.kt: the sentence and a small `Scatter`; was a quiet row until 0.94.74) and **5. How
you watch** (`SetupsCard`: per Setup, "8 of 9 at 8+" as a share bar, the lead coral, the top two only since 0.94.70; only once
two setups hold 3+ rated titles), then (0.94.55) **6. Your rhythm** (`RhythmCard`: a square a day, weeks as columns, Monday on
top; one row, with no month names since 0.95.8 (the owner: they cluttered it) (0.94.77 wrapped it into blocks of 13; back to one row in 0.94.79 at the owner's ask); since 0.94.75 days watched in three coral steps, empty days grey, today ringed in cream; this year the whole of it since 0.94.82, the Monday on or before 1 January to the week of 31 December, days still to come faint (`Rhythm.to`; 0.94.55–0.94.81 showed the last 26 weeks), the last 52 for All time;
"Longest run · 6 days, 3–8 Dec"; since 0.94.70 the weekday sentence, "Saturdays are for films.", leads the card,
and the seven weekday columns moved to the rhythm page, where they're rows), **7. Watchlist** (its own heading since 0.94.77; a serif sentence, "You've watched 5 of the 12 titles you added." with the figures coral, a neutral share bar, "Usually 37 days from adding a title to watching it." from `Watch.listedAt`; the title waiting longest as a Diary-style inset row, 44 dp poster, "WAITING THE LONGEST" in the card's small capitals above it and "On your list for 214 days" under the name (0.94.82; 0.94.79's one line was cut off on the phone) → its title page; no tint since 0.94.75) and **8. Your voice** (`VoiceCard`: "You've
talked about films for 4h 12m this year." with the time coral, the longest memo playable with its `WaveBars`, and the
top twelve since 0.94.79 (five before), each with how often it comes up, words or two-word phrases from thoughts and transcripts, `RewindStats.keyWords` with `Insights.STOP`, the top
three cream; no divider or tint since 0.94.75; on the phone, never sent). The numbers are `RewindStats` (logic/RewindStats.kt, pure, tested): counts only, **no averaged
score anywhere** (rule 5). `RewindData` is worked out off the main thread and cached per span (`rememberRewind`,
`RewindCache` in InsightsUi.kt). The 0.45 insight cards, `InsightPage` and `Route.InsightDetail` are gone (0.94.51);
`Insights.kt` keeps what the year card (`recap`) and the coming sections use: hot takes, changed your mind, words,
memo time, weekdays, months, streaks, watchlist (`Watch.listedAt`, stamped in `Store.saveWatch` since 0.45). No "not
enough data" text: hidden instead.

**Rewind detail pages** (0.94.60, the owner's mockup 4): every Rewind card and taste tile opens
`Route.RewindDetail(id)` → `RewindDetailPage` (`screens/RewindDetailScreen.kt`), ids in `RewindDetails.IDS`: bands,
genre, director, runtime, decade, setups, rhythm, watchlist, voice, crowd. Each page: the same `SwitchBar` period
line, the section's sentence in a card (since 0.94.70 with `RewindDetails.chart`: one bar per group when every group
is titles, up to six), then groups, each showing five rows and a "Show all n" row (`RewindDetails.shown`; six show
whole) (`GroupHeading` with a count aside such as "6 films · 4 at 8+")
of rows: a title as a `PosterRow` with a muted line and its own `ScorePill`, or a plain label with a count on the right. The crowd page's `Scatter` (0.94.75, redrawn 0.94.77): guides at 7, 8 and 9, a wash above the diagonal; tap a dot for the film and both scores under the chart, tap that line for its title page.
Share in the top bar → `Route.DetailCard(id)` → `Story.detailCard`, Placard cream, no review text. **You and the crowd**
(`RewindDetails.crowd`, 5+ rated films or shows with IMDb ratings; shows count since 0.94.77, the series' IMDb, "titles" once both are in): "You rate above IMDb on 29 of 46 films. Your hottest take:
Sinners." (the film's name in italic, not coral, because the scatter's one coral dot is the hottest take), a scatter
of your score against IMDb with a dashed diagonal, then "Higher than the crowd" and "Lower than the crowd" rows ("IMDb
7.6", "+1.5", the pill); no averages. Since 0.94.75 it has its own card on Rewind after Your taste. Since 0.94.77 the
scatter has no words inside the plot: a rounded plot, dotted guides with their numbers outside, dots ringed in the card's colour, the hot take coral with a halo; under it a one-line key and the film (the hot take, or a tapped dot) as a Diary-style row with its poster (0.94.79). Since 0.94.82 the plot is square, so a point on either axis is the same length and the diagonal runs at 45 degrees, with a guide at every whole score in range; the card and the page draw the same `Scatter` at the same size (both cards are `CONTENT_INSET` in from the page's 16 dp). Pages opened from Rewind slide in like any page (1.0.8). `rememberDetail` keeps its last result per page and span (`DetailCache`, by store identity as `RewindCache`), so a page has its rows on its first frame.
The pages are pure in `logic/RewindDetails.kt` (tested); `RewindData.crowd` says whether the row shows. Empty pages show
one muted line, and the Glance card still opens `YearPage`, the line card the film's lines.

**Lines** (`Title.lines`, `Line`: text, who, note, `watchId`, `starredAt`): typed or spoken by the owner, never fetched. **Keep a
line (0.94.47, `KeepLineScreen.kt`, `Route.KeepLine(titleId?, watchId?, lineId?, quick)`): one page for every way
in, adding and editing (the old `LineDialog` and `PickForLinePage` are gone).** Ways in: the launcher shortcut
(`res/xml/shortcuts.xml`, action `Launch.KEEP_LINE`, handled in `MainActivity.handle` → `Launch.keepLine` →
`Route.KeepLine(quick = true)` over whatever is open; a toast says "Line kept"), the ending page's quiet "Kept a
line?" link (`KeepLineLink`, with the watch), the title page's Lines section (shown for any watched title, ending in
`KeepLineRow`), and the Lines pages' buttons and Edit. `KeepLine.guess` (pure, tested): of the title page opened last
(`LinePrefs`, this phone only), shows moved on and watches logged, the most recent in `GUESS_WINDOW` (12 h), else the
film picker; tap the film card to change it. `KeepLine.watchFor`: the shelf watch, else a dated watch of the last two
days, offered as the "Goes with" chip (on by default). Lines kept free (no watch) are adopted by a new log of that
title within `ADOPT_WINDOW` (24 h, `Store.adoptLines`). Hold the mic (`HoldToSay`, audio/: a plain SpeechRecognizer
on the mic, no recording kept) to say it. Who said it: a field plus `KeepLine.who` chips (names used on this title,
then the cast). No sheets, no dialog but Discard. Quotes use `QuoteFont` (Newsreader bundled in `res/font`;
`FontFamily.Serif` is sans on OxygenOS, don't go back to it). `Store.putTitle` keeps them through refreshes.

**The Lines page** (0.94.63, `LinesScreen`, `Route.AllLines`, the owner's mockup 5): serif title, a search ("Search 23
lines, films, people", `LinesFeed.matching`: words, who, note, film) and two views as a `SwitchBar` ("All 23   By
film 11", `LinesPrefs.view`). **All** (`LinesFeed.sections`, pure, tested): starred lines (`Line.starredAt`, written
only when set, in Export) pinned in a headless group at the top, most recently starred first, then every other line
under the month it was kept ("December", "November 2025"), newest first; Material list groups (`groupShape`,
`ListGap`). `FeedRow`: the line in the serif (starred lines large and italic, the rest upright a size down, since 0.94.77), then an 18 dp poster, who · film, the star (`Store.starLine`;
coral `Accent.fill` when starred, the row's one coral) and the day; no glow; tap → `Route.KeepLine(titleId, lineId)`,
hold for Edit / Delete. **By film**: the poster grid → `FilmLinesPage`. The FAB "Keep a line" → `Route.KeepLine()`.
Starred lines come up first: Rewind's line card deals from the starred ones until Shuffle is pressed
(`LinesFeed.first`, `LinesPrefs.shuffled`), the Diary's line of the day takes a starred one two days in three
(`LinesFeed.ofDay`).

**Title page** (`TitleScreen.kt`, redesigned in 0.94 to the owner's spec, "the poster is on stage"; every constant is
in `DESIGN.md` → Title page). One scrolling, centred column for every title, watched or not (0.27–0.93's fixed
unwatched screen and full-width blurred header are gone): `StageHero` (poster 146 dp with shadow and hairline,
tap → `PosterViewer` (pinch to zoom up to 5× and pan since 0.95.19, the owner's ask; a tap still closes it, fading out since 1.0.8), a radial glow behind it, drawn past the hero so it fades
out with no band (0.94.1); genres; the serif name with balanced breaks; `TitlePage.dateLine`, 0.94.2: a film's full date
and runtime, "23 May 1980 · 2h 24m" with a dot; a show's run (`Fmt.years`), seasons and "1h 28m episodes", the last
on a second line if it won't fit), `RatingsStrip` (`TitlePage.ratings`: Tomatoes, IMDb, Metacritic, IMDb in the middle since 0.94.8, only what
exists, tap → Google), `PrimaryAction` (Log it / Log again; a show's Start / "Watching · S2 · E3"; `Fmt.waiting`),
**Your entries** (`LatestEntry` card with a round Share → story card; older `EntryRow`s, long-press shares; three,
then "Show all n" in place; tap → `Route.Entry` → `EntryPage` (0.94.35: the title page's language, small stage, score strip, Edit · Story, spaced-caps sections, `FactRow`s; Delete in ⋮; see DESIGN.md)), Lines you kept (plain rows → the film's lines), **Starring** (`Title.cast`, 3 names; `CreditLine` "Directed by" /
"Created by"; names → Google; 0.94.1's Released / Premiered line was removed in 0.94.2), **Search on Google** (`TitlePage.searchQuery`, " TV series" for shows). Top bar: back,
bookmark (watchlist, Undo), ⋮ (Share with friends, refresh, pin, link, remove; 0.94.25, the owner: Trailer, Wikipedia and Add a line removed); the
name fades into it once the big one has scrolled under it. Removed: the action row (Story → entry cards, Watchlist →
bookmark, Trailer → ⋮, Streaming/JustWatch gone), the overview (kept in the data, never shown), the wall of every
entry's full text. **Watch card** (now on `EntryPage`, 0.51, reordered 0.74): the score as a large `ScorePill` + "· n more"
expander, date small and muted ("Fri 11 Dec 2026"); then **Why this score** right under it (upright serif 20/28 sp, no
label); Thoughts (upright serif 17/26 sp, four lines + More, opening in place); memos as one `MemoStack` row ("7 memos
· 7:42", Play all via `Player.playAll`, tap for `MemoPlayers`) whose transcripts are **folded** behind "Transcript"
and **never offered when already in Thoughts** (`Tidy.covered`: ≥ 85 % of the transcript's words there); opened, a
transcript reads at full card width, upright serif, **tidied** (`Tidy.tidy`) with Hide and an Original toggle (the
stored transcript and Export are untouched); "Finished it" / "How memorable was it?" after that; details last, small
and muted: an older entry's own notes (`oldNotes`), "Cinema · Locked in · With someone" (`HowWatched.line`, only if
set), the story line. Nothing about the story (see `Extras.kt`). No high-res poster sources with non-commercial terms
(iTunes, TMDB).

**Log** (`LogScreen.kt`): see the layers row above. Since 0.49 "Talk about it" comes before the score (talk first,
rate after), and the "If you like" fields are `SoftField`s (filled, borderless), not outlined boxes. **Recording (0.44, the signature moment):** the mic (coral, under
"Talk about it" in the serif) opens `RecordingView`, a full-screen layer (not a sheet) over the log: blurred, dimmed
`PosterBackdrop`, title in `QuoteFont`, time, live words (`sentences()` fade in one by one, the partial dimmer),
`LiveWave` (mic level sampled every 50 ms, eased, scrolling every frame), big pause/resume and coral stop, light
haptics (`buzz`). Back stops and keeps. Each `Memo` keeps `wave` (from `Recorder.wave()`) and `transcript`
(`noteSegment`, also when re-transcribed); old memos get a wave from the audio (`Waves.of`, cached). Memos show as
`MemoChip`s in the log and `MemoPlayers` on the title page (scrub on the waveform; transcript shows while playing).
Unrated sliders are a "Tap to rate" capsule (tap position → score). **The slider has Material 3 Expressive's look
(0.94, `ExpressiveTrack` / `ExpressiveThumb` in Slider's slots):** a 16 dp rounded track, coral (`Accent.fill`) up to
a 4 × 44 dp bar thumb with a 6 dp gap either side, coral at 16 % after it, a stop dot at the end; steps, range and the
number in the row unchanged.
**Calmer log (0.61):** deleting a memo only takes it out of the draft (Undo via `nav.undo`, the snackbar helper in
`Nav`); files are deleted only on Save (gone from the draft) or Discard (`recordedHere`). Re-transcribing a memo that
already has a transcript replaces only that transcript, never Thoughts. `MemoChip` puts Transcribe/Delete behind one
⋯. Scores are `ScoreRow`s (name left, coral value right; one open at a time, the headline open on a new log, none on
Edit; Clear under the slider, with Undo). How you watched is chip rows, Setup, Attention and With (0.93.19; 0.61–0.93.15's
Advanced pages are gone). Only Thoughts is always a field; lines, Why and Story line are "+" chips
(`OptField`) until they hold text, and fold back when left empty (a deleted line gets Undo).
**Closure (0.62):** a new log for today (not From memory, not Still watching) shows only `FilmCard` with a "Today"
link (opens the date page) above Talk about it, no Watched / From memory rows (0.62 had a big serif `QuietHeader`;
0.64 made the film card the top everywhere); any other date brings the rows back. **Back stack after Save (0.78, `Nav.afterSave`):** only the Log route comes off; nothing is pushed for the title, so
you land where you started (Diary, Watchlist, Tonight, or the title page you logged from) and Back from the ending
page or story card goes straight there. `Nav.open` never pushes a route equal to the top. Saving such a log goes on to `Route.Closing` (`ClosingScreen` in LogScreen.kt):
glow, poster, serif title, "Friday, 11 December · your 41st film of 2026" (`Store.countThisYear`, as the Diary),
headline score large in coral with `placing()` ("Between … and …" from `Ladder`), one of your own lines (a line you
liked, else the story line, never Thoughts), "Last time" for a rewatch; Done / Share story (replaces the page with
`Route.Story`). Staggered `FadeUp`s, 60 ms apart. Never IMDb, critics, trailer, streaming or watchlist actions there.
New logs no longer open the story by themselves; backfills still do (`Nav.afterSave(Route.Story)`). `Brand` (Waves.kt) is the story cards' palette
(coral, cream, ink) for these moments.

## Google Drive setup (owner's Google Cloud project, one time)
Drive sync only works once Google knows this app. In console.cloud.google.com: a project → enable **Google Drive
API** → **Google Auth Platform**: Branding (app name Rivedi, support email, developer email), Audience **External**,
**In production** since 2026-12-16 (branding verified; scopes drive.appdata + email are non-sensitive, so no scope review) → Clients → **Create client → Android**, package
`dev.savar.rivedi`, SHA-1 of the release key (0.95.29 on): `93:36:A0:CC:FF:6C:49:78:22:9B:F2:17:D5:3A:2D:F5:7E:15:DD:FF`
(the old public key's client, `15:E0:C9:…:28:89`, is to be deleted once he's on the new key).
No client id goes in the code. Until this is done the switch shows "isn't registered" (ApiException 10).

Published 2026-12-16: home page savar.is-a.dev/work/rivedi/, privacy policy /work/rivedi/privacy/ (his Hugo site,
repo savar95x/savar95x.github.io), authorized domain savar.is-a.dev, verified in Search Console as a URL-prefix
property by `static/google3c5a5099e524b9ca.html` in that repo (never delete it). Before production, Testing ended each
approval after 7 days (`Drive.needsConsent` and Settings' "Reconnect Google Drive" still handle a revoked approval).
