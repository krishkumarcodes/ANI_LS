# CHANGELOG

All notable changes to **ANI_LS** are documented in this file.
Every release produces a preserved, versioned APK under [`apk/`](./apk) and on [GitHub Releases](https://github.com/krishkumarcodes/ANI_LS/releases), with the latest release always marked **STABLE**.

---

## [1.0.6] — 2026-12-12 `[STABLE]`
**Artifact:** `apk/ANI_LS-v1.0.6-stable.apk` (`versionCode: 7`, `21M`, SHA-256: `a811602d11e84229160e58248fdeaf072440ceebe93335ace5c069aa5de6265f`)

### Fixed & Hardened
- **Home Section Loading & Staggered Wave 2 (`HomeViewModel`, `HomeScreen`):** Detached Airing Today (`maxPages = 1`) from blocking Trending, replaced all-or-nothing Wave 2 `await()` with independent staggered section loads (`THIS SEASON`, `TOP RATED`, `MOST POPULAR`) exposing per-section skeletons, error states, and inline `[ RETRY ]` buttons, and serialized lazy dynamic categories (`Semaphore(1)`) behind Wave 2 so `30/min` API quotas stay healthy.
- **Fast Search & Automatic 429/Timeout Failover (`NetworkClient`, `AnimeRepository`, `ProviderRegistry`, Providers):** Reserved exclusive `USER` quota slots in `ProviderRateLimiter` so background traffic never starves interactive searches, added `failFastOn429` + cooldown tracking (`isRateLimited`) to route immediately to `Kitsu` / `Shikimori` when AniList throttles, tightened OkHttp timeouts (`11s` call / `5s` connect), aborted dead Jikan `/genres` retries on timeout, updated default Shikimori base URL to `https://shikimori.io/api` (removing `301` redirect hops), and preserved user sort flags alongside Kitsu text queries.
- **Search Stability & View-Mode Fix (`FindViewModel`, `FindScreen`):** Removed `defaultViewMode` and `gridColumns` from `FindPrefsKey` so switching `GRID | LIST | TABLE` or `2C | 3C` no longer triggers network reloads, seeded `StaticFilterCatalog` immediately without waiting on live `/genres`, loaded browse feeds incrementally with empty-filter guards, and canceled background `browseJob` whenever Search or Filters run. See [`FIX_AUDIT.md`](./FIX_AUDIT.md).

---

## [1.0.5] — 2026-12-12 `[ARCHIVED]`
**Artifact:** `apk/ANI_LS-v1.0.5-stable.apk` (`versionCode: 6`, `22M`, SHA-256: `0be27bde4acf2adb61f6e900a84e067840e467b83fba563e53bf90b4d36bd4f7`)

### Fixed, Added & Hardened
- **Network Reliability & Self-Healing (`NetworkMonitor`, `NetworkClient`, `AnimeRepository`, `TuiPoster`):** Converted `NetworkMonitor` to an advisory hint rather than a hard fail-closed gate, kept boot probes from tripping 60s `DOWN` circuit breakers on slow TLS handshakes, enabled automatic fallback on empty discovery/schedule responses with aggregated failure reasons, switched Coil counting to real transferred body bytes + tap-to-retry on `[ NO IMG ]`, and added `[ RUN SELF-TEST ]`, `[ COPY REPORT ]`, `[ RECOVER ]`, and a 15s Home auto-recovery watchdog in `SYS > DEBUG`.
- **4th Core Provider & Free Enrichments (`ProviderRegistry`, `ShikimoriProvider`, `AnimeThemesProvider`, `TraceMoeProvider`):** Added **Shikimori `[SH]`** (browse, search, detail, roles/cast, calendar, genres, censored gating), lazy **AnimeThemes** OP/ED theme song listings (`[ OPEN ↗ ]` browser links), optional **trace.moe** `[ SCREENSHOT ]` lookup on `FND` via zero-permission Android Photo Picker, and configurable provider enable/order + custom base URL overrides in `SYS`.
- **Expandable Filter Catalog & Cross-Device 18+ Safety (`StaticFilterCatalog`, `FindFilterSheet`, `TuiPoster`, `DetailScreen`):** Added searchable `[ EXPAND ▾ ]` grouped genre/tag catalog (`GENRES`, `THEMES`, `DEMOGRAPHICS`, `SETTING`, `TECHNICAL`, `MATURE (18+)`) with tri-state include/exclude chips, strict `showAdult == false` filtering across all 4 sources, and `BLUR EXPLICIT POSTERS` (default ON) with full frosted veil fallback on Android API 24–30.
- **Settings Layout, Sheet & Concurrency Fixes (`TuiComponents`, `TuiSheets`, `SystemSettingsTab`, `DetailViewModel`):** Replaced wrapping toggles with non-wrapping `TuiToggleRow` switches and uniform `TuiSegmented` rows, fixed `SETTINGS_SECTIONS` index mapping & scroll-spy highlighting, aligned cache/session metrics via `TuiKVTable`, made `SourceSwitcherSheet` scrollable for 4 providers, and prevented concurrent `DetailSection` loads (`STATS` + `THEMES` / `RELATIONS` + `PICTURES`) from overwriting each other. See [`FIX_AUDIT.md`](./FIX_AUDIT.md).

---

## [1.0.4] — 2026-12-11 `[ARCHIVED]`
**Artifact:** `apk/ANI_LS-v1.0.4-stable.apk` (`versionCode: 5`, `21M`, SHA-256: `47df13855683ce68bc8ce186c5fac2bcd43855a493b0a67e7ec3b06384e441b3`)

### Fixed & Hardened
- **Startup Font Loading Crash (`Type.kt`):** Removed `FontVariation.Settings` calls from static `.ttf` font resources (`doto.ttf`, `pixelify_sans.ttf`) and aligned display weights to `FontWeight.Normal`, fixing cold-launch crashes on Android devices where variable font builders reject static TTF files.
- **Duplicate LazyList Key Crash Prevention (`HomeViewModel`, `FindViewModel`, `HomeScreen`, `FindScreen`, `ListScreen`):** Enforced `.distinctBy { it.uid }` across Home feeds, Watchlist cards, Find browse/search results, and List rows so upstream duplicate IDs can never throw `IllegalArgumentException` on first render.
- **Launch Concurrency & Safety Hardening (`HomeScreen`, `HomeViewModel`, `AppViewModel`, `Theme`, `AniLsApplication`, `TuiCommandBar`):** Staggered background Home category fetches via `Semaphore(2)` after Wave 1 finishes loading, wrapped boot source probes and window inset styling in safe error guards, hardened Coil disk cache initialization, and wrapped `BasicTextField` decoration boxes cleanly.
- **Regression Coverage:** Added Robolectric + Compose UI tests verifying all 13 bundled fonts, theme/font combinations, duplicate-`uid` resilience, and full `MainActivity` boot + onboarding flow.

---

## [1.0.3] — 2026-12-10 `[ARCHIVED]`
**Artifact:** `apk/ANI_LS-v1.0.3-stable.apk` (`versionCode: 4`, `21M`, SHA-256: `dc9c4bc3ea874f8b5e6144cadc630048f5b01e81eef18c965db2a6ecdc0297d8`)

### Added, Refined & Verified
- **8 Terminal Palettes & WCAG 2.1 AA Contrast:** Expanded palettes from 3 to 8 (`PAPER`, `INK`, `BLUEPRINT`, `PHOSPHOR`, `AMBER`, `SLATE`, `SAKURA`, `CONCRETE` + `SYSTEM`), added semantic selected/inverted tokens (`selBg`, `selFg`, `selSub`, `accentText`, `onAccent`) and bordered theme swatches, and enforced automated WCAG 2.1 AA (`>= 4.5:1`) contrast tests across every theme.
- **Personal Operator Home Dashboard:** Added first-run operator onboarding, 8×8 procedural + 12 preset pixel avatars, `Doto Black` + 5 selectable display name fonts (`Pixelify Sans`, `Tiny5`, `Silkscreen`, `Jersey 10`, `Sixtyfour`), `RankSystem` LV/XP telemetry, tappable 2×3 library tiles, 7-day episode sparkline + streak strip, deduped Airing Today (`NOW` split + `[ + LIST ]`), and 15 configurable/collapsible Home sections.
- **Tri-State Search & Discovery (`FND`):** Added full source genre/tag catalog (`[ MORE ▾ ]`), tri-state `include / exclude (−) / clear` filters, year range & 0.5-step min score, saved filter presets (up to 10), debounced live result-count preview (`[ APPLY (N) ]`), 2/3-column grid toggle, and dismissible active filter chips.
- **Detail, List, Calendar, Stats & CLI (`>_`):** Unified global top-bar source health indicator (`AL● MAL◐ KT○`), sticky 5-tab Detail screen (`OVERVIEW | EPISODES | CAST | STATS | RELATED`) with cross-source switcher & `[ ≤ MARK ]` episodes, List auto-scrolling tabs + `PLAN → WATCHING` promotion on `+1` + sortable sticky table, Calendar synced with header source, interactive drill-down Stats sheets + 7×12 square heatmap, and IME-docked `>_` terminal with scrollable log + 20-command history.
- **Safety & Hygiene:** Defaulted `SHOW ADULT CONTENT (18+)` to OFF with confirmation gate and DataStore migration for legacy installs; replaced raw emojis with crisp Canvas pixel icons (`PixelIcons.kt`) and standardized `TuiFormatters`. See [`UI_AUDIT.md`](./UI_AUDIT.md).

---

## [1.0.2] — 2026-12-09 `[ARCHIVED]`
**Artifact:** `apk/ANI_LS-v1.0.2-stable.apk` (`versionCode: 3`, `20M`, SHA-256: `0e5cb8c8f4e7fac84508c7aaf942bbadbefd9b6dd9561954f8c31771a91cfb28`)

### Optimized, Hardened & Added
- **Networking & Resilience (`NetworkClient`, `NetworkMonitor`, Providers):** Added per-provider token buckets + `USER`/`BACKGROUND` priority queuing (`AL <= 30/min`, `JIKAN >= 400ms`, `KITSU <= 5/s`), reactive `ConnectivityManager` offline fast-fail, in-flight request deduplication, jittered exponential retries (`600ms/1500ms/3500ms`), and 3-failure -> 60s cooldown + half-open circuit breakers.
- **Minimal Payloads & Lazy Loading (~65–88% Data Reduction):** Split list queries (`LIST_CARD_FIELDS` on AniList, sparse `fields[anime]` on Kitsu) from Detail Core + lazy sections (`Characters`, `Relations & Recs`, `Episodes`, `Pictures`, and explicit `[ COMPARE SOURCES ]`), staggered Home waves, enforced min-2-char search with sequence guard, and implemented TTL matrix (`5m` search .. `7d` genres) with `v2:` schema keys and 150-row Room LRU pruning.
- **Width-Aware Images & Data Saver:** Replaced `.best` card loading with `AnimePoster.selectForWidth(...)`, capped Coil decode concurrency (`6 max / 4 per host`) + `RGB_565` + configurable LRU disk cache (**50 / 120 / 250 / 500 MB**, default **120 MB**), added full-screen HD poster viewer, plus **Data Saver (`AUTO | ON | OFF`)**, **HD Posters (`WIFI ONLY | ALWAYS | NEVER`)**, and **Tap-to-Load** gallery controls.
- **Crash-Proofing, Battery & `SYS > DEBUG` Lab:** Added uncaught exception breadcrumbs (`PREV CRASH`), safe per-item JSON parsers, `TuiSafeErrorCard` recovery panels, `Lifecycle.State.STARTED` countdown tickers, `300ms` coalesced episode writes, and a new `SYS > DEBUG` tab with 100-entry HTTP ring buffer, byte/provider telemetry, and `MOCK_FAIL` (`429 | 500 | MALFORMED`) toggles. See [`OPTIMIZATION_AUDIT.md`](./OPTIMIZATION_AUDIT.md).

---

## [1.0.1] — 2026-12-09 `[ARCHIVED]`
**Artifact:** `apk/ANI_LS-v1.0.1-stable.apk` (`versionCode: 2`, `20M`, SHA-256: `41d660ef412a9f39575a2bfb3b3f3f6087700934d5067b02b3b2b5c53e898972`)

### Fixed & Optimized
- **Multi-Server Reliability (`[AL]` AniList, `[MAL]` Jikan, `[KT]` Kitsu):** Added a 45-second per-source circuit breaker with live health badges & instant re-ping (`SourceSwitcherSheet` & `SYS`), fixed GraphQL error parsing on AniList, eliminated mutex blocking in `JikanProvider` throttling & parallelized detail fetches, and fixed Kitsu genre slug normalization (`slice-of-life`, `science-fiction`), adult/score filtering, and lightweight sideloading (`<0.5s` details).
- **Search & Source Synchronization:** Fixed debounce self-cancellation on query updates, added IME keyboard `Search` action + `[GO]` button + summary/reset strip, preserved native relevance ranking for trending search queries, synced active source changes across `HOM`/`FND`/`CAL`, and fixed infinite scroll triggers.
- **Performance & Caching:** Added deterministic filter cache keys, bounded L1 `LruCache` over Room L2 storage, fast 3.5s/4.5s probe client, shared OkHttp `ConnectionPool` across API calls & Coil poster caching, and `Dispatchers.Default` JSON parsing.

---

## [1.0.0] — 2026-12-09 `[ARCHIVED]`
**Artifact:** `apk/ANI_LS-v1.0.0-stable.apk` (`versionCode: 1`)

### Added
- **Terminal-UI Design System:**
  - Three switchable palettes: `PAPER` (warm beige + burnt vermilion), `INK` (deep ink black + warm bone), and `BLUEPRINT` (architectural navy-on-ivory), plus `SYSTEM (AUTO)`.
  - 24dp graph-paper grid canvas, toggleable procedural film grain, optional CRT scanlines, corner brackets (`┌ ┐ └ ┘`), dotted rules, and segmented block progress bars (`▮▮▮▮▮▯▯▯`).
  - Bundled dot-matrix & monospace typography: **Doto** (display), **DotGothic16** (Japanese native titles), and 7 switchable `[OFL]` fonts (**Geist Mono**, **JetBrains Mono**, **Fragment Mono**, **IBM Plex Mono**, **Space Mono**, **Martian Mono**, **Silkscreen**).
  - Poster treatments: `COLOR` (10% halftone dot overlay) and `MONO DITHER` (desaturated high-contrast dither matrix), plus block-spinner loading and `[ NO IMG ]` ASCII fallback.
- **3 Live Data Sources + Fallback Chain:**
  - **AniList GraphQL API** (trending, seasonal, top/popular, full detail, airing schedules, genres, `429 Retry-After` handling).
  - **Jikan v4 REST / MyAnimeList** (390ms throttled request queue, retries, full details, episodes, pictures, schedules).
  - **Kitsu JSON:API** (sideloaded `included` resolution, MAL ID cross-mapping, streaming links).
  - Per-screen `[AL] [MAL] [KT]` source switcher and cross-source score comparison on Detail screens.
- **Core Screens & Navigation:**
  - **Boot Splash:** Parallel live source health probes (`[OK]` / `[FAIL]`) with segmented boot bar and tap-to-skip.
  - **`HOM` (Home):** Live Doto weekday header, Continue Watching with inline `+1 EP` & undo toast, Airing Today countdowns, Trending, This Season, Top Rated, Most Popular, and Library Stats strip.
  - **`FND` (Find):** Debounced live search (`400ms`), recent searches history, multi-facet Filter bottom sheet (format, status, season, year, genres, sort, min score), `GRID | LIST | TABLE` views, infinite scroll.
  - **`LST` (My List):** Status tabs with counts, local filter/sort, swipe gestures (`+1 EP` / status sheet), completion prompt, offline snapshot rendering, SAF JSON/MAL-XML export & JSON import.
  - **`CAL` (Calendar):** Weekly `MON–SUN` airing timeline in local device timezone with `ALL | MY LIST` filter and `WATCHING` pinning.
  - **`Detail`:** Hero banner, bracketed poster, cross-source scores, next-episode reminder (`AlarmManager` notification or `.ics` export), synopsis, episode checklist, characters & VAs, relations, recommendations, and editable `MY ENTRY` panel.
  - **`SYS` (Stats, Settings, About):** Equalizer-style score distribution histogram, genre breakdown, 12-week activity heatmap (`░▒▓█`), theme/font/FX settings, developer profile, and MIT license credits.
  - **`>_` Command Bar:** Autocomplete terminal prompt supporting `search`, `src`, `theme`, `font`, `list`, `random`, `export`, `import`, and `help`.
- **On-Device Persistence & Open Source:**
  - Offline-first storage via **Room SQLite**, **Jetpack DataStore**, and **Coil** 64MB disk poster cache.
  - Added MIT `LICENSE`, Developer Profile, and Robolectric unit test suite.
