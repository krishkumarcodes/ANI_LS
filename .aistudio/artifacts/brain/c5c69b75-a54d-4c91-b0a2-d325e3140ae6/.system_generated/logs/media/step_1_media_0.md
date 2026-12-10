# BUILD PROMPT: "ANI_LS" — A Terminal-UI Anime List App

You are a senior product designer and full-stack engineer. Build a complete, working, mobile-first anime list app (a modern MyAnimeList alternative) with a refined **terminal / TUI visual language**. Everything must work for real: real API calls, real images, real persistence. **No mock data, no placeholders, no lorem ipsum, no dead buttons.** Every button, tab, toggle and input described below must be wired to real behavior.

I am attaching reference screenshots. Study them before writing code. Extract these shared traits and apply them everywhere:

- Monospace and pixel/dot-matrix type, uppercase micro-labels with wide tracking, `//` and `::` as separators.
- Graph-paper grid backgrounds, dotted rules, corner brackets, boxed panels with 1px borders, subtle film grain / noise.
- Segmented block progress bars (`▮▮▮▮▮▯▯▯`), key:value data tables (`TEMP : 24.6`), bracketed buttons (`[ CLOSE ]`), inline command bars (`→ Add a follow-up`), tab strips with an underline on the active tab, collapsible sections (`▾ SECTION`).
- Restrained palettes: warm paper beige with near-black ink, deep ink black with off-white text, navy-on-white. One accent color at a time, used sparingly. **No neon, no glow, no gradients-for-the-sake-of-gradients, no glassmorphism.** The refined, "designed object" feel of the Init habit tracker is the baseline; push it further: more detail, more character, more cohesion.

Think of it as a precision instrument for anime, not a hacker costume. It must look expensive, calm and intentional, with posters as the only rich color on screen.

---

## 1. TECH STACK & PROJECT CONFIG

- **React 18 + TypeScript + Vite**, **Tailwind CSS** (extend theme with the tokens below), **React Router (HashRouter)** so it works inside a WebView/APK.
- **State:** Zustand (with `persist`). **Server data:** TanStack Query with a persisted cache. **Local database:** Dexie (IndexedDB) for the user's library.
- **Icons:** `pixelarticons` (MIT, pixel-grid SVG icons) as the primary set. Mix in Unicode box-drawing/block characters (`┌ ┐ └ ┘ ─ │ ├ └ ▮ ▯ █ ░ ▒ ▓ ▸ ▾ → ✕`). Fallback to `lucide-react` only if a pixel icon does not exist.
- **Animation:** Framer Motion, only for snappy step-based transitions (use `steps()`/linear easing, 120–200 ms; nothing bouncy or floaty).
- **Fonts (all free/OFL, load via Google Fonts with `display=swap` or `@fontsource` packages so they work offline; always include the fallback stack `ui-monospace, SFMono-Regular, Menlo, monospace`):**
  - Display / big headings: **Doto** (dot-matrix), fallback **Tiny5** or **Jersey 10**.
  - Default body/UI mono: **Geist Mono**.
  - User-selectable alternatives (Font switcher in Settings, like a font menu with `[OFL]` tags): **JetBrains Mono, Fragment Mono, IBM Plex Mono, Space Mono, Martian Mono, Silkscreen** (small caps labels only).
  - Native/Japanese title glyphs: **DotGothic16** (pixel Japanese), fallback `"Noto Sans JP"`.
- **PWA / Android-ready:** add a web manifest, service worker (cache app shell + fonts + visited cover images), `viewport-fit=cover`, safe-area insets (`env(safe-area-inset-*)`), theme-color meta that follows the active theme, and structure the project so it can be wrapped with **Capacitor** into an APK without changes (no `localStorage`-only assumptions, no server code, all calls from the client).
- No API keys are needed. No backend. No login. All user data stays on device.
- Folder structure: `src/{api,store,db,components,screens,theme,hooks,lib,assets}`.

---

## 2. DATA SOURCES (3 REAL APIs, ALL FREE, NO KEY)

Build a **provider adapter layer**: each source implements the same interface and returns a **unified `Anime` model**. UI never touches raw API shapes.

```ts
interface Anime {
  uid: string;              // `${source}:${id}`
  source: 'anilist' | 'jikan' | 'kitsu';
  id: number | string;
  malId?: number; anilistId?: number; kitsuId?: string;   // cross-reference IDs when known
  title: { romaji?: string; english?: string; native?: string };
  poster: { small: string; medium: string; large: string; color?: string };
  banner?: string;
  synopsis?: string;
  score?: number;           // normalized 0–10, one decimal
  scoreCount?: number; rank?: number; popularity?: number; favorites?: number;
  format?: string;          // TV, MOVIE, OVA, ONA, SPECIAL, MUSIC
  status?: string;          // AIRING, FINISHED, UPCOMING, HIATUS
  episodes?: number; durationMin?: number;
  season?: string; year?: number; startDate?: string; endDate?: string;
  ageRating?: string;
  genres: string[]; studios: string[];
  nextEpisode?: { episode: number; airingAt: number };
  trailerUrl?: string;
  externalLinks?: { site: string; url: string }[];
}
```

### 2.1 AniList (default source) — GraphQL
- Endpoint: `POST https://graphql.anilist.co`, `Content-Type: application/json`, body `{ query, variables }`. Rate limit ~90 req/min (may be lowered to 30): handle `429` using the `Retry-After` header.
- Use `Page(page, perPage)` queries on `media(type: ANIME, ...)` with: `search`, `sort` (`TRENDING_DESC`, `POPULARITY_DESC`, `SCORE_DESC`, `START_DATE_DESC`), `season`, `seasonYear`, `genre_in`, `format_in`, `status`, `isAdult: false` by default.
- Fields: `id idMal title{romaji english native} coverImage{medium large extraLarge color} bannerImage description(asHtml:false) format status episodes duration season seasonYear startDate{year month day} endDate{year month day} averageScore meanScore popularity favourites rankings{rank type context allTime} genres studios(isMain:true){nodes{name}} nextAiringEpisode{episode airingAt timeUntilAiring} trailer{id site} externalLinks{site url} characters(perPage:12,sort:ROLE){edges{role node{name{full} image{medium}} voiceActors(language:JAPANESE){name{full} image{medium}}}} relations{edges{relationType node{id title{romaji} coverImage{medium} format type}}} recommendations(perPage:10,sort:RATING_DESC){nodes{mediaRecommendation{id title{romaji} coverImage{large} averageScore}}} staff(perPage:8){edges{role node{name{full}}}}`
- Schedule: `Page{ airingSchedules(airingAt_greater:$start, airingAt_lesser:$end, sort:TIME){ airingAt episode media{...} } }`.
- Normalize `averageScore` (0–100) → 0–10.

### 2.2 Jikan v4 (unofficial MyAnimeList data) — REST
- Base: `https://api.jikan.moe/v4`. Limits: 3 req/s, 60 req/min. Queue all Jikan requests through a throttled queue (≥ 350 ms apart); on `429` back off with retry; on `5xx` retry twice then fail gracefully to the fallback source.
- Endpoints: `/anime?q=&page=&limit=&order_by=&sort=&genres=&type=&status=&sfw=true`, `/top/anime?filter=airing|bypopularity|favorite`, `/seasons/now`, `/seasons/{year}/{season}`, `/seasons/upcoming`, `/schedules?filter=monday..sunday`, `/anime/{id}/full`, `/anime/{id}/characters`, `/anime/{id}/episodes`, `/anime/{id}/recommendations`, `/anime/{id}/pictures`, `/genres/anime`.
- Map: `images.jpg.{image_url,large_image_url}`, `title`, `title_english`, `title_japanese`, `score`, `scored_by`, `rank`, `popularity`, `members`, `favorites`, `synopsis`, `type`, `status`, `episodes`, `duration`, `season`, `year`, `aired`, `rating`, `genres[]`, `studios[]`, `trailer.url`, `external[]`. Pagination via `pagination.has_next_page`.
- Show MAL score and MAL rank labelled **MAL**.

### 2.3 Kitsu — JSON:API
- Base: `https://kitsu.io/api/edge`. Headers: `Accept: application/vnd.api+json`.
- Endpoints: `/anime?filter[text]=&page[limit]=20&page[offset]=&sort=-averageRating|popularityRank|-startDate&include=categories,genres&filter[subtype]=&filter[status]=`, `/trending/anime`, `/anime/{id}?include=categories,genres,episodes,animeProductions.producer,castings.character,streamingLinks`, `/mappings?filter[externalSite]=myanimelist/anime&filter[externalId]={malId}&include=item` (to resolve a MAL id to a Kitsu anime).
- Map: `attributes.canonicalTitle`, `titles.{en,en_jp,ja_jp}`, `posterImage.{tiny,small,medium,large,original}`, `coverImage`, `synopsis`, `averageRating` (string 0–100 → /10), `ratingRank`, `popularityRank`, `userCount`, `favoritesCount`, `episodeCount`, `episodeLength`, `status`, `subtype`, `startDate`, `endDate`, `ageRating`, `youtubeVideoId`, `nextRelease`.

### 2.4 Source behavior
- Settings has `PRIMARY SOURCE` (default AniList) and a **fallback chain** toggle: if the primary fails or returns empty, automatically retry via the next source and show a small `SRC: JIKAN (fallback)` tag.
- Every list/detail screen has a **source switcher** `[AL] [MAL] [KT]` in the header so the user can re-run the same view on another source.
- **Cross-source scores** panel on Detail: lazily fetch the same title from the other two sources (via `idMal` from AniList → Jikan `/anime/{malId}`; Kitsu via `/mappings`) and display three score rows side by side. Best-effort; show `—` if unavailable.
- Footer/About must credit **AniList, MyAnimeList (via Jikan) and Kitsu** as data sources, with a note that the app is non-commercial and unaffiliated.

### 2.5 Network layer requirements
- Central `fetchJson` with `AbortController`, 10 s timeout, exponential backoff (max 3 tries), per-provider rate limiter, request de-duplication.
- TanStack Query caching: lists 10 min stale, details 60 min stale, persisted to IndexedDB so previously viewed content opens **offline**.
- Search is debounced 400 ms and cancels in-flight requests.
- Infinite scroll with an `IntersectionObserver`; show `[ LOAD MORE ]` as a manual fallback.
- Errors are shown in terminal style, never as raw exceptions, e.g.:
  `ERR 429 // RATE LIMITED // RETRY IN 3s [ RETRY NOW ]`, `ERR NET // OFFLINE // SHOWING CACHED DATA`.

---

## 3. DESIGN SYSTEM

### 3.1 Themes (3, switchable, persisted; default follows system dark/light → PAPER / INK)

| Token | PAPER | INK | BLUEPRINT |
|---|---|---|---|
| `--bg` | `#D8D3C4` | `#0C0C0B` | `#ECEBE6` |
| `--surface` | `#E4E0D3` | `#151513` | `#F6F5F1` |
| `--surface-2` | `#CBC6B6` | `#1E1E1B` | `#DEDDD6` |
| `--ink` | `#1A1A17` | `#E7E4DA` | `#1B1F4B` |
| `--ink-dim` | `#5E5B50` | `#8A877C` | `#5A5F8A` |
| `--line` | `#1A1A17` @ 28% | `#E7E4DA` @ 18% | `#1B1F4B` @ 30% |
| `--accent` | `#D2461C` (burnt vermilion) | `#E8D9A8` (warm bone) | `#1B1F4B` fill + `#D2461C` spot |
| `--ok` / `--warn` / `--err` | `#2F6B3A` / `#A8741A` / `#B3261E` | `#7DB58A` / `#D3A64B` / `#D9695F` | same as PAPER |

Rules: one accent per screen region; accent is for the active tab, primary action, current-episode marker, and the airing indicator only. Never use saturated neon.

### 3.2 Texture & atmosphere
- **Graph-paper grid** background: 24 px grid using two `linear-gradient`s at `--line` 8% opacity, fixed to the viewport.
- **Film grain**: full-screen SVG `feTurbulence` noise overlay, `pointer-events:none`, opacity 6–9%, toggle in Settings (`GRAIN: ON/OFF`).
- Optional **scanline/CRT** effect is OFF by default; if ON it must be extremely subtle (no curvature, no flicker, no glow).
- Panels: 1 px border, 2 px radius (almost square). Corner brackets `┌ ┐ └ ┘` drawn with pseudo-elements on hero panels.
- Dividers: dotted 1 px rules `· · · · ·` between sections.
- Poster treatment: posters stay in true color. Add a light halftone/dot overlay (`mix-blend-mode: multiply`, 10% opacity) and a 1 px inner border. Settings has `POSTER FX: COLOR | MONO DITHER`. MONO DITHER = CSS `grayscale(1) contrast(1.35)` plus a dot-pattern overlay in the theme ink color (pure CSS, so no canvas CORS problems).
- Image loading: show the AniList `coverImage.color` (or `--surface-2`) as a flat block with a tiny block-character spinner `▖▘▝▗`, then fade in with a 160 ms stepped transition. Use `loading="lazy"`, `decoding="async"`, `srcset` where possible, and `referrerpolicy="no-referrer"`. If an image fails, show an ASCII placeholder panel `[ NO IMG ]` with the title initials.

### 3.3 Typography scale
- `display`: Doto 44/44, uppercase (screen titles like `TUESDAY`-style big headers, rank numbers, big scores).
- `h1`: Geist Mono 20/24 uppercase, tracking 0.04em. `h2`: 14/18 uppercase tracking 0.08em.
- `body`: 13/20. `micro-label`: 10/12 uppercase tracking 0.14em in `--ink-dim`.
- Numbers always `font-variant-numeric: tabular-nums`.
- Title language toggle (Settings and Detail): `ROMAJI | ENGLISH | NATIVE`.

### 3.4 Core components (build as reusable)
1. **`<Panel title>`**: bordered box with a micro-label tab on the top-left edge, optional collapse (`▾/▸`).
2. **`<KV rows>`**: aligned key : value table (`STUDIO : MAPPA`) with dotted leaders.
3. **`<SegBar value max segments=20>`**: segmented block bar (like the progress indicator reference). Used for score, episode progress, genre stats. Filled segments in `--ink`, empty in `--line`, current marker in `--accent`.
4. **`<Btn variant="solid|outline|ghost|icon" >`**: bracket style `[ ADD TO LIST ]`; pressed state inverts colors instantly (no ripple); min touch target 44 px; haptic `navigator.vibrate(8)` where supported (toggle in Settings).
5. **`<Chip>`**: 1 px outlined tag for genres/status; selected = inverted.
6. **`<Tabs>`**: uppercase strip with 2 px underline on active tab and a keyboard-style hint (`^1 ^2`).
7. **`<Card>`**: poster card (see §4.2).
8. **`<CmdBar>`**: persistent bottom command line (see §5).
9. **`<Sheet>`**: bottom sheet with drag handle `═══`, used for filters, status picker, score picker, source switcher.
10. **`<Stepper>`** for episode count: `[ − ] 07 / 12 [ + ]`.
11. **`<AsciiEmpty>`**: empty-state illustrations built from box-drawing characters with a one-line instruction.
12. **`<Toast>`**: single-line terminal message at the top, `> ADDED: FRIEREN → WATCHING`, auto-dismiss 2.2 s, with `[UNDO]`.

---

## 4. APP LOGO & BRANDING

Name: **ANI_LS** (read "ani-ls", like the `ls` command listing your anime). The blinking underscore is the brand signature; use it on the splash, in the header wordmark, and as the loading cursor.

**Logo mark (build as inline SVG, pixel-perfect, no blur):** a rounded-square app tile containing a stepped pixel "play" triangle with a block cursor beneath it.

```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 128 128" shape-rendering="crispEdges">
  <rect width="128" height="128" rx="28" fill="#0E0E0C"/>
  <g fill="#E7E4DA">
    <rect x="32" y="28" width="16" height="8"/>
    <rect x="32" y="36" width="32" height="8"/>
    <rect x="32" y="44" width="48" height="8"/>
    <rect x="32" y="52" width="64" height="8"/>
    <rect x="32" y="60" width="48" height="8"/>
    <rect x="32" y="68" width="32" height="8"/>
    <rect x="32" y="76" width="16" height="8"/>
  </g>
  <rect x="32" y="96" width="32" height="8" fill="#D2461C"/>
</svg>
```

- Refine it: add a faint 8 px dither pattern in the bottom-right corner of the tile and a 1 px inner border at 12% opacity. Provide the same mark in a light version (paper tile `#D8D3C4`, ink triangle, vermilion cursor).
- Generate and wire: `favicon.svg`, PWA icons 192/512 (maskable with safe-zone padding), Apple touch icon, **Android adaptive icon** (foreground = triangle + cursor, background = flat `#0E0E0C`), and a monochrome themed icon layer.
- **Splash / boot sequence (≈1.6 s, skippable by tap, shown once per session):** black screen, typed lines in Geist Mono:
  `> ANI_LS v1.0` → `> LOADING SOURCES... ANILIST [OK] JIKAN [OK] KITSU [OK]` (these are real, parallel pings to each API; show `[FAIL]` honestly if one is down) → `> READY_` then cross-fade to Home. Include a segmented loading bar.

---

## 5. NAVIGATION & GLOBAL UI

- **Top bar (all screens):** left: logo mark + screen label (`HOME`), center: nothing, right: source switcher chip `[AL ▾]`, and a settings icon. Under the bar, a thin dotted rule with live clock `TUE 09.12.26 17:13` in micro-label style (real device time).
- **Bottom nav (5 slots, always visible, custom pixel icons + 3-letter labels):**
  1. `HOM` — Home / dashboard
  2. `FND` — Find (search + browse)
  3. `LST` — My list (library)
  4. `CAL` — Weekly airing schedule
  5. `SYS` — Settings, stats & about
  The active slot is inverted (ink fill, bg-colored icon). Swiping horizontally between adjacent tabs is supported.
- **Command bar (`<CmdBar>`):** a collapsible input docked above the nav, styled like `→ type a command…`. Opens via the `>_` icon in the top bar or by pressing `/` on keyboards. Real commands (autocomplete list, tap to run):
  - `search <text>` → opens Find with that query
  - `src anilist|jikan|kitsu` → switch primary source
  - `theme paper|ink|blueprint`
  - `font <name>`
  - `list watching|completed|hold|dropped|plan` → opens that library tab
  - `random` → opens a random popular anime
  - `export` / `import`
  - `help` → prints the command list as terminal output in a sheet
- Page transitions: 140 ms stepped horizontal slide; list items appear with a 20 ms-staggered "type-in" reveal (opacity steps, not slides).
- Android back button / swipe-back always works; Detail opens as a route (deep-linkable `#/anime/:source/:id`).

---

## 6. SCREENS (BUILD ALL, FULLY FUNCTIONAL)

### 6.1 HOME (`HOM`)
Big Doto heading with the current weekday and date (like `TUESDAY`), subline `02.07.24 17:13`. Then collapsible panels:
1. **`▾ CONTINUE WATCHING`** — horizontal scroll of library items with status WATCHING: poster, title, `EP 07/12`, segmented progress bar, and a `[ +1 ]` button that increments the episode right there (updates DB, toast with undo). Empty state → `[ BROWSE ANIME ]`.
2. **`▾ AIRING TODAY`** — items airing today from the schedule with local time and a live countdown `NEXT EP IN 03h 12m` (ticks every minute).
3. **`▾ TRENDING NOW`** — horizontal poster row (source-based trending).
4. **`▾ THIS SEASON`** — grid of 2 columns, 6 items, `[ VIEW ALL ]` opens Find pre-filtered to the current season (season/year derived from today's date).
5. **`▾ TOP RATED`** and **`▾ MOST POPULAR`** — numbered ranked lists with big Doto rank numerals `01 02 03`, mini poster, score `8.7`, and a `SegBar`.
6. **Stats strip** — three KV cells: `WATCHING 12 / COMPLETED 84 / MEAN SCORE 7.9` from the local library.

### 6.2 FIND (`FND`)
- Sticky search input: `> search anime_` with clear `[✕]`; debounced live results; recent searches (last 10, tap to rerun, `[CLEAR]`).
- **Filter sheet** (`[FILTERS]` button with an active-filter count badge): Format (TV/MOVIE/OVA/ONA/SPECIAL), Status (airing/finished/upcoming), Season + Year pickers, Genres (multi-select chips loaded from the active source), Sort (Trending/Popularity/Score/Newest/A–Z), Min score (segmented slider 0–10), `[ APPLY ]` and `[ RESET ]`.
- **View toggle:** `GRID` (2/3 cols, poster cards) | `LIST` (compact rows with poster, title, format·year·eps, score) | `TABLE` (dense KV rows). Persisted.
- Results show source tag, infinite scroll, and skeletons built from blocky gray bars (no spinners except the block-char one).
- No query + no filters → show **Browse** sections (Trending, Seasonal, Top Rated, Genres grid as bordered tiles).

### 6.3 DETAIL (`#/anime/:source/:id`)
Top to bottom:
1. **Hero:** banner (or blurred/duotone poster if none) with the poster overlapping at left in a bracketed frame, status pill (`● AIRING` accent / `FINISHED`), back arrow `[ ← ]`, share `[ ⇪ ]` (Web Share API, fallback copy link), source chip.
2. **Title block:** main title (language toggle), alternate titles in micro-label, native title in DotGothic16.
3. **Primary actions row:** `[ + ADD TO LIST ]` (opens status sheet: WATCHING / COMPLETED / ON HOLD / DROPPED / PLAN TO WATCH → creates the library entry) — once added it becomes `[ WATCHING ▾ ]` to change/remove; `[ ♥ FAVORITE ]` toggle; `[ ▶ TRAILER ]` (opens an in-app embedded YouTube player sheet, or the external link).
4. **Score panel:** huge Doto score `8.7`, `SegBar` out of 10, `RANK #12 / POP #45 / FAV 8,421`. **Cross-source scores** rows: `AL 8.7 ▮▮▮▮▮▮▮▮▯▯`, `MAL 8.6 …`, `KT 8.5 …` (lazy).
5. **Info table (KV):** FORMAT, EPISODES, DURATION, STATUS, AIRED, SEASON, STUDIO, SOURCE, RATING.
6. **Next episode:** if airing, `EP 09 // IN 2d 04h 11m // SAT 17:30` with `[ ⏰ REMIND ]` (schedules a local notification when permitted; otherwise creates an `.ics` download).
7. **Synopsis:** clamp to 6 lines with `[ MORE ▾ ]`; strip HTML safely.
8. **Genres** as chips (tap → Find with that genre).
9. **Episodes list** (if the source provides it): number, title, air date, and a checkbox `[x]` that marks watched and syncs with the library progress.
10. **Characters & voice actors:** horizontal cards with circular-cropped pixel-bordered avatars, role (MAIN/SUPPORTING), VA name.
11. **Relations** (sequels, prequels, side stories) and **Recommendations**: poster rows; tap opens their Detail.
12. **Pictures / external links** (official site, streaming platforms when available) as bracket buttons.
13. If this title is in the library: an **editable "MY ENTRY" panel**: status, `Stepper` for episodes, 10-segment tap-to-set score, start/finish dates (date inputs), rewatch count, notes textarea (auto-saves), `[ REMOVE FROM LIST ]` with confirm sheet.

### 6.4 LIST (`LST`) — the MyAnimeList part
- Tabs: `ALL | WATCHING | COMPLETED | ON HOLD | DROPPED | PLAN` with counts.
- Sort: title, score, last updated, progress, release year; Filter by genre/format; local search within the list.
- Views: Grid / Compact list / Table. Each row/card shows poster, title, `EP 07/12` with `SegBar`, my score, and quick actions: `[ +1 ]`, `[ ⋯ ]` (change status, set score, remove). Swipe-left = `+1 EP`, swipe-right = change status.
- Auto-rule: when episodes reach the total, prompt `[ MARK COMPLETED ]`.
- **Offline:** library entries store a metadata snapshot (titles, poster URLs, genres, episode count, score) so the whole list renders with no network; posters come from the service-worker cache when visited.
- Data safety: `EXPORT` (JSON and MAL-style XML optional), `IMPORT` (JSON, merge or replace with confirmation), stored via Dexie.

### 6.5 CAL (`CAL`)
- Week strip `MON TUE WED THU FRI SAT SUN` (today highlighted with accent underline) + date arrows to move weeks.
- For the selected day: a timeline of airing episodes sorted by local time (`17:30  EP 09  TITLE`), poster thumbnail, `[ + ]` add to list, items already in the user's WATCHING list pinned to the top with an accent dot.
- Data from AniList `airingSchedules` (default) or Jikan `/schedules`; timestamps converted to the device's timezone.
- Toggle `ALL | MY LIST ONLY`.

### 6.6 SYS (`SYS`) — Stats, Settings, About
Tabs: `STATS | SETTINGS | ABOUT`.
- **STATS:** computed from the library: totals, days watched (episodes × duration), mean score, **score distribution histogram** as vertical segmented bars (like the equalizer-style bar reference), **genre breakdown** as horizontal `SegBar`s with percentages, **format split**, **activity heatmap** (a 7×N dot grid of watch-updates per day using `░▒▓█`), and top-rated list.
- **SETTINGS:** Theme (PAPER/INK/BLUEPRINT with live preview swatches), Font (list with `[OFL]` tags, live preview, like a font picker menu), Font size (S/M/L), Title language, Primary source, Fallback chain toggle, Show adult content (OFF by default, requires confirm), Poster FX, Grain, Scanlines, Haptics, Default list view, Clear cache `[ CLEAR ]`, Export/Import, Reset app (double confirm).
- **ABOUT:** logo, version, data-source credits with links, open-source licenses (fonts, pixelarticons), disclaimer `NOT AFFILIATED WITH ANILIST, MYANIMELIST OR KITSU`.

---

## 7. INTERACTION & POLISH DETAILS
- Every button has a pressed state (instant invert), a disabled state (50% ink, dashed border) and a loading state (`[ ADDING… ▖ ]`).
- Optimistic updates for library actions with undo toasts.
- Skeletons: blocky `░░░░` bars with a stepped shimmer.
- Long-press a poster anywhere → quick-add sheet (status picker) without opening Detail.
- Pull-to-refresh on Home/List/Calendar with a `[ REFRESHING ▖ ]` indicator.
- Accessibility: AA contrast in all 3 themes, visible focus rings (2 px dashed accent), `aria-labels` on icon buttons, respects `prefers-reduced-motion` (disables all animation and grain), text scaling.
- Performance: virtualize long lists (`@tanstack/react-virtual`), image lazy-loading, memoized cards, keep initial JS < 250 KB gzip with route-level code splitting.
- All dates/times use the device locale and timezone; numbers use tabular figures.

---

## 8. QUALITY BAR & ACCEPTANCE CHECKLIST
Before you finish, verify and fix:
1. All three sources return real data, show real posters, and the source switcher and fallback chain work.
2. Search, filters, sorting, infinite scroll and the three view modes work on every list.
3. Add/edit/remove library entries, episode counter, scores, notes, export/import all persist after a full reload and work offline.
4. Detail pages load for AniList, Jikan and Kitsu IDs; cross-source scores populate or show `—` gracefully.
5. Rate limiting and errors never crash the UI; messages are terminal-styled with retry.
6. Splash, theme switching, font switching, grain and poster FX all work and persist.
7. Layout is flawless on 360–430 px wide screens with safe areas; looks good in tablet/desktop too (centered 480 px column with the grid background visible on the sides).
8. No console errors, no unused placeholder screens, no lorem ipsum.

Deliver the full working project (all files), a short README with run/build steps (`npm i`, `npm run dev`, `npm run build`) and Capacitor steps for generating the Android APK.
