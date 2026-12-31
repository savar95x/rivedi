# Rivedi: design

**A dark cinema, and the films are the light.** The frame stays quiet (ink, cream, greys) and colour comes from the
posters. Coral is the one accent. Dark only; Pure black is the only look setting.

This page is how Rivedi looks **now**. Check every change against it, and ask the owner before breaking a rule. Exact
sizes live in the code. How each rule came about, and what was tried, is in `docs/history/design-1.0.9.md`; where that
file disagrees with this one, this one wins.

## Rules
1. **Surfaces are neutral.** No surface, bar or container carries a hue, except colour taken from a poster. The one other place with colours is
   Rewind's band strip (`BAND_TINTS`), muted.
2. **Coral is an accent, never an area.** It marks scores, an entry's weekday, the mic and recording, waveforms, the open tab's icon,
   Tonight's icon, starred lines, selection ticks, the dot on a menu that hides something or hasn't been opened yet, the score slider, error text,
   and one thing in each Rewind chart, never its words (the Goated sticks and the rhythm grid's three coral steps count as one). Never on poster
   badges, labels on cards, or Settings.
3. **Delete and Remove are cream,** like the actions beside them: the bin or Undo brings things back. **Red
   (`DangerRed`) is only for what can't be undone:** "Delete for good" and "Empty bin".
4. **Serif (Newsreader, `QuoteFont`) means "you said this" or "this is the film",** plus every page title, Settings and
   Bin included. Not on an entry's page: its title is a date, so it's mono, and your words are
   DM Sans (Why this score 17/26 sp medium, Thoughts and transcripts 16/25). Italic only for
   short things: lines you kept, quotes, the story line. Everything else is DM Sans, but
   dates, counts, scores and facts in the Diary, Rewind, Lines, the log, a title's page and over a pressed poster: those are in Fragment Mono (`MonoFont`), with plain zeros. All bundled and fixed.
5. **Blur only from posters,** pre-blurred and cached (`PosterBackdrop`, `Images.blurred`), never a live
   `Modifier.blur`. The one live blur is the backdrop of a long-press.
6. **One film lights up at a time.** The poster glow appears only where a single film is the subject; lists are neutral.
7. **Ticket and paper details** belong to story cards, share cards and the launcher icon, not everyday screens.
8. **Pages, not bottom sheets.** Material 3 Expressive underneath: its gestures, ripples and accessibility.

## Colours
| Name | Hex | Use |
|---|---|---|
| Ink (`Brand.Ink`, background, surface) | `#0F0F11` | The page, bars, splash; text on coral and cream. `#000000` with Pure black. |
| Cream (`Brand.Cream`, primary) | `#EEE7DC` | Main actions and whatever is selected; story-card paper. |
| Coral (`Brand.Coral`) | `#E2957A` | The accent (rule 2). |
| Red (`DangerRed`) | `#FF5C5C` | Permanent deletes only (rule 3). |
| onSurface | `#EDEBE7` | Text. Never pure white. |
| onSurfaceVariant | `#AAA9A6` | Quiet text and icons; at least 4.5:1 on every surface (`ModelTest.mutedTextContrast`). |
| surfaceContainer | `#1B1B1E` | Cards, list rows, menus, log fields. |
| surfaceContainerHigh | `#252528` | Search bar, `SwitchBar`. |
| secondaryContainer | `#2C2C2F` | Tonal buttons, neutral badges. |
| surfaceContainerHighest | `#303033` | Poster placeholders, round buttons on cards. |
| outlineVariant / outline | `#3A3A3D` / `#7C7C7F` | Lines only, never text. |

In code: `MaterialTheme.colorScheme` for surfaces and text, `Accent.*` for coral and selection, `Brand.*` for recording,
waveforms, insights and story cards, `rememberGlow` / `filmGlow` for poster colour. There are no secondary or tertiary hues.

## Scores
`ScorePill` everywhere, styled by what it sits on (`PillOn`), never by the screen:
- **Neutral surface:** coral at 18 % with a coral number. **Tinted surface or poster:** solid coral, ink number.
- **Diary list (`quiet`):** the same grey pill for every score, the number coral from 8, and only each month's best filled coral (two
  titles scored, 7.0 or more). It must never be louder than the name.
- **Entry page:** the Diary's quiet pill, with the number in cream whatever the score.
- One decimal, "10" for a perfect score, no pill when unrated. The log and the ending page show a plain coral number.

## Poster glow (`Glow.kt`)
- One or two colours from the poster, softened, strongest behind it and gone within about a screen. It scrolls with the
  page, text never sits on a full wash, and it is never darker than the page (`heroAlpha`).
- **Page glow:** title page, recording, Tonight (a round light behind the poster only), the ending page.
- **Card glow:** the Diary's card slot, Rewind's on-this-day card.
- **None:** log, edit, entry page and lists.

## Layout
- **`CONTENT_INSET` 20 dp** from a card's edge: every heading and inline line in lists, and the text in cards. In poster
  grids, headings are flush with the first column (`GRID_INSET`).
- **A card means one film** (the Diary's card slot), except on Rewind, which is made of boxes. Everything else you read sits on the page, 24 dp from the screen's edges,
  under a 15 sp medium heading in the sans. Only what you press keeps a shape: chips, buttons, the search bar.
- **Settings, Bin and search results** are Material list groups: big corners at a section's ends, small between, 2 dp apart, one line per title.
  Headings scroll with the list.
- **Diary row:** on the page, no card and no poster, 24 dp from the screen's edges like its headings, 12 dp above and below. A 30 dp timeline
  (the day, 15 sp, on a 1 dp line that runs through the month; a day is said once) · name (16 sp medium, up to two lines, broken evenly) over
  one quiet line · the score pill. The quiet line is 14 sp at 85 %: a 14 dp outlined film or TV mark, the year, a mic and a number or a pen.
  Months are 18 sp medium with 28 dp above. By rating the day's place holds the rank, with no line, and the first five, under "Your best five", have 20 sp names; every name is
  the same colour. On other pages (`fullRail`) the month goes under the day at 11 sp, and the year under that once it's past. A row's touch and selection reach 8 dp past its ends. Selected rows that touch are one block: 16 dp corners at its ends only, and a 1 dp line at 10 % between them under the words only, from the name to 8 dp before the scores.
- **Second lines (`rowSub`)** are 14 sp with no extra letter spacing, in every list.
- **Gallery (the Watchlist):** three across, 2 dp gaps, 4 dp corners, no captions. Only a small cream-on-ink badge: an episode, a pin, or
  IMDb's rating when that's the sort.
- **Rewind:** boxes on `surfaceContainer`, padded 20 dp (`CARD_PAD`), under 16 sp medium headings. Each box opens with one headline in the medium sans (27 sp for the year, 23 for the rest) and then only shows: the year's 40 sp mono
  figures and 88 dp bars; four posters overlapping, each larger and brighter up to your best, over the band strip; the rhythm's circles and grid; a coral waveform over your words, 27 sp down to 15. Between them, rows 2 dp apart:
  up to three 42 dp posters fanned 14° apart about a point under them, the answer in the medium sans (19 sp, down to 14 to stay on one line) over a two-word grey label, a 17 sp mono count.
  A detail page is a sentence in the same sans, one chart (`RewindCharts.kt`) in greys but for one coral mark, then its lists on the page, no boxes.
- **Card slot (`HeroCard`):** always 152 dp, so the Diary never jumps. No review text on it.
- **Title page:** the poster on stage (212 dp), the name (36 sp serif) and one 14 sp mono line centred; from the button down, left-aligned, with 36 dp or more between sections. Ratings are 22 sp mono figures over their source; genre, director and cast are a grey word and its answer.
  One cream button at a time: beside it, a second action is tonal.
- **Entry page:** left-aligned, like a page in a diary: the day in `MonoFont` (25/33 sp medium, the weekday in coral), the film with a 40 dp
  poster and your score, your words, your voice. No hairlines, headings or glow. Everything else is 14.5 sp and grey at the end, its scores in
  cream and mono, not coral. Up to three voice notes show their waves; more go under one row that folds them. Each note's
  words are under its wave ("Writing it down…" in grey until they're ready), 16/25 sp, 28 dp between notes.
  Why this score is cut to 3 lines, Thoughts to 5, a note's words to 6 and State of mind to 2, each with a grey More.
  Its one accent is the weekday, in coral (or the whole line when there's no weekday, like "Date unknown"). A voice note is coral only while it plays.

- **Chapters (chapters v1):** plain rows on the page (18 sp medium name, mono dates and counts), a page of its words and Diary rows. The Diary's rows show nothing of them.

## Controls
- Buttons are fully round, chips have Material's corners, the floating button is a squircle (`FAB_CORNER` 16 dp).
- `SwitchBar` is the one switch between views of a page. No chips, tabs or plain words for that.
  Rewind's period is the exception: `RewindPeriod`, the year in 15 sp mono between two arrows, beside the title (in the bar on its detail pages).
- **The ⋮ at the top right** is always `MoreMenu`: a 24 dp icon in a 64 dp bar, 4 dp from the edge, and a menu 196 dp wide, like the sort menu, in Material's own colour and corners, that ends 16 dp from the edge,
  whatever is in it. Over a poster the button has a soft disc behind it, the same size as Back's.
- Task pages end in one fixed cream button, 58 dp, above the keyboard. Never a second Save in the top bar.
- The log's text fields have no box: their name, then your words on the page (`PageField`). Elsewhere they are filled and borderless (`SoftField`).
- **Tab bar:** Rivedi's own line icons (`TabIcons`) over their names. The open one is filled with coral, its name semibold;
  both follow a swipe, one draining as the next fills. No pill. No ripple: a tapped icon presses in and
  springs back, and makes its own move (`TabMove`): the book closes a little, the bookmark sinks, each about 2 dp and straight back. The name stays still:
  every weight is letter-spaced to one width, so it thickens in place.
- **Tonight's icon:** a coral clapperboard on a circle of coral at 15 %.

## Motion (`Motion.kt`)
- **One way to move:** every page slides in from the right (220 ms) and Back slides it off (180 ms), following the finger.
  No page has a transition of its own. A tapped tab switches at once; a swipe between tabs follows the finger.
- **The header** folds its title as you scroll down, slides the search bar up into the buttons' row, then that row leaves with the list. It returns only on a quick scroll up or at the top. Away, there's
  only a fade under the clock. Back, it's one row on the page's colour, closed by the tab bar's thin line (`headerGround`): the search bar
  in the title's place, stopping short of the buttons. Near the top it slides out under the title again.
  Near the top it rests only whole or as that row, never between (`finishTitle`), and the row stays still when the list under it changes (films to shows, a sort, a search).
- **Long-press:** the menu is words on the page (15 sp medium, 48 dp to touch, 30 dp apart), never a card, a pill or icons, on a band of the
  dimmed page that fades out over 32 dp. A poster lifts in place (1.14 at most: posters are low resolution) with no outline and no rounder than it was; its name (18 sp
  medium) and one mono line of facts come before the words, lined up with it. A Diary row doesn't lift: the words sit under it, in line with
  its name. The rest dims and blurs, 7 dp behind a poster, 4 dp behind a row. One spring, no overshoot, and nothing changes in a single frame.

## Reading in the dark
Cream text, never white. Muted text meets WCAG AA. No thin weights for body text, and a line height near 1.5.

## App icon
A solid cream ticket, tilted −12°, on a coral-red gradient tile (`#FF6A55` → `#E23E4A`). Those two colours are for the
icon only. It is generated by `docs/icon/make.py --write`: never edit the drawables by hand. One icon, no picker, no
play button.
