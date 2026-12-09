# CHANGELOG

All notable changes to **ANI_LS** are documented in this file.
Every release produces a preserved, versioned APK under [`releases/`](./releases) and on [GitHub Releases](https://github.com/krishkumarcodes/ANI_LS/releases), with the latest release always marked **STABLE**.

---

## [1.0.0] — 2026-12-09 `[STABLE]`
**Artifact:** `ANI_LS-v1.0.0-stable.apk` (`versionCode: 1`)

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
