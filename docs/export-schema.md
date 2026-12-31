# Rivedi export schema (v1)

Settings → **Export for analysis** writes one JSON file, `Rivedi-export-YYYY-MM-DD.json`, wherever you pick in the
system file picker (Downloads, or Google Drive to reach it from a notebook). It holds the whole journal except audio
and is never read back in. For a full backup, use **Back up everything** (a .zip with the memos).

The shape is fixed per `schemaVersion`. Fields may be added without a bump; renames, removals or changes of meaning
bump it. All times are ISO-8601 UTC instants (`2026-12-09T18:22:04.512Z`) or `null`. Deleted items are left out.

```python
import json, pandas as pd
d = json.load(open("Rivedi-export-2026-12-09.json"))
titles = pd.json_normalize(d["titles"])
watches = pd.json_normalize(d["watches"]).merge(titles, left_on="titleId", right_on="id", suffixes=("", "_title"))
watches["overall"] = watches["overall"] / 10   # tenths → 0.0–10.0
```

## Top level

| Field | Type | Meaning |
|---|---|---|
| `schema` | `"rivedi-export"` | |
| `schemaVersion` | int | `2` (app 0.40 deleted the verdict tiers; `1` had `tiers` and `watches[].tier`) |
| `exportedAt` | instant | |
| `app` | string | App version that wrote it, `"0.16.0"` |
| `scoreScale` | object | `{"version": 1, "unit": "tenths", "min": 0, "max": 100}`. Scores are integers: `77` = 7.7. |
| `axes` | array | Your scores, in your order: `{id, label, on, custom}`. Built-in ids: `overall`, `engagement`, `memorable`, `direction`, `screenplay`, `performances`, `score` (music), `visuals`, `dialogue`, `meaning`, `impact`, `rewatch`; your own are `c:<uuid>`. The first `on` one is the headline. |
| `titles` | array | One per film or show, below. |
| `watches` | array | One per viewing, below, oldest first. |

## titles[]

| Field | Type | Meaning |
|---|---|---|
| `id` | string | `wd:<QID>` (from Wikidata) or `custom:<uuid>` (added by hand) |
| `kind` | `MOVIE` \| `TV` | |
| `name` | string | |
| `year` | int \| null | First release year |
| `released` | string \| null | `2026-11-26`, `2026-11` or `2026`: the Indian release if known, else the US one, else the earliest |
| `wikidataQid` | string \| null | `Q13417189`. Join anything else from Wikidata (CC0) on this. |
| `imdbId` | string \| null | `tt0816692` |
| `wikipedia` | string \| null | English article title |
| `credit` | string \| null | Director(s) for films, creator(s) for shows, as names, comma-separated |
| `peopleQids` | string[] | The same people as Wikidata ids (stable for "by director") |
| `genres` | string[] | Up to 3, from Wikidata P136, cleaned ("Science fiction") |
| `lines` | object[] | Lines you kept (since app 0.38): `{text, who, note, savedAt, watchId, starredAt}`; `watchId` (since 0.40) is the watch it was logged with, or null; `starredAt` (since 0.94.63) is when you starred the line, or null |
| `countries` | string[] | Country of origin, P495 |
| `languages` | string[] | Original language, P364 |
| `runtimeMin` | int \| null | Minutes; per episode for shows |
| `seasons` | int \| null | Shows: season count |
| `onWatchlistSince` | instant \| null | |
| `updatedAt` | instant | |

`peopleQids`, `countries` and `languages` fill in as titles refresh (on opening a title page); older titles may
have them empty until then.

## watches[]

| Field | Type | Meaning |
|---|---|---|
| `id`, `titleId` | string | `titleId` → `titles[].id` |
| `watchedAt` | string \| null | `2026-12-06` (day), `2019` (year only), `null` (not known); see `datePrecision` |
| `datePrecision` | `DAY` \| `YEAR` \| `UNKNOWN` | |
| `loggedAt` | instant \| null | When the watch was first logged |
| `updatedAt` | instant | Last edit |
| `watchNumber` | int | 1 = first time for this title, 2 = first rewatch… (by `watchedAt`, undated first, then `loggedAt`) |
| `isRewatch` | bool | `watchNumber > 1` |
| `isBackfill` | bool | Logged from memory: watched well before logging (more than 14 days, or only the year known), or switched on by hand. Watches from before 0.16 got it by that rule. |
| `listedAt` | string \| null | When the title went on your watchlist, if it was on it when you logged this (since app 0.45) |
| `scaleVersion` | int | Scale the scores use; `1` = tenths, 0–100 |
| `stillWatching` | bool | Shows in progress |
| `overall`, `engagement`, `memorable` | int \| null | Tenths. `null` = not rated (never 0 as a stand-in). Engagement is rated while watching, Memorable a few days later. |
| `overallRatedAt`, `engagementRatedAt`, `memorableRatedAt` | instant \| null | When that score was last set. `null` for scores given before 0.16. |
| `scores` | object | Every score: axis id → tenths (includes the three above) |
| `scoredAt` | object | Axis id → instant, where known |
| `context` | object | How you watched: dimension → option key. Dimensions `screen`, `sound`, `light`, `company`, `attention`, `place`; since app 1.1.7 also `mind` (how you felt: `good`, `worried`, `low`, `distracted`; `none` = cleared). Built-in option keys below; an option you added yourself is its own text. |
| `wanted`, `energy` | string \| null | Going in, as keys |
| `effort`, `bestWith` | string \| null | What the film asks, as keys |
| `seasons` | int[] | Shows: seasons this watch covers |
| `wholeShow` | bool | |
| `episodes` | string \| null | Free text, "Ep 1–4" |
| `mood` | string | State of mind going in (free text) |
| `thoughts` | string | The review (typed and transcribed) |
| `why` | string | Why the score is what it is (since app 0.37; empty when not written) |
| `storyLine` | string | The line for the story card |
| `memos` | array | `{file, durationMs, recordedAt}`; audio is in the backup zip, not here |

### Option keys

| Group | Keys |
|---|---|
| screen | `4k_oled_tv`, `laptop`, `phone`, `projector`, `cinema`, `imax` |
| sound | `tv_speakers`, `speaker`, `soundbar`, `surround`, `headphones`, `earbuds`, `laptop_speakers`, `cinema` |
| light | `dark`, `dim_warm`, `lights_on` |
| company | `alone`, `partner`, `friends`, `family`, `crowd` |
| attention | `uninterrupted`, `few_interruptions`, `people_around`, `half_watching` |
| place | `my_room`, `friends_room`, `living_room`, `cinema`, `travelling` |
| wanted | `something_easy`, `to_think`, `blown_away`, `with_people`, `comfort_rewatch` |
| energy | `fresh`, `tired`, `distracted` |
| effort | `easy_watch`, `needs_attention`, `demanding` |
| bestWith | `alone`, `one_person`, `a_group`, `a_cinema` |

Labels can be reworded in the app; keys never change.
