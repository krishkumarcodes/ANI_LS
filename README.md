<div align="center">

<img src="./assets/logo.svg" alt="ANI_LS Logo" width="96" height="96" />

# `ANI_LS`

**A Terminal-UI Anime List & Discovery Instrument for Android**

[![Latest Stable Release](https://img.shields.io/badge/RELEASE-v1.0.0%20STABLE-D2461C?style=for-the-badge&labelColor=0E0E0C)](https://github.com/krishkumarcodes/ANI_LS/releases/latest)
[![Download APK](https://img.shields.io/badge/DOWNLOAD-ANI__LS--v1.0.0--stable.apk-2F6B3A?style=for-the-badge&logo=android&logoColor=white&labelColor=0E0E0C)](https://github.com/krishkumarcodes/ANI_LS/releases/download/v1.0.0/ANI_LS-v1.0.0-stable.apk)
[![License: MIT](https://img.shields.io/badge/LICENSE-MIT-1A1A17?style=for-the-badge&labelColor=E4E0D3)](./LICENSE)

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-1B1F4B?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-1B1F4B?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Min SDK](https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-1A1A17?style=flat-square)](https://developer.android.com)
[![Sources](https://img.shields.io/badge/APIs-AniList%20%7C%20Jikan%20%7C%20Kitsu-D2461C?style=flat-square)](#-multi-source-architecture)

</div>

---

```text
┌──────────────────────────────────────────────────────────────────────┐
│ > ANI_LS v1.0.0 [STABLE] :: TERMINAL ANIME INDEX                     │
│ > SOURCES   : ANILIST [OK] · JIKAN/MAL [OK] · KITSU [OK]             │
│ > STORAGE   : 100% ON-DEVICE (ROOM SQLITE + DATASTORE + DISK CACHE)  │
│ > TELEMETRY : ZERO · NO LOGIN · NO BACKEND · MIT OPEN SOURCE         │
└──────────────────────────────────────────────────────────────────────┘
```

**ANI_LS** (pronounced *"ani-ls"*, like listing your anime in a Unix shell) is a calm, precision-crafted native Android anime tracker and discovery app built in **Kotlin & Jetpack Compose**. Instead of neon hacker clichés or cluttered cards, it treats anime tracking like a designed tactile instrument—monospace typography, 24dp graph-paper grids, segmented progress bars, and rich color reserved exclusively for anime posters and key state markers.

---

## 📦 Releases & Direct APK Downloads

> **Policy:** Every release build is compiled, versioned (`v1.0.0`, `v1.0.1`, ...), and preserved in both [GitHub Releases](https://github.com/krishkumarcodes/ANI_LS/releases) and the [`releases/`](./releases) directory. Older APKs are **never deleted**, and the newest release is always tagged **STABLE**.

<div align="center">

### [⬇ DOWNLOAD LATEST STABLE APK (`v1.0.0`)](https://github.com/krishkumarcodes/ANI_LS/releases/download/v1.0.0/ANI_LS-v1.0.0-stable.apk)

*Direct repo fallback:* [`releases/ANI_LS-v1.0.0-stable.apk`](./releases/ANI_LS-v1.0.0-stable.apk)

</div>

| Version | Status | APK Artifact | Changelog |
| :--- | :--- | :--- | :--- |
| **v1.0.0** | `STABLE` (Latest) | [`ANI_LS-v1.0.0-stable.apk`](https://github.com/krishkumarcodes/ANI_LS/releases/download/v1.0.0/ANI_LS-v1.0.0-stable.apk) · [`in-repo`](./releases/ANI_LS-v1.0.0-stable.apk) | Initial stable release — 3 live APIs, TUI engine, offline Room library, stats & command bar ([details](./CHANGELOG.md#100--2026-12-09-stable)) |

See [`CHANGELOG.md`](./CHANGELOG.md) for full release notes across versions.

---

## 🖥 Screens & Features

| Slot | Screen | Capabilities |
| :---: | :--- | :--- |
| **`HOM`** | **Home** | Live `Doto` weekday header, Continue Watching with inline `+1 EP` + undo toast, Airing Today countdowns, Trending, This Season, Top Rated, Most Popular, Library Stats strip, pull-to-refresh. |
| **`FND`** | **Find** | Debounced live search (`400ms`), recent searches history, Filter Sheet (Format, Status, Season, Year, Genres, Sort, Min Score), `GRID \| LIST \| TABLE` views, infinite scroll + `[ LOAD MORE ]`. |
| **`LST`** | **My List** | Status tabs (`ALL \| WATCH \| DONE \| HOLD \| DROP \| PLAN`) with counts, swipe-left `+1 EP` / swipe-right actions, completion prompt, 100% offline metadata snapshots, SAF JSON & MAL-XML export/import. |
| **`CAL`** | **Calendar** | Weekly `MON–SUN` airing timeline in device local timezone, week switcher, `ALL \| MY LIST` toggle, `WATCHING` items pinned to top. |
| **`SYS`** | **System** | **Stats** (days watched, score histogram, genre `SegBar`s, 12-week `░▒▓█` heatmap), **Settings** (themes, 7 fonts, poster FX, grain, scanlines, haptics, reset), **About** (developer profile, licenses). |
| **`DTL`** | **Detail** | Hero banner, bracketed poster, lazy cross-source scores (`AL` / `MAL` / `KT`), next-episode notification/`ics` reminder, episode checklist, characters & VAs, relations, recommendations, editable `MY ENTRY` panel. |
| **`>_`** | **Command Bar** | Collapsible terminal prompt with autocomplete: `search <text>`, `src al\|mal\|kt`, `theme paper\|ink\|blueprint`, `font <name>`, `list <status>`, `random`, `export`, `import`, `help`. |

---

## 🎨 Design System & Typography

### Switchable Themes
| Token | `PAPER` (Light) | `INK` (Dark) | `BLUEPRINT` (Drafting) |
| :--- | :--- | :--- | :--- |
| Background | `#D8D3C4` | `#0C0C0B` | `#ECEBE6` |
| Surface | `#E4E0D3` | `#151513` | `#F6F5F1` |
| Ink | `#1A1A17` | `#E7E4DA` | `#1B1F4B` |
| Accent | `#D2461C` | `#E8D9A8` | `#1B1F4B` / `#D2461C` |

### Bundled Typography (SIL OFL 1.1)
- **Display Headers & Numerals:** `Doto`
- **Native Japanese Titles:** `DotGothic16`
- **Switchable UI Mono Fonts:** `Geist Mono` *(default)*, `JetBrains Mono`, `Fragment Mono`, `IBM Plex Mono`, `Space Mono`, `Martian Mono`, `Silkscreen`

---

## 🌐 Multi-Source Architecture

All providers map into a single unified `Anime` domain model via `AnimeRepository`:
- **AniList** (`https://graphql.anilist.co`) — GraphQL queries, `429 Retry-After` handling, airing schedules, cover palette colors.
- **MyAnimeList via Jikan v4** (`https://api.jikan.moe/v4`) — 390ms `Mutex`-throttled queue, 5xx retries, MAL rankings, episode lists, pictures.
- **Kitsu** (`https://kitsu.io/api/edge`) — JSON:API sideloaded `included` mapping, streaming links, MAL ID lookup.
- **Resilience:** Automatic fallback chain + Room `api_cache` table (10 min list TTL, 60 min detail TTL) + Coil 64 MB disk cache for seamless offline browsing.

---

## 📦 Packages & Tech Stack

| Layer | Package / Library | Purpose |
| :--- | :--- | :--- |
| **UI** | `androidx.compose.material3`, `ui`, `navigation-compose` | Declarative Jetpack Compose UI, adaptive layouts, type-safe routes |
| **Media** | `io.coil-kt:coil-compose` (`2.7.0`) | Async poster loading + offline disk caching + halftone/dither FX |
| **Networking** | `com.squareup.okhttp3:okhttp` (`4.10.0`) | GraphQL & REST client with retry, backoff, and timeouts |
| **Database** | `androidx.room:room-runtime`, `room-ktx` (`2.7.0`) + KSP | Offline library, recent searches, activity heatmap, API cache |
| **Preferences** | `androidx.datastore:datastore-preferences` (`1.1.7`) | Persisted theme, font, source, FX, and view settings |
| **Testing** | `junit`, `robolectric` (`4.16.1`), `kotlinx-coroutines-test` | Local JVM unit & Room round-trip tests |

---

## 🛠 Build & Run Locally

```bash
# Clone repository
git clone https://github.com/krishkumarcodes/ANI_LS.git
cd ANI_LS

# Run unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Build APK
./gradlew :app:assembleDebug
```

---

## 👨‍💻 Developer

<table>
  <tr>
    <td width="92" align="center">
      <img src="https://avatars.githubusercontent.com/u/300054279?v=4" width="76" style="border-radius:6px" alt="Showden" />
    </td>
    <td>
      <strong>Showden</strong> (<code>@krishkumarcodes</code>)<br/>
      <em>B.Tech CSE | Frontend & Android Developer</em><br/><br/>
      <a href="https://github.com/krishkumarcodes">GitHub Profile</a> ·
      <a href="mailto:krishkumarcodes@gmail.com">krishkumarcodes@gmail.com</a> ·
      <a href="https://github.com/krishkumarcodes/ANI_LS/releases">Releases</a>
    </td>
  </tr>
</table>

---

## 📄 License & Attribution

- Licensed under the **[MIT License](./LICENSE)** © 2026 **Showden (`krishkumarcodes`)**.
- Data provided by **AniList**, **MyAnimeList (via Jikan)**, and **Kitsu**. `ANI_LS` is an independent, non-commercial open-source client and is not affiliated with any of these services.
