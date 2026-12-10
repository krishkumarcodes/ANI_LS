# UI/UX REFINEMENT PROMPT: ANI_LS (Round 2)

You are a senior product designer + front-end engineer. The app **ANI_LS** (React + TypeScript + Vite + Tailwind, Zustand, TanStack Query, Dexie, three sources: AniList / Jikan(MAL) / Kitsu) is built and working. The overall terminal-UI design language is **approved and must be kept**: graph-paper grid, grain, dotted rules, bracket buttons `[ LIKE THIS ]`, segmented block bars, Doto dot-matrix display type, Geist Mono UI type, pixel icons, restrained non-neon palettes.

Your job now: **fix every layout/alignment/contrast problem listed below, remove redundancy, enhance each screen, add the requested features, and add new themes, taking the app to a polished, premium level.** Do **not** remove existing features, do **not** break the data layer, caching, rate limiting, fallback chain, offline mode or Data Saver/image-cache work already done (if those optimizations are present, preserve them exactly). Every button, tab, toggle and chip must really work.

**Method:** (1) Read the whole codebase. (2) Write `UI_AUDIT.md` mapping each issue below to its file and fix. (3) Implement everything. (4) Test at 360, 390 and 430 px widths, in all 8 themes, with the Android keyboard open and closed, then tick the checklist in section 9.

---

## 1. ISSUES OBSERVED IN THE CURRENT BUILD (fix all)

**Global / header**
1. **Two settings entry points:** a gear icon in the top bar AND the `SYS` tab. **Remove the top-bar gear.** Settings live only under `SYS`. The top bar becomes: logo + screen label (left) · source chip `AL ▾` · command `[>_]` button (right).
2. The sub-bar shows `LIB:02 :: COLOR`: cryptic. Replace it with live, meaningful status: left = `THU 10.12.26 09:47`, right = three source-health dots `AL● MAL◐ KT●` (filled = OK, half = degraded, hollow = down; tap opens the source sheet) plus an `OFFLINE` tag when offline.
3. **Source selection is duplicated 3×:** header chip, the `AL MAL KT` chips on Home, and the `AL MAL KT` chips in Find. Keep **only the header chip** (opens the source sheet). Remove the duplicates on Home and Find. In Find, source can optionally appear as a small `SRC: AL` label in the results line.
4. The header source chip shows `AL` on Home but `KT` on other screens: the primary source must be one global state shown identically everywhere.
5. Bottom content is hidden behind the bottom nav / command bar: every scroll container needs `padding-bottom = nav height + safe-area + (command bar height when open)`.
6. Mixed episode formats: `10EP`, `10 EPS`, `12EP`, `25EP`, `??`. Normalize everywhere to `10 EP` (unknown = `? EP`, never `??`).
7. Raw enums leak into the UI (`TV_SHORT`, `ONA · Fantasy / Slice` cut mid-word). Map every enum to a clean label (`TV SHORT`, `TV`, `MOVIE`, `OVA`, `ONA`, `SPECIAL`, `MUSIC`) and truncate genre lists on whole words with `+N`.
8. Emoji glyphs (red `♥` heart, `⏰`, `★`) clash with the pixel style. Replace with **pixelarticons** (heart, clock, star, play, plus, check, etc.) tinted by theme tokens.
9. Inconsistent title casing: Stats "Top rated" prints ALL CAPS titles while the rest uses normal case. Titles are always shown as-is.
10. Card heights are uneven when a title wraps 1 vs 2 lines (large blank gap under "Sword Art Online" in the List grid). Cards use a **fixed 2-line title block** (`line-clamp-2`, `min-height`) with the meta row pinned to the bottom.

**Contrast / visibility bugs (critical)**
11. `[ACTIVE]` tags and the `Aa 01` samples in the selected Theme/Font rows are pale-yellow/orange text on a pale/dark selected background and are nearly invisible (Settings, and the source sheet's active row `[OK] ACTIVE`). 
12. In the selected PAPER and BLUEPRINT theme rows, the theme swatches that match the row's fill disappear. Every swatch needs a 1 px `--line` border.
13. **Rule for all inverted/selected states:** background = `--ink`, text = `--bg`, secondary text = `--bg` at 70%. **Never** put accent-colored text on an inverted fill unless a computed contrast check passes ≥ 4.5:1. Add a dev-only script/test that computes contrast for every token pair in every theme and fails the build on violations.
14. PAPER theme accent `#D2461C` is only ~3.3:1 on the beige for small text. Use `#B93A14` for accent *text*; keep the brighter value only for fills/lines.
15. **`SHOW ADULT CONTENT (18+)` is ON by default.** It must default to **OFF**, and switching it ON requires a confirm sheet. Existing installs with the value never explicitly set by the user must be migrated to OFF.

**Home**
16. The big `THURSDAY` heading (Doto, thin) is low contrast and the date is printed twice (header and under it). It gets replaced by the new dashboard (section 3).
17. `AIRING TODAY (8)` shows 10 rows, contains **duplicates** (Girls und Panzer ×2, Koori no Jouheki ×2) and lists already-aired items with a countdown-style label. Dedupe by `mediaId+episode`, make the count match, cap the list (see section 3), and mark aired items clearly.
18. The ambiguous `[ + ]` buttons have no label. Use `[ + LIST ]` (becomes a `✓ IN LIST` state once added).
19. The `MEAN SCORE 4.0` strip is computed from a single rated title with no context: show `RATED 1/3` beneath it.
20. Rank numerals in Top Rated / Most Popular use inconsistent brightness (01–03 bright, 04–05 dim). Make them consistent.

**Find**
21. The toolbar is misaligned: the `AL MAL KT` chips and the `GRI LIS TA` chips sit at different heights, labels are truncated (`TA`), and it wraps awkwardly. Rebuild (section 4).
22. `FILTERS (3)` counts defaults (Popularity, Fall, 2026) without showing them. Show **active filter chips** with `✕`.
23. The 2-column grid shows huge posters (≈ 500 px tall each): too much scrolling and data. Offer 2 / 3 columns with a density toggle.

**List**
24. The status tab strip is clipped at the right edge (`DROP (` and `PLAN` unreachable, no scroll affordance).
25. The tool row mixes format filters (`MOVIE OVA`) with `EXPORT JSON`, `MAL XML`, `IMPORT` in one half-scrolled row: confusing.
26. Grid cards show the **public** score badge (e.g. 8.0) while the list view shows **my score** (`★ 4/10`): ambiguous. Always label which score is shown.
27. Grid cards show no progress; table view has **no column headers** and uses `??`.
28. `[ +1 ]` on a PLAN TO WATCH item silently leaves it in PLAN: it should move to WATCHING.

**Calendar**
29. Header row is crowded (`[<] [THIS WEEK] [>]` + `ALL AL MAL`) and the `ALL / AL / MAL` chips are ambiguous (the header says KT while the chip says AL).
30. Items have no day summary, no past/upcoming distinction, duplicates exist, and genre text is cut off.

**Detail**
31. Primary buttons truncate (`ADD TO LIST…`, `PLAN TO WATC…`).
32. `SRC: AL` looks like a button but does nothing.
33. Rank shows `#–` when missing; `EPISODES —` and `RATING —` rows add noise when data is absent.
34. Character / recommendation titles truncate hard (`Reinhardt Hig…`, `CV: Azusa Ta…`).
35. The Quick-List sheet has a ~200 px dead gap between its title and the options.

**Command bar**
36. **The keyboard covers the input.** Tapping the command input opens the Android keyboard but the bar stays at the bottom of the layout viewport so the user can't see what they type. Fix (section 5).
37. The placeholder wraps onto 2 lines; the bar overlaps content with no backdrop.

**Settings / sources**
38. Source status is inconsistent: chips show `MAL // …` while the sheet shows `[DEGRADED]`. Use one status model everywhere (section 6).

**Stats**
39. Activity heatmap is nearly unreadable (thin bars, huge gaps, no labels); stats are not interactive.

---

## 2. GLOBAL DESIGN-SYSTEM ADJUSTMENTS

- **Spacing:** 4 px base grid. Screen padding 16 px. Panel padding 12–16 px. Gap between panels 12 px. Same vertical rhythm on every screen.
- **Touch targets:** min 44×44 px; all chips/buttons in a toolbar share the **same height (40 px)** and baseline. Never mix 3-letter truncations: use full words or pixel icons with labels (`GRID`, `LIST`, `TABLE`).
- **Toolbars:** max 2 rows. Anything that overflows becomes a horizontally scrollable row with **fade-out edges + snap + auto-scroll-to-active**, or moves into a `[ ⋯ ]` overflow sheet.
- **Typography:** Geist Mono body 13/20; micro-labels 10/12 uppercase tracking 0.14em; Doto only for big numerals/headings and now at **heavier weight (700–900)** so it reads clearly.
- **Titles:** card titles `line-clamp-2`; row titles `line-clamp-1`; meta row single line with `·` separators.
- **Badges:** score badge top-left (public score, `8.3`), status badge top-right (`AIRING` as a small `●` + `AIR`), "in my list" badge bottom-right (`✓` + status initial). One consistent badge style across Home/Find/List/Calendar.
- **Feedback:** every action → instant pressed state + toast with `[UNDO]` where reversible + haptic tick.
- **Skeletons** for every async region; **terminal empty states** with an ASCII illustration and a clear next action.
- Keep the corner-bracket frame only on hero/primary panels (Dashboard, Detail hero), not on arbitrary panels.

---

## 3. HOME: NEW PERSONAL DASHBOARD + MORE CATEGORIES

### 3.1 Profile & first-run
- On first launch (after the boot splash) show a one-screen terminal prompt: `> WHAT SHOULD I CALL YOU?_` with a text input (max 16 chars) and `[ CONTINUE ]` / `[ SKIP ]` (default name `OPERATOR`). Also editable anytime in **SYS → SETTINGS → PROFILE** (name, avatar, greeting on/off, name font). Stored locally in Dexie/Zustand.
- Avatar: a procedurally generated **pixel avatar** (8×8 symmetric identicon from the name hash, in theme ink/accent) with a `[ RANDOMIZE ]` button and 12 preset pixel glyphs to choose from.
- **Rank system (gamified, offline):** XP = episodes watched × 10 + completed titles × 100. Tiers: `NEWBIE` 0 · `VIEWER` 200 · `OPERATOR` 1,000 · `SENPAI` 3,000 · `SAGE` 8,000 · `LEGEND` 20,000. Show `LV 03 // OPERATOR` and a segmented XP bar to the next tier.

### 3.2 Dashboard hero (top of Home, replaces `THURSDAY` + duplicate date + source chips)
A framed hero panel (corner brackets) containing:
1. Greeting line (micro-label): `GOOD MORNING // THU 10.12` (morning/afternoon/evening/night by local time).
2. **The user's name in huge bold display type**, e.g. `HEY, <NAME>_` with a blinking underscore cursor (CSS step animation, disabled under reduced-motion). Font: **Doto at weight 900 with `font-variation-settings: "ROND" 100`**, size ~40–48 px, auto-shrinking to fit one line (`clamp()` / fit-text) with a fallback to **Pixelify Sans 700**. Add a **NAME FONT** setting with 6 options: `Doto Black` (default), `Pixelify Sans`, `Tiny5`, `Silkscreen`, `Jersey 10`, `Sixtyfour`. Text color `--ink`, never dim.
3. Rank row: avatar + `LV 03 // OPERATOR` + XP `SegBar`.
4. **Overview tiles (2×3 grid, each tappable → opens the matching list/stat):** `WATCHING`, `COMPLETED`, `PLAN`, `EPISODES`, `DAYS WATCHED`, `MEAN SCORE` (with `RATED n/N` caption).
5. **Today strip:** `TODAY: 2 EPISODES FROM YOUR LIST` + next one `EP 11 // SEKAI SAIKYOU… // IN 05h 11m`.
6. **7-day activity sparkline** (7 segmented mini-columns, today highlighted) + `STREAK: 4 DAYS`.
7. **Quick actions row (equal-width buttons):** `[ ▶ CONTINUE ]` (resumes the most recently updated WATCHING title: opens its Detail focused on the next episode), `[ ⚄ RANDOM ]`, `[ ⌕ SEARCH ]`.

### 3.3 Sections below the hero (all collapsible with `▾`, state persisted)
1. **Continue Watching:** horizontal snap scroller that **peeks** the next card (80% width cards), each shows poster, title, `EP 15/25 · NEXT: 16`, segmented bar, and `[ +1 EP ]`. If the next episode hasn't aired yet, disable `+1` and show `EP 16 AIRS IN 2d 4h`.
2. **Airing Today:** show **max 5 rows**, my-list titles pinned first with an accent dot, then others. Aired rows are dimmed with an `AIRED` tag, upcoming rows show a live countdown, and a thin `NOW ──────` line separates them. `[ VIEW ALL → CAL ]` at the bottom. Header count equals the real (deduped) total. Button: `[ + LIST ]` → `✓ IN LIST`.
3. **Trending Now** (horizontal posters).
4. **This Season** (2-col grid, 6 items, `[ VIEW ALL ]`).
5. **NEW CATEGORIES (all lazy-loaded when they scroll into view, 10 items max each, horizontal rows or ranked lists; reuse list-tier queries from the optimization work):**
   - `BECAUSE YOU WATCHED <TITLE>`: recommendations from the user's most recent WATCHING/COMPLETED title (AniList `recommendations`, Jikan `/recommendations`).
   - `UPCOMING NEXT SEASON`
   - `TOP AIRING` (best-scored currently airing)
   - `TOP MOVIES`
   - `MOST FAVORITED`
   - `HIDDEN GEMS` (score ≥ 8.0 and popularity rank worse than ~1000)
   - `RECENTLY COMPLETED BY EVERYONE`/`NEW EPISODES THIS WEEK` (recently updated airing titles)
   - `GENRE SPOTLIGHT`: a chip row (Action · Romance · Comedy · Fantasy · Sci-Fi · Slice of Life · Isekai…) that loads that genre's top list inline.
   - `FROM YOUR PLAN TO WATCH` (random 6 from the user's PLAN list, `[ REROLL ]`).
   - Existing `TOP RATED` and `MOST POPULAR` stay as numbered ranked lists with consistent numeral styling.
6. **Home layout settings** (SYS → SETTINGS → HOME LAYOUT): toggle visibility and reorder every section with up/down buttons; `[ RESET LAYOUT ]`.

---

## 4. FIND: LAYOUT, ALIGNMENT & FILTER UPGRADE

**Toolbar (rebuild, all controls 40 px tall, aligned on one baseline):**
- Row 1: full-width search input `> search anime_` with `[✕]` clear.
- Row 2: left `[ FILTERS · 3 ]` button and `SORT: POPULARITY ▾` button (opens a small sheet); right segmented control `GRID | LIST | TABLE` (full words or icon+word) + a **density** toggle `2 | 3` columns visible only in GRID.
- Row 3 (only if filters active): horizontally scrollable **active filter chips** (`FALL ✕`, `2026 ✕`, `TV ✕`, `SCORE ≥ 7 ✕`) and `[ RESET ]`.
- Results line: `RESULTS: 20+ // SRC: AL` left, nothing else.
- No source chips here (source is global in the header).

**Filter sheet upgrades (must all actually filter, on all three sources, with provider mapping):**
- Sections: Sort · Format · Status · Season & Year · Min score · Genres · **Tags/Themes (More)** · Content (adult toggle respects Settings).
- **Genres: add `[ MORE ▾ ]`.** It expands an inline panel with a **search-in-filters input** and the full catalog for the active source, grouped by category and cached 7 days:
  - AniList: all genres plus the full **tag collection** (`MediaTagCollection { id name category isAdult }`; groups like Theme, Setting, Cast, Demographic, Technical), filtered with `tag_in` / `tag_not_in`.
  - Jikan: `/genres/anime?filter=genres|explicit_genres|themes|demographics`, queried with `genres=` / `genres_exclude=`.
  - Kitsu: `/categories?sort=-totalMediaCount&page[limit]=40` (paged), filtered with `filter[categories]=slug`.
  - Includes e.g. Isekai, Harem, Time Travel, School, Military, Magic, Vampire, Samurai, Seinen, Shoujo, Josei, Shounen, Gore, Idol, Reincarnation, Super Power, etc. (whatever the source returns).
- **Tri-state chips:** tap once = include (filled), tap twice = **exclude** (struck-through with `−`), tap again = clear. Show counts `+3 −1` next to the section title.
- **Year:** `ANY` + a scrollable year row from the current year down to 1960 with a quick `[ OLDER ▾ ]` picker; optional **year range** (from–to).
- **Min score:** the segmented bar must be tappable/draggable in 0.5 steps and show the value.
- Sticky bottom bar: `[ RESET ]` and `[ APPLY (128) ]` where the number is a cheap live result-count preview (AniList `pageInfo.total`, Jikan `pagination.items.total`, Kitsu `meta.count`) debounced 500 ms; hide the count if the source can't provide it.
- Save last-used filters; add `[ SAVE PRESET ]` (named, up to 10) and a presets row.
- With no query and no filters, show **Browse**: Trending, Seasonal, Top Rated, and a bordered **Genre tile grid** (tap → pre-filtered results).
- Recent searches (last 10) and "popular searches" chips when the input is focused and empty.
- Card badges and meta follow section 2; `10 EP` formatting; consistent card height.

---

## 5. COMMAND BAR: FIX THE KEYBOARD PROBLEM (critical)

When the input is focused the on-screen keyboard must **never hide the command bar**. Implement all of the following:
1. Viewport meta: `width=device-width, initial-scale=1, viewport-fit=cover, interactive-widget=resizes-content`.
2. Use `window.visualViewport` (resize + scroll events) to compute the keyboard height: `kb = window.innerHeight - visualViewport.height - visualViewport.offsetTop`; position the bar at `bottom: kb` (with `transform: translateY(-kb)` or CSS variable `--kb`). Use `100dvh`, never `100vh`, for the app shell.
3. In the Capacitor build: `@capacitor/keyboard` with `resize: 'body'` (or `native`) and `Keyboard.addListener('keyboardWillShow'/'keyboardWillHide')` to drive the same `--kb` variable; set Android `windowSoftInputMode="adjustResize"`.
4. While the keyboard is open: **hide the bottom nav**, keep the bar docked **directly above the keyboard**, and let the suggestion chips sit just above the input. The input must call `scrollIntoView({block:'end'})` after the keyboard animation settles (~250 ms).
5. The bar has a solid background, top border and a soft top shadow, plus a **dim backdrop** over the content (tap to close). Content gets bottom padding so nothing is permanently hidden.
6. Placeholder is one line: `type a command…`; the suggestion chips are **tappable autocomplete** (they fill the input and run on Enter/`[ RUN ]`), filtered live as the user types, horizontally scrollable.
7. Output: results of commands (`help`, errors, confirmations) print above the input as terminal lines in a scrollable area (max 40% of the visible viewport), with command history (↑/↓ chips or swipe) for the last 20 commands.
8. Commands must all work: `search <text>`, `src al|mal|kt|anilist|jikan|kitsu`, `theme <name>` (all 8 themes), `font <name>`, `name <text>` (changes profile name), `list watching|completed|hold|dropped|plan`, `random`, `export`, `import`, `help`, `clear`. Unknown commands show `ERR: UNKNOWN COMMAND, TYPE help`.

---

## 6. SOURCE SHEET & STATUS MODEL

One status model used by the header dots, Settings chips and the sheet: `OK` · `SLOW` (>2 s) · `DEGRADED` (recent failures, circuit-breaker half-open) · `DOWN` · `CHECKING`.
- Sheet rows show: name, description, status tag, **latency (ms)**, **last checked time**, and a small rate-limit usage bar. Active row uses the selected-state rule (readable `ACTIVE` tag using `--bg` text on `--ink` fill).
- Tapping a `DEGRADED/DOWN` source asks `[ USE ANYWAY ]` / `[ CANCEL ]` and explains the fallback chain.
- `[ RE-PING ALL SERVERS ]` animates per-row (`CHECKING`) and updates real results; never leave `…` placeholders after completion.
- Settings → PRIMARY SOURCE chips: `AL · OK 120ms`, `MAL · DEGRADED`, `KT · OK` (same model).

---

## 7. DETAIL SCREEN ENHANCEMENTS

**Structure:** compact header (no extra clock bar on Detail) → hero → **sticky action bar** → a tab strip `OVERVIEW | EPISODES | CAST | STATS | RELATED` (sticky under the header) so the page stops being one endless scroll. Sections load lazily per tab (respect the optimization rules).
- **Hero:** banner (shorter, 140 px), poster, status pill, title, English + native titles, then a chip line `TV · 2026 · 12 EP · 24 MIN · FALL 2026`. `SRC: AL` becomes a real **tappable source switcher** that re-opens the same title on another source (via cross-IDs) with a fallback toast if not found.
- **Sticky bottom action bar** (above the nav): `[ + ADD TO LIST ]` / `[ WATCHING ▾ ]` full-width primary, plus icon buttons `♥` (pixel heart), `▶` trailer, `⇪` share, `⏰` remind. Labels never truncate (use shorter state labels: `+ LIST`, `WATCHING`, `PLANNED`, `COMPLETED`, `ON HOLD`, `DROPPED`).
- **OVERVIEW tab:** score panel (cross-source rows `AL / MAL / KT`, hide `RANK` if missing, show `—` only in the cross-source rows), next-episode card (`EP 11 // IN 6d 8h // WED 18:30`, `[ REMIND ]` using Notifications if permitted else `.ics`), **SPECIFICATIONS** KV table (hide rows with no data instead of printing `—`) with new rows: `SOURCE MATERIAL`, `STUDIO` (tap → search by studio), `PRODUCERS`, `COUNTRY`, `LICENSED BY`, `SYNONYMS`; synopsis with `[ MORE ▾ ]`; genres; **TAGS** with rank % and a `SPOILERS: HIDE/SHOW` toggle (AniList `tags{name rank isMediaSpoiler category}`; Kitsu categories; Jikan themes); **STREAMING / WATCH ON** buttons from external links filtered to streaming sites; **MY ENTRY** panel (status, `[ − ] 07 / 12 [ + ]` stepper, tap-to-set score bar 1–10, start/finish dates, rewatches, notes, `[ REMOVE ]`) shown whenever the title is in the list.
- **EPISODES tab:** list (number, title, air date, `[x]` watched checkbox that syncs progress), `[ MARK ALL UP TO HERE ]`, unaired episodes dimmed with a countdown. Lazy, 20 at a time.
- **CAST tab:** characters + Japanese voice actors; cards show **two-line names** with no hard truncation; tap opens a bottom sheet with the character's picture, role, VA, and description (fetched lazily). Staff section (director, composer, original creator, character design) from AniList `staff`.
- **STATS tab:** public score distribution and status distribution as segmented bar charts (AniList `stats`), members/favorites/popularity rank, rankings (`#12 HIGHEST RATED ALL TIME`, `#3 FALL 2026` when available), **OP/ED themes** (Jikan `/anime/{id}/themes`, lazy, with song title and artist).
- **RELATED tab:** relations (sequel/prequel/side story…) with relation-type labels, then recommendations; full titles, 2-line clamp.
- **Quick-List sheet fix:** remove the dead gap; layout = title (2 lines) → 5 status rows (current status shows `✓`) → score quick-set row (1–10 segmented) → `[ REMOVE ]` (if present) + `[ OPEN DETAIL ]`. Adding from this sheet toasts `> ADDED: <TITLE> → WATCHING [UNDO]`.
- `FAV` toggles a real favorite flag, shows a filled pixel heart, and favorites appear as a filter/tab in LIST.

---

## 8. LIST, CALENDAR, STATS, SETTINGS

### 8.1 LIST
- Status tabs: **scrollable strip with fade edges and snap; active tab auto-scrolls into view**; full counts: `ALL 3 · WATCHING 2 · COMPLETED 0 · ON HOLD 0 · DROPPED 0 · PLAN 1 · ♥ FAVS 1`.
- Toolbar (2 rows max): Row 1 = filter input + segmented `GRID | LIST | TABLE`. Row 2 = `SORT: UPDATED ▾` (sheet) + `[ FILTER ]` (format, genre, year) + `[ ⋯ ]` overflow containing `EXPORT JSON`, `EXPORT MAL XML`, `IMPORT JSON`. Remove these actions from the chip row.
- **Grid cards:** show poster, status badge, **MY score badge** (`★ 7`, hidden if unrated) instead of the public score, title, and `EP 07/12` + mini `SegBar`. Public score is shown only in Detail. In every view, label scores: `MY ★ 4/10` vs `AVG 8.0`.
- **List rows:** poster, title, `EP 06/12`, `SegBar`, `MY ★ 4/10`, `[ +1 ]` and `[ ⋯ ]` (change status / set score / favorite / remove). `[ +1 ]` on a PLAN title moves it to WATCHING and sets `started` date; reaching the last episode prompts `[ MARK COMPLETED ]`.
- **Table:** sticky header `TITLE | FMT | EP | PROG | MY | AVG`, columns sortable by tapping headers, `?` for unknown values, row tap opens Detail.
- Swipe left = `+1 EP`, swipe right = change status (with visible hint on first use).
- Empty states per tab with ASCII art and `[ BROWSE ANIME ]`.

### 8.2 CALENDAR
- Row 1: `[ < ]  WEEK 50 · 07–13 DEC  [ > ]  [ TODAY ]` (equal heights). Row 2: segmented `ALL ANIME | MY LIST`. Row 3: day strip with a small **count badge** under each day (e.g. `9`); today = accent underline.
- Day header: `THURSDAY 10.12 // 9 EPISODES // 2 FROM YOUR LIST`. Items grouped `AIRED` (dimmed, `✓ AIRED 07:30`) and `UPCOMING` (countdown), separated by the `NOW` line; my-list items pinned and marked with an accent dot.
- Item: time, poster, title (2-line clamp), `EP 11`, clean format + max 2 genres, `[ + LIST ]` / `✓ IN LIST`. Deduped. Format enums mapped.
- Source note: schedule is provided by AniList (fallback Jikan `/schedules`). Show `SCHEDULE SRC: AL` and a clear `KITSU HAS NO SCHEDULE: USING AL` notice instead of an unexplained mismatch.

### 8.3 STATS (interactive + richer)
- **Tap-through everywhere** (open a bottom sheet listing the matching titles with posters; each row opens Detail): tap a **status** line → that status list; tap a **score bar (1–10)** → titles with that score; tap a **genre** bar → titles in that genre with count, mean score and episodes; tap a **format** row; tap a **heatmap day** → what was watched that day; tap **top rated** rows.
- Summary KV adds: `COMPLETION RATE`, `AVG EP/DAY (30D)`, `CURRENT STREAK`, `LONGEST STREAK`, `FAVORITE GENRE`, `FAVORITE STUDIO`, `MEAN SCORE (RATED n/N)`.
- New panels: **Status split** (one stacked segmented bar), **Release year distribution** (decade histogram), **Top studios** (top 5 bars), **Episodes per week (last 12)** column chart, **Time watched** by genre (hours).
- **Heatmap rebuild:** 7 rows (MON–SUN) × 12–16 week columns of **square cells** (min 14 px, gap 3 px) with weekday labels on the left, month labels on top, 4 intensity levels (`░ ▒ ▓ █` or theme-tinted fills), legend `LESS ░▒▓█ MORE`, and tap-to-inspect.
- Every panel has a `▾` collapse and handles zero data gracefully with a helpful terminal empty state.

### 8.4 SETTINGS (everything must be functional and persisted)
Sections (collapsible, with a sticky mini-index at the top): **PROFILE** (new) · THEME PALETTE · FONT FAMILY · SOURCES & LANGUAGE · HOME LAYOUT (new) · DISPLAY & TACTILE FX · DATA & STORAGE · ABOUT.
- Keep all existing settings and wire any that aren't yet real (poster FX, grain, scanlines, haptics, title language, default view, font size, fallback chain, cache clear, export/import, reset).
- DATA & STORAGE additionally shows `DATA SAVER`, `HD POSTERS`, `IMAGE CACHE x MB / y MB [ CLEAR IMAGES ]`, `DATA USED THIS SESSION` and the `DEBUG LOG` if they exist from the optimization work; if missing, add them as specified there.
- Destructive actions (`RESET ALL DATA`, `CLEAR CACHE`) open a confirm sheet (`TYPE "RESET" TO CONFIRM` for the full reset).
- Selected rows follow the contrast rule from section 1.13 and swatches get borders.

---

## 9. THEMES: 8 PALETTES + SYSTEM (AUTO)

Keep **SYSTEM (AUTO)** (follows OS light/dark and maps to PAPER/INK) and offer **8 selectable palettes**: the 3 existing (**PAPER, INK, BLUEPRINT**, with the PAPER accent-text fix) plus **5 new**. All are restrained, non-neon, and must keep the grid/grain/line styling. Define each as CSS variables with the same token set and add `--sel-bg/--sel-fg/--sel-sub`, `--on-accent`, `--ok/--warn/--err`.

| Token | PHOSPHOR (dark) | AMBER (dark) | SLATE (dark) | SAKURA (light) | CONCRETE (light) |
|---|---|---|---|---|---|
| `--bg` | `#0B100D` | `#100D08` | `#0E1116` | `#E9DDD6` | `#CFCFCB` |
| `--surface` | `#121A15` | `#19150D` | `#151A21` | `#F2E9E3` | `#DCDCD8` |
| `--surface-2` | `#1A241D` | `#241E13` | `#1D232C` | `#DCCDC5` | `#BDBDB8` |
| `--ink` | `#D5E3D3` | `#E8DCC0` | `#D8DEE6` | `#2A1D1F` | `#111111` |
| `--ink-dim` | `#7F9484` | `#968A6E` | `#7C8794` | `#7A6A68` | `#55554F` |
| `--line` | ink @ 18% | ink @ 18% | ink @ 18% | ink @ 28% | ink @ 28% |
| `--accent` (fills) | `#6FAF7E` | `#D9A441` | `#7FA6D6` | `#B5384F` | `#A9301F` |
| `--accent-text` | `#6FAF7E` | `#D9A441` | `#7FA6D6` | `#9E2F44` | `#A9301F` |
| `--on-accent` | `#0B100D` | `#100D08` | `#0E1116` | `#F2E9E3` | `#F4F4F1` |
| `--ok / --warn / --err` | `#7DB58A / #D3A64B / #D9695F` | same | same | `#2F6B3A / #A8741A / #B3261E` | same as SAKURA |

- Character: **PHOSPHOR** = muted CRT sage-green, calm, like a lab terminal; **AMBER** = warm honey monochrome terminal; **SLATE** = cool steel-blue developer tool; **SAKURA** = warm blush paper with deep crimson accent; **CONCRETE** = industrial light gray with black ink and a brick-red spot color. Each theme gets its own set of grid-line and grain opacity values tuned so text never gets noisy.
- The theme picker shows a **live mini-preview card** for each palette (bg, surface, ink, accent swatches **with borders** + a tiny `[ BUTTON ]` sample), a clear `ACTIVE` tag that passes contrast, and applies instantly with no flash (set `data-theme` before first paint; update `<meta name="theme-color">` and the Android status/nav bar color).
- Posters must look right on every theme (placeholder color, dither overlay uses theme ink).
- **Automated contrast check** (section 1.13) must pass for all 8 palettes: body text ≥ 4.5:1, dim text ≥ 4.5:1 (or ≥ 3:1 only for decorative/large), accent text ≥ 4.5:1, inverted/selected pairs ≥ 4.5:1, focus ring ≥ 3:1.

---

## 10. ACCEPTANCE CHECKLIST (verify each, then record results in `UI_AUDIT.md`)

1. Top bar has **no** gear icon; Settings reachable only via `SYS`; source chip identical on every screen; no duplicated source chips on Home/Find.
2. Home shows the dashboard with the user's name (bold Doto/Pixelify), rank, overview tiles, today strip, sparkline, quick actions; first-run name prompt works and is editable in Settings; all new Home sections load lazily and can be hidden/reordered.
3. Airing Today: deduped, count correct, max 5, past/upcoming states, `NOW` line, `[ + LIST ]` states.
4. Command bar stays visible **directly above the keyboard** on Android Chrome and in the Capacitor APK; all commands work; no content hidden behind it.
5. Find toolbar aligned; active filter chips; genres `[ MORE ▾ ]` shows the full tag/theme catalog with search and include/exclude; filters actually change results on all 3 sources; result-count preview works or hides gracefully.
6. Detail has tabs, sticky action bar, working source switcher, episodes/cast/stats/related tabs, tags with spoiler toggle, MY ENTRY panel, no truncated primary buttons, no empty `—` rows.
7. List: scrollable tabs with all statuses reachable, clean toolbar, my-score vs public-score labelled, table with sticky headers, `+1` moves PLAN → WATCHING, overflow menu has export/import.
8. Calendar: clean header, day counts, grouped AIRED/UPCOMING, deduped, enums mapped, source note.
9. Stats: all panels interactive with drill-down sheets, readable square-cell heatmap with labels, new metrics present.
10. Settings: PROFILE and HOME LAYOUT added, every setting functional, adult content default **OFF** with confirm, destructive actions confirmed.
11. 8 palettes + SYSTEM(AUTO) work; contrast script passes for every palette; selected/active states and swatches are clearly visible in all of them.
12. No regressions: data layer, caching, rate limits, fallback chain, offline, Data Saver and image cache still behave exactly as before; no console errors; no layout shift; smooth scrolling.

Deliver the updated project, a short changelog, and `UI_AUDIT.md` (issue → fix → how verified).
