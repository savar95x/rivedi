> **History, not instructions.** `DESIGN.md` as it stood on 2026-12-25, before it was cut down. It mixes what is true now
> with what was tried and dropped. Where it disagrees with today's `DESIGN.md`, today's wins. Don't add to it.

# Rivedi: design constants

**A dark cinema, and the films are the light.** The frame stays quiet: ink, cream, greys, and coral for your voice
and your scores. Colour comes only from the posters, as a soft glow. Material stays underneath (gestures, ripples,
accessibility, the grouped list pills), but the look is Rivedi's own, not a Material sample. **Dark only (0.93.12,
the owner's call):** posters look wrong on white, and two looks doubled the work on every screen; like Letterboxd and
Spotify, one dark look, whatever the phone's setting. Pure black is the only look setting. The rules below are
fixed. Check every change against them. If a change needs to break one, ask the owner first.

## The rules
1. **Neutral surfaces: ink, cream, greys. Posters bring the colour.** No surface, bar, sheet or container carries a
   hue. Anything that isn't ink, cream, grey or coral is a bug, except posters and colour taken from a poster
   (blurred backdrops, the glow). One look only: no dynamic colour, nothing takes the wallpaper's tones. 0.94.70's poster tints
   on single-film Rewind cards were removed in 0.94.75 at the owner's ask ("too much gradient"). One exception the
   owner asked for (0.94.75): Rewind's score bands (the taste strip and its legend) each take a subtle muted tint,
   `BAND_TINTS` in RewindScreen.kt, Goated coral; nowhere else in the app.
2. **Coral is the one accent: scores (as the pill), voice and insights.** At most one coral highlight per card (an
   insight card's hot bar, lead dot, top word or key figure; the rest neutral; one owner-asked exception since 0.94.75: Rewind's rhythm grid shows watched days in three coral steps, today ringed in cream). Coral is for: scores, the mic and
   recording view, waveforms, Rewind insight highlights, the open tab's icon, pins, the score slider while editing, and
   error text. Never on surfaces, bars or large areas.
   **Scores are a coral pill (`ScorePill`; 0.84's serif-and-cream was tried and reverted, 0.85's filled pill was
   too heavy; 0.94.67's coral for 9+ only, grey pills for the rest, was reverted in 0.94.73 at the owner's ask).
   One rule (0.93.13): tonal on neutral surfaces, solid on tinted ones or over imagery**, chosen by the
   container (`PillOn(PillSurface…)`), never by the screen. **Solid** (the long-press window, hero and memory cards
   with the poster glow, Rewind's glowing rows): `Brand.Coral` fill, the number in ink, bodyMedium (the size of the
   text beside it), medium, tabular, 4 dp above and below, 8 dp to the sides, no shadow. **Tonal** (neutral) in lists
   and cards: `Brand.Coral` at 18 % behind the number in coral (`Accent.text`),
   the body sans, medium, tabular, labelMedium (the second line's size), 24 dp tall, 8 dp side
   padding, min 40 dp wide so pills line up (the Diary's fixed 44 dp slot, right-aligned); `large` (30 dp, labelLarge)
   on the watch card. On posters (the Diary's Posters view, Tonight's seen titles) a small **solid** coral pill,
   21 dp tall, ink number, 6–8 dp in from the top-right corner (Tonight's seen titles; the Diary's Posters view moved
   its pill under the poster in 0.89), with only a very soft 2 dp shadow (no ring). One
   decimal, "10" for a perfect score; no pill when unrated. The log's score rows and the ending page keep the plain
   coral number (they're the act of rating, not a row).
3. **Serif means "you said this" or "this is the film"**, plus the big page titles. The bundled Newsreader
   (`QuoteFont`): page titles, the film's name on its title page and in the recording view, lines and quotes, memo transcripts, Rewind insight sentences, "Talk
   about it". Everything else is the app's sans, DM Sans (bundled, fixed since 0.93.6).
4. **Blur only from posters.** Only where a poster is behind it: the recording view, the
   log's film card (the Diary's card slot is lit by the glow instead since 0.89). Tonight's page was washed in the spotlight's blurred poster from 0.95.16 until 1.0.9; now only a round light behind it. No blurred bars, menus or sheets. Blurs are pre-blurred cached bitmaps
   (`PosterBackdrop(blur = …)`, `Images.blurred`), never a live `Modifier.blur`, so nothing costs frames at 120 Hz.
5. **Ticket and paper details, sparingly.** Story cards (Poster, Glow, Ticket, Placard), the Lobby card and Admit two ticket for Share with friends, the year card, the launcher
   icon's solid cream ticket (see **App icon**), the odd perforation. Not on everyday screens.
6. **Only one film lights up at a time.** The poster glow (below) appears where a single film is the subject. Lists
   (Diary, Watchlist) stay neutral.

## The poster glow (`Glow.kt`)
- Colours: up to two per poster from AndroidX Palette (`Glow.of`), worked out once per phone and stored on the title
  (`Title.glow`, `glowOf` = the poster they came from; never bumps `updatedAt`). `Glow.sweep` fills them in at app start,
  so a page opens already lit, with no flicker or shift.
- Look: a soft gradient from the film's colour (toned by `Glow.tone`: never neon, bright enough to read as light) at the
  top into the page, its second colour from the top right. Strength `GLOW_DARK` 0.26 on ink. The reference is the Diary card slot's veiled poster. Never a full colour wash; text always sits on
  the page or on a card. (Tonight's poster-as-light backdrop, 0.95.16, was an exception; gone in 1.0.9)
- It scrolls with the page wherever the page scrolls (title page, Tonight) and fades fully to the page within
  about a screen, so the content below sits on the plain page; it stays put only where nothing scrolls (recording).
- **Page glow:** the title page (0.94: a soft radial wash centred behind the poster, gone by the ratings, scrolling
  with the hero) and the recording view (full screen: that's the
  moment). Also Tonight (a round light behind the spotlight since 1.0.9, blending into the next one's as you swipe) and the ending page after
  a log (0.62), and inside a Rewind insight card about one film (hot take, grew on you, changed your mind;
  `Insight.film`). Nowhere else.
- **Log and edit screens: no page glow (0.64).** The page is plain ink like the Diary, under a small serif top
  bar. The film's colour lives only in the film card at the top, styled exactly like the Diary's card slot: the
  poster blurred (24 dp) under the card's own surface at 84 %, poster thumbnail, title, and year · director · runtime.
  Every other card on the screen is neutral. (0.59's page glow put a warm tint behind cool grey cards and left an
  empty tinted band under the large title.)
- Cost: only gradients, drawn behind (`Modifier.filmGlow`, `drawGlow`); Tonight reads the pager while drawing, so a
  swipe recomposes nothing. Smooth at 120 Hz.

## Type
- Page titles: the big serif (Newsreader), left-aligned, collapsing to a smaller serif (`Page(serif = true)`): Diary,
  Watchlist, Rewind, Tonight, Lines, the year page. Log, Edit and every other small-bar page (search, the date page, the share pages, Which film?; 1.0.7) (0.64): a small fixed bar with the serif at title size
  (`Page(serif = true, small = true)`), no large title, since they're task screens. Other utility pages (Settings,
  Scores) keep the sans.
- Body text, labels, buttons: DM Sans, bundled and fixed (0.93.6: the Font setting was removed). The serif never
  changes either.
- **Italic serif only for short things (0.74):** lines you kept, quotes, the story line, one-line pulls. Long reading
  text (Thoughts, Why this score, memo transcripts) is upright serif at a comfortable size: on the watch card, Why at
  20/28 sp, Thoughts and transcripts at 17/26 sp.

## One inset (0.77), two rules for headings (0.78)
- **Lists (the Diary's and the Watchlist's List) → `CONTENT_INSET`; poster grids → flush with the first poster column (`GRID_INSET`, a 2 dp
  optical nudge for the label's side bearing).** A heading sits over what it heads: in a list, the text inside the
  cards; in a grid, the posters' edge. So the Diary's Posters view (headings and the Watching shelf) and the
  Watchlist's Posters view use `GRID_INSET`; everything below uses `CONTENT_INSET`.
- **`CONTENT_INSET` = 20 dp** (Components.kt), measured from the card or grid's left edge: every section heading and
  inline line in lists starts there. Diary month and rating headings (List), the year line, the Watching group
  (List), Watchlist groups ("Pinned", "This month", decades; List), Tonight's
  "Mood", Rewind's headings, Lines, the year page, Group titles (Settings), the title page's "Your watches"
  (16 dp page margin + the inset), result lines. Content lines up with it too: the Diary's List dates and the
  Watchlist's row posters start at the inset; poster grids stay flush with the card edge. Switching tabs or views
  never moves a heading sideways.
- A coral phrase never splits over two lines (`Phrase.unbroken`).

## Shows (0.76)
- **Watching (0.80):** in Watchlist → Shows, a "Watching" section above the watchlist's groups, only while a show is
  in progress (no empty state); the Diary has none. It follows the view. List: the watchlist's row (52 dp poster,
  title in titleMedium), "S2 · E3" under the title (bodyMedium, muted, tabular), and when you last moved it on,
  muted, right-aligned at 20 dp ("Today", "Yesterday", "3d", "2w", "3mo"). Posters: the watchlist's tile with
  "S2 · E3" as a neutral `Badge` inside the poster's top-right corner, 6 dp clear, where pins sit; "Today" under the
  title. Neutral: no coral, no glow.
- **Show entries (0.80):** the show, not seasons: "Arcane" + the TV mark; "· S3" (or "S3–4") muted after the title
  only when an entry covers part of a show. Never "Season 2" or "Seasons 1–2" on a row.
- **Watchlist: one list (1.0.9):** All, Films, Shows is the top row of the search bar's menu (36 dp, labelMedium, like the
  views). When it hides something, the menu's icon turns `onSurface` with a 6 dp coral dot. Nothing sits under the bar.
- **Switch between views (1.0.9, `SwitchBar`):** the search bar's 44 dp pill in `surfaceContainerHigh`, 8 dp under the title
  and 12 dp above the content; the choice under cream at 12 %, sliding (damping 0.85). The same on every page that has one.
- **Section headings and cards (1.0.9):** `SectionHeading` 54 dp, its text 10 dp above the card; cards pad 20 dp (`CARD_PAD`)
  on every side, so headings and card text share one edge.
- **Tonight (1.0.9):** the title page's stage with neighbours: 140 dp poster, 14 dp corners, white 6 % hairline; genres in
  spaced capitals, the serif name (34/40 sp, one line), `DateLine`. A round
  light in the poster's colours behind it (190 dp to the sides, flattened to end at the stage's top; `GLOW_DARK` x 1.3 in the middle), the page plain. Mood tiles 14 dp corners, a 2 dp cream ring when picked.
- **Tonight's icon (1.0.9):** 20 dp coral clapperboard on a 40 dp circle of coral at 15 %; it opens to its question
  (labelLarge, cream) on a spring (damping 0.55) and closes without one.
- **Poster badge (1.0.9):** in the Gallery, on shows you're watching ("S2 · E3", labelMedium) and pinned titles (a 12 dp pin in a 22 dp
  circle): cream on ink at 78 %, 6 dp from the bottom left corner. Never coral there: it's a quiet mark on artwork.
- **Labels on cards are muted (0.81):** "This week, 2 years ago", "A line you kept" in `onSurfaceVariant`, never
  coral. Rewind's on-this-day rows carry the same poster glow as the Diary's card slot
  (`Pill(glow = …)`: blurred poster under the surface at 84 %), with no "2 years ago" caption under them.
- **Diary list row long-press (0.94.1, the owner's design): an action pill, not the window.** The row lifts in place
  (1.03) on `#232327` with a deep soft shadow and the cream outline (0.94.2: back; its text at full strength), lit
  from the poster's side by its glow colour (0.94.3, ~30 %, `heroAlpha`-capped, fading across the row); the rest
  blurs and dims as usual. One fully round pill (6 dp inside, 0.94.3: the Gallery window's look, `surfaceContainerHigh`
  tinted with the glow on the edge facing the row, a white 7 % hairline, soft shadow) 10 dp above the row, or below if there's no room: Story · Edit ·
  Log again, icon + label, 44 dp, never wrapping, no meta line. If row and pill don't fit between the top bar and the
  tab bar, the row slides (200 ms) to the nearest place where they do, then the pill shows; it slides back on close.
  0.94.4: the same for a lifted Gallery poster and its window: never left partly under a bar. The tab bar stays in front
  (0.94.5): nothing lifted is ever drawn over it; a pressed element slides out from behind it.
- **Every long-press (0.94.1):** the window's place is decided once, at press time, and never follows the finger or
  flips. Held, the press drags onto a button (lit) and releasing there runs it; released after a drag anywhere else,
  it closes; released without a drag, it stays open for taps. The list under it never scrolls.
- **Title page (0.94, the owner's design: "the poster is on stage"):** one centred column for every title, watched or
  not, nothing side by side but the ratings. Top bar: back · bookmark (watchlist, with Undo) · ⋮ (Trailer is in it;
  Streaming is gone). Hero: the poster 146 dp wide, 14 dp corners, a deep soft shadow, a 1 dp hairline at white 6 %,
  no score on it; 30 dp, the genres (up to 3, UPPERCASE, 11.5 sp, 0.2 em, Medium, muted); 10 dp, the name in the
  serif 34 / 37 sp, centred, balanced lines (`LineBreak.Heading`), never ellipsised; 14 dp, the date line
  `23 May 1980 · 2h 24m` (0.94.1's style: 13.5 sp tabular, `#8F8A83`, a 3 dp `#6A665F` dot with 10 dp either side, no
  rules; 0.94.2: the full date is back; shows "2010 – 2017 · 4 seasons · 1h 28m episodes" (`Fmt.years`), the episode
  length on a second centred line if it won't fit; only what's known). The glow is drawn past the hero's
  bottom so it fades to nothing by the ratings, never a hard band. 26 dp, the ratings strip (Tomatoes · IMDb · Metacritic (IMDb in the middle, 0.94.8),
  only those there are, equal columns, white 7 % hairlines around and between, value 17 sp Medium over its label
  11.5 sp muted; tap = Google). 24 dp, **Log it / Log again** (54 dp, fully round, cream), a show's tonal Start /
  "Watching · S2 · E3" under it, the waiting line. Sections 34 dp apart, labels in small spaced caps 14 dp above:
  **Your entries · n** (the latest as a 24 dp card: tonal score pill, date, a 36 dp round Share; what you said at
  17.5 sp Medium, 5 lines; the memos. Older ones as 20 dp slim rows: pill, date over the first line, ›; long-press
  shares. Three, then "Show all n" in place. Tap opens `EntryPage`, see below), Lines you kept (plain
  rows), **Starring** (top 3 names, 15.5 sp cream, 13 dp padding, white 6 % hairlines; then "Directed by **X**" /
  "Created by", names search Google; 0.94.1's "Released …" line under it was removed in 0.94.2), then an outlined 52 dp "Search on Google" pill (white 10 % border). Cards and
  buttons 20 dp in, text 24 dp. No other boxes, chips or dividers. The serif is for the name only on this page.
- **Keep a line (0.94.47, `KeepLinePage`): a task page like Log.** Small fixed serif bar ("Keep a line" / "Edit line",
  Delete in it when editing, with Undo), no page glow. The film card (the log's `FilmCard` look, blurred poster under
  the surface at 84 %, "Change" muted at its end; tap → "Which film?"). 28 dp, the words in the serif italic 27 / 36 sp,
  cream, cream cursor, borderless; placeholder muted at 60 %. Headings as on the log (labelLarge, cream, at `CONTENT_INSET`; 1.0.8, spaced caps until then), 34 dp
  then 26 dp above: Who said it (a `SoftField` + up to 6 cream-selected `FilterChip`s), The moment · optional (a
  `SoftField`). "Goes with" muted + a chip "Your watch · Today". Bottom, above the keyboard: a muted hint line, then a
  58 dp coral circle with the ink mic (hold to say it, grows 1.12 while listening; the one coral thing on the page) and
  a 58 dp fully round cream **Keep it**. The ending page's link and the title page's row are muted text ("Kept a
  line?  ›", "+ Keep a line"), never buttons.
- **Entry page (0.94.35, `EntryPage`): the title page's language for one watch.** The title page's top bar (back · ⋮
  with Edit, Share to story, Delete; the name fades in in the serif). A small stage: poster 96 dp (12 dp corners, the
  same shadow and hairline), 22 dp, the name in the serif 28 / 32 sp centred, 12 dp, the date line (`DateLine`: the day,
  a show's part, Rewatch). No page glow. 26 dp, the score strip (the ratings strip's shape: `ScorePill(large)` over its
  label, Overall and Memorable). 24 dp, Edit · Story as two 50 dp round tonal buttons (Finished it, cream, above them
  for a show in progress); "How memorable was it? ›" a quiet line. Then 34 dp sections under spaced caps: Why this
  score (DM Sans 17.5 / 26 sp Medium, as on the entry card), Thoughts (16 / 25 sp), Voice memos (`MemoStack`), How you
  watched (`FactRow`: label muted left, value cream right, white 6 % hairlines), State of mind, On your story. The
  serif is for the name only, as on the title page. The old `WatchCard` is gone.
- **Diary List row (1.0.9):** poster 36 dp (8 dp corners) · name · score, one line, 9.5 dp above and below, 73 dp a row. "S2" muted after a
  show's name. The pill: cream at 8 % with the number at 80 % under 8.0; coral at 18 % from 8.0; solid coral, ink number, from 9.0.
  Each month's best is solid coral whatever the score (equal bests all are), so every month keeps one accent; not when sorted by rating, nor
  under "Sometime in 2019" or "Date unknown".
- **Before that (0.89–1.0.8):** poster · title + the day · score, the Watchlist's `PosterRow`:
  52 dp poster with 12 dp corners at `CONTENT_INSET`, 16 dp, the title (titleMedium, one line; a show's 14 dp TV mark
  inline after it and "· S3" muted for part of a show) over the day in muted bodyMedium (`whenOf`: "Fri 11" under
  its month; "11 Dec 2026" when sorted by rating, "2019" for a year-only date; nothing for an unknown one, title
  centred). The score pill in the fixed 44 dp slot. No review text on rows (0.88 tried your verdict; reverted).
- **Poster grids (0.90, Diary and Watchlist):** three across in both tabs (two across stretched Wikipedia's ~250 px
  posters to twice their size), 8 dp between columns, 16 dp between rows (`POSTER_HGAP`/`POSTER_VGAP`), 12 dp
  corners, headings flush with the first column.
- **Diary Posters captions (0.90):** **nothing on the artwork**; under each poster the title (titleSmall, one line,
  " · S3" for part of a show), then a 26 dp line: the date muted on the left ("11 Dec" under a year heading, "11 Dec
  2026" in the rating grid), the tonal score pill on the right (the List's). A poster without artwork shows its title
  inside the tile. The Watchlist's captions stay title + year.
- **The hero (0.89, `HeroCard`):** the Diary's card slot (every kind) and Rewind's on-this-day, one shell of a fixed
  152 dp (a row and a half) so the Diary never jumps between days. The card's own surface (`surfaceContainer`) with a
  soft gradient in the poster's glow colour from behind the poster fading across the card (`heroGlow`; the second
  colour from the top right too), **never darker than the page** (`heroAlpha` caps each tint, measured on the colour
  drawn). No blurred or darkened artwork (0.87–0.88's, reverted). A
  120 dp poster with a soft shadow, then the label muted, the name in the serif at 22 sp (`HeroTitle`), and: for a
  memory (`MemoryHero`) the date muted ("10 Dec 2024") beside the tonal score pill, a memo's play button in the corner;
  for a line you kept the quote in serif italic (max 3 lines, the name on one line); for an action its button, × in
  the corner. No review text. 24 dp corners, 16 dp padding.
- **Card slot text (0.79):** the title alone on line 1 (two lines before an ellipsis), then when and what on line 2:
  "2 days ago · Still with you?", "Yesterday · No score yet". The meaning is never what gets cut off.
- **Progress page:** a page with the small serif bar; the poster and "Season 2" in the serif, a big filled
  "+1 episode" (64 dp tall), the steppers as one Group, Finished season tonal, Stop watching a quiet text button.
- Show rows in the Diary: "Arcane" with the small TV mark, "S2" muted after it only for part of a show (0.80, 0.82).

## Settings
- Same rules as every page: serif title, grouped pills, grey-caps headers, no coral; switches on are cream. Pickers open as pages, never sheets.

## Navigation
- The tab bar is Rivedi's own (`TabBar` in MainActivity.kt; 0.50's, restored in 0.63 and in 1.0.9): Diary ·
  Watchlist · Rewind as plain labels on the page's colour, a thin line above, 56 dp tall; the open label semibold (600) in
  full cream, the others regular in onSurfaceVariant. Low by the bar's bottom edge (5 dp up, like the macOS Dock's
  open-app mark) sits a short thin coral pill (18 × 3 dp, fully round). It moves with the finger as you swipe between tabs,
  and grows out from 40 % in 150 ms under a tab you tap. The names go from 400 to 600 and from muted to cream in step
  with it, ten steps of the variable font. Standard ripple. No icons, no background pill. Always shown, also
  while the header is away.
  - History: 0.50 dot → 0.51–0.59 label-wide coral line (0.52 swapped the ripple for a label dip) → 0.54 soft glow
    and 0.56–0.57 feathered ripple (dropped) → 0.60 icons in a sliding pill ("too bulky") → 0.63 back to 0.50 → 0.65 bold label, the dot became a low thin pill → 0.71 medium instead of bold (bold was too heavy a change) → 0.72 semibold (medium too quiet) → 1.0.8 icons over names → 1.0.9 icons only (Rivedi Dev), then the names again, the pill following a swipe.
    Keep it minimal; ask the owner before changing it.
- **One way to move (1.0.8):** every page slides in from the right over the last (which drifts a quarter left and dims to
  55 %) and Back slides it off, following the finger during a back swipe. 220 ms in, 180 ms back (1.0.9; 320 and 280 before), Material's emphasized
  curve. It never depends on what was tapped, and no page gets a transition of its own. **Between tabs (1.0.9)** a sideways
  swipe follows the finger and settles on a spring; a tap switches at once. A long-press
  lifts. Nothing else moves between screens (`Motion.kt`).
- **The header leaves as you scroll down (1.0.9, `QuickBarState`):** collapsed title and search bar go up with the list,
  1:1, as one; the tab bar stays. A slow scroll up leaves them away. Faster than 1000 dp/s for 24 dp, or a flick, they
  come back on a spring, and the floating button opens with them. At the top they arrive with the list. The status bar
  keeps a plain strip of the page's colour. The same in the Diary, the Watchlist (List and Gallery) and Rewind.

## Colours

### Brand (`Brand` in Waves.kt)
| Name | Hex | Use |
|---|---|---|
| Ink | `#0F0F11` | The page, bars and tab bar; the splash and window background. Text on coral and on cream. |
| Cream | `#EEE7DC` | The primary: Log, Add, Save, selected chips/segments/tabs (never pure white). Story-card paper. Text in the recording view. |
| Coral | `#E2957A` | The accent: fills (the score pill, pins, the mic, the score slider while editing, insight bars, the bar under Films and Shows), icons, and any coral text on dark. |

### The scheme (`RivediDark` in Theme.kt, the only one since 0.93.12)
| Role | Hex | Use |
|---|---|---|
| Ink (background, surface) | `#0F0F11` | The page. Pure black (`#000000`) when the Pure black setting is on: the layers below darken too (`pureBlack()`: Low 60 %, Container 72 %, High 80 %, Highest 85 % of their colour over black), each still a clear step above black. |
| surfaceContainerLowest / Low | `#0A0A0B` / `#151517` | Rarely used. |
| surfaceContainer | `#1B1B1E` | Cards, list rows, menus, log fields. |
| surfaceContainerHigh | `#252528` | The search bar, unselected pills, "Tap to rate", mood tiles. |
| secondaryContainer, surfaceVariant | `#2C2C2F` | Action cards, tonal buttons, neutral badges. |
| primaryContainer | `#2E2E31` | The update card. |
| surfaceContainerHighest | `#303033` | Poster placeholders, unselected round actions. |
| outlineVariant / outline | `#3A3A3D` / `#7C7C7F` | Dividers, outlines. |
| onSurface | `#EDEBE7` | Text: cream-white, never pure white (≥ 7:1 on every surface). |
| onSurfaceVariant / secondary | `#AAA9A6` / `#B4B3B0` | Quiet text, icons (≥ 4.5:1, WCAG AA, on every surface, plain and Pure black; `ModelTest.mutedTextContrast`). `outline` is for lines only, never text. |
| primary / onPrimary | Cream / Ink | Main actions and selection. |

Secondary and tertiary are the same neutral grey: there are no secondary or tertiary hues.

### In code
- `MaterialTheme.colorScheme` for surfaces, text and the cream primary.
- `Accent.text` for small coral text (Coral), `Accent.fill` / `Accent.onFill` for coral
  fills (badges, the slider), `Accent.selected` / `Accent.onSelected` for what's selected (`chipColors()`,
  `segmentColors()`), `Accent.action` for the FAB.
- `Brand.*` directly for the signature moments (recording, waveforms, insights, story cards).
- Poster colour only through `rememberGlow` / `Modifier.filmGlow` (or a poster backdrop).

## App icon
Rivedi's own mark (0.53; gradient tile since 0.55; tonal tile, small notches and a perforation since 0.66, the
owner's pick "t2 · d45_12p"). Until 0.53 it shared the family palette of Regista, Hiatus, Minutia and Aria: a dark
tile, a cream outline ticket, a coral play. The tile is the brand: saturated and warm, it's instantly findable among
dark, white, green and other saturated icons. The icon is the only place these bolder colours appear: inside the app
coral stays `Brand.Coral` / `CoralDeep`, the one accent, never a large area.
- **Tile:** a tonal linear gradient, coral-red `#FF6A55` at the top left to `#E23E4A` at the bottom right (corner to
  corner of the visible 72 dp), two stops, no pink: the 0.55 coral → magenta (`#FF7A59` → `#D6336C`) shifted hue too
  much and felt cheap. It's the background layer `ic_bg_ticket` (a gradient vector; `@color` can't hold one). Not the
  flat clay `#C8664A` of 0.53 (muted, too close to Claude/Anthropic's clay-and-cream).
- **Mark:** a solid cream `#EEE7DC` ticket, soft corners, a small semicircle notch (radius 4.5 of the ticket's 40-unit
  height) cut from each long edge where the stub starts, three rounded dashes cut between them as the perforation,
  tilted −12° like a stub tucked into a journal. The 0.55 notches (radius 8.2) were so deep it read as a camera.
  **No play button** (Rivedi is about remembering films, not playing them).
- **Size:** fitted like the old mark (~80 px on OxygenOS), then 10% larger, optically centred, well inside the 66-unit
  safe circle, so it holds in circle, squircle and rounded-square masks.
- **Themed icon:** the same silhouette and notches as the monochrome layer.
- **Splash** (Android 12+): the icon in a circle on `splash_bg` `#F7F7F2`; no separate splash art.
- **Source:** `docs/icon/make.py` generates `ic_bg_ticket`, `ic_fg_ticket`, `ic_mono_ticket` and `ic_launcher_ticket`
  (never edit them by hand), the preview sheet `docs/icon/icons.png` and `docs/icon/rivedi-512.png` (512×512,
  full-bleed square, for the Play Store listing and the README). One icon only; no icon picker.

## Shapes and surfaces
- **What you press:** buttons are fully round, chips keep Material's corners, the floating button is Material You's
  squircle (`FAB_CORNER` 16 dp).
- **Top bars** take Material's scrolled tint, as in 1.0.0; Pure black stays black.
- Material 3 Expressive components, shapes and motion. Pages, not bottom sheets, for browsing.
- Lists are Material list groups: rows of one block, big corners at the ends and small ones between, 2 dp apart.
- Text fields in the log are softly filled and borderless, so the log reads like a journal and not a form.
- **The log, top to bottom (0.93.16, lighter logging):** the film card and date (From memory), Talk about it, the
  score (Overall; Memorable only when coming back later), If you like (Thoughts, Why this score, State of mind; a muted
  hint points to Rewind → Lines), then How you watched: **Energy**, **Setup** (Cinema · Home theatre · TV / laptop ·
  Phone, starting on the last one chosen), **Attention** (Locked in · Mostly · Half-watching) and **With** (Alone ·
  Someone · Group) as one row of chips each, optional, tap again to clear. Nothing else: no extra scores or what it asks.

- **Task pages end in one fixed button (1.0.7):** the log's Save (`SaveBar`), the date page's Done and Keep a line's
  Keep it: 58 dp, fully round, cream, 16 dp from the sides and the bottom, above the keyboard. The log's has a hairline
  above it while there's more to scroll to, and rises over a message. Never a second Save in the top bar.
- **The log's column (1.0.7):** every card is flush with the page's 16 dp margin; headings, row text and the one-tap
  chips start at `CONTENT_INSET`.
- **Choosing between a few views of a page is `SwitchBar`** (1.0.9, above): one look everywhere. Not chips, tabs or plain words.

## Long-press window (0.93.11)
**One family (0.94.31, the owner):** every List row (Diary, Watchlist, Watching) lifts with the action pill
(`PeekAnchor.PILL`, `LiftedRow`); Gallery posters get the window, whose buttons are the pill's (`PeekChip`: round,
44 dp, icon 18 dp beside a labelLarge label; plain clear, primary a soft white 12 % fill with cream text (0.94.33: solid cream glared), destructive coral) in a white 5 %
round track; 10 dp from the poster, as the pill from its row. A lifted row's tonal score pill turns solid with the lift
(`LocalPillLift`), like every pill on a tinted surface. The button notes below (54 dp, icon over label) are history.
**The window adds only what the anchor doesn't show (0.93.14).** One component; its `PeekAnchor` decides the
header. A lifted **poster** (Gallery): the name, the meta line, your part (solid score pill + "Watched 10 Dec 2026",
or "IMDb 7.7"), then the buttons. A lifted **row** (List): it already shows the name, date and score, so the window is
compact, one muted line of what the row doesn't (films year · director · runtime, shows years · seasons, " · IMDb 7.7"
in the Watchlist) and the buttons; the row keeps its own tonal pill, and only one score is ever on screen. Placement,
tinted edge, motion and dismissal are the same for both.
The one long-press in the app (Diary and Watchlist, Gallery tiles and List rows), `Peek.kt`:
- **Lifted element:** stays in place; scale 1.06 (poster) / 1.03 (row), never more (posters are ~220–300 px); 1.5 dp
  `Brand.Cream` outline at 85 %; soft black shadow; a halo of the poster's glow colour behind it (radial, ~55 %).
- **Backdrop:** the tabs blur 10 dp (live, this moment only) and darken with black at 58 %.
- **Window:** screen width − 2 × 16 dp; corners 28 dp; `surfaceContainerHigh`; hairline 1 dp (white 7 %); shadow 24 dp; padding 20 dp; tinted on the poster's side with its glow colour (≤ 30 %, never darker
  than the page) fading to plain. Above the pressed row if it's in the lower half of the screen, else below; 14 dp
  gap; inside the safe area.
- **Type:** name in Newsreader 26/31 sp (2 lines), meta in bodyMedium muted, your part in bodyMedium.
- **Buttons:** three equal, 54 dp tall, 16 dp corners, icon (20 dp) over label (labelMedium); plain = white 7 %; primary = `primary` fill (cream) with `onPrimary` (ink); destructive = coral icon and
  label on the plain fill.
- **Motion:** one spring, damping 1, StiffnessMedium (~200 ms) in and out, for everything: the lift, a row's corners
  (each from its grouped radius to 24 dp on its own, `LiftShape`), the cream outline and the shadow; nothing changes
  in a single frame; the window fades in and slides 8 dp out from
  the poster's side; Remove shrinks the poster to 85 % and fades it before the Undo toast.

## Reading in the dark (0.93.12)
Long text (thoughts, transcripts, lines) stays easy to read: cream text (`onSurface`, never pure white), muted text at
WCAG AA or better, no light or thin weights for body text, and a line height near 1.5 (Thoughts and transcripts in the
serif at 17/26 sp, "Why this score" 20/28 sp, body text bodyLarge 16/24 sp). Story cards keep their cream and paper
looks: they're shared artifacts, not the app.

