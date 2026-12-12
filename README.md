<div align="center">

<img src="./assets/banner-tui.svg" alt="ANI_LS Terminal UI Banner" width="100%" />

<br/><br/>

# `ANI_LS`

**An offline-first, terminal-UI anime tracker and discovery instrument for Android.**

<!-- RELEASE & STACK BADGES -->
<p>
  <a href="https://github.com/krishkumarcodes/ANI_LS/releases/latest">
    <img src="https://img.shields.io/github/v/release/krishkumarcodes/ANI_LS?label=STABLE%20RELEASE&color=C63D14&labelColor=0E0E0C&style=for-the-badge" alt="Latest Release" />
  </a>
  <a href="https://github.com/krishkumarcodes/ANI_LS/releases/download/v1.0.6/ANI_LS-v1.0.6-stable.apk">
    <img src="https://img.shields.io/badge/DOWNLOAD-APK%20v1.0.6-25592E?style=for-the-badge&logo=android&logoColor=white&labelColor=0E0E0C" alt="Download APK v1.0.6" />
  </a>
  <a href="./LICENSE">
    <img src="https://img.shields.io/github/license/krishkumarcodes/ANI_LS?label=LICENSE&color=1A1A17&labelColor=E4E0D3&style=for-the-badge" alt="MIT License" />
  </a>
</p>

<p>
  <a href="https://github.com/krishkumarcodes/ANI_LS/stargazers">
    <img src="https://img.shields.io/github/stars/krishkumarcodes/ANI_LS?style=flat-square&logo=github&color=C63D14&labelColor=0E0E0C" alt="GitHub Stars" />
  </a>
  <a href="https://github.com/krishkumarcodes/ANI_LS/forks">
    <img src="https://img.shields.io/github/forks/krishkumarcodes/ANI_LS?style=flat-square&logo=git&color=1B1F4B&labelColor=0E0E0C" alt="GitHub Forks" />
  </a>
  <a href="https://github.com/krishkumarcodes/ANI_LS/releases">
    <img src="https://img.shields.io/github/downloads/krishkumarcodes/ANI_LS/total?style=flat-square&color=25592E&labelColor=0E0E0C&label=APK%20Downloads" alt="APK Downloads" />
  </a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-1A1A17?style=flat-square&logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Compose%20M3-1B1F4B?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin & Jetpack Compose" />
</p>

<p>
  <a href="#-download-stable-apk">Download APK</a> •
  <a href="#-palettes--typography">8 Palettes</a> •
  <a href="#-whats-inside">Features</a> •
  <a href="#-multi-source-engine">Multi-Source Engine</a> •
  <a href="#-automated-apk-archive">Releases</a> •
  <a href="#-maintainer">Maintainer</a>
</p>

</div>

---

## Why I built this

Most anime tracking apps feel like ad-heavy feeds wrapped around a single fragile API. I wanted something fast, quiet, and local-first—an instrument that looks like a dot-matrix notebook / Unix terminal, keeps your entire library on-device with zero login walls, and stays fast even on sketchy mobile connections.

`ANI_LS` talks to **AniList**, **MyAnimeList (via Jikan v4)**, **Kitsu**, and **Shikimori** behind a unified token-bucket + circuit-breaker layer (with **AnimeThemes** OP/ED and **trace.moe** screenshot search), renders crisp 8×8 pixel icons instead of mismatched emojis, and lets posters carry the only color on screen.

---

## ⬇ Download Stable APK

> **Zero-Delete APK Archive:** Every build lives in [`./apk/`](./apk/) (`ANI_LS-v<version>-stable.apk`) and on [GitHub Releases](https://github.com/krishkumarcodes/ANI_LS/releases). Older APKs are never removed, and the newest tag is always flagged **`STABLE`**.

<div align="center">

<table>
  <tr>
    <td align="center" width="320">
      <br/>
      <strong>LATEST STABLE BUILD</strong><br/>
      <code>v1.0.6</code> · Android 7.0+ (API 24–36)<br/><br/>
      <a href="https://github.com/krishkumarcodes/ANI_LS/releases/download/v1.0.6/ANI_LS-v1.0.6-stable.apk">
        <img src="https://img.shields.io/badge/%E2%AC%87%20%20GET%20STABLE%20APK-v1.0.6%20(21%20MB)-C63D14?style=for-the-badge&labelColor=0E0E0C" alt="Download Stable APK v1.0.6" />
      </a><br/><br/>
      <a href="./apk/ANI_LS-v1.0.6-stable.apk">Repo APK (<code>apk/ANI_LS-v1.0.6-stable.apk</code>)</a><br/>
      <a href="./CHANGELOG.md">Changelog</a> · <a href="./FIX_AUDIT.md">Fix Audit</a> · <a href="./UI_AUDIT.md">UI Audit</a> · <a href="./OPTIMIZATION_AUDIT.md">Perf Audit</a>
      <br/><br/>
    </td>
    <td width="480">
      <strong>VERSION HISTORY (<code>apk/</code>)</strong><br/><br/>
      <table>
        <thead>
          <tr>
            <th>Version</th>
            <th>Status</th>
            <th>Artifact</th>
            <th>Highlight</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <td><code>v1.0.6</code></td>
            <td><strong><code>STABLE</code></strong></td>
            <td><a href="./apk/ANI_LS-v1.0.6-stable.apk"><code>ANI_LS-v1.0.6-stable.apk</code></a></td>
            <td><a href="./CHANGELOG.md">Home Sections, Search Speed &amp; 429/Timeout Failover Fixes</a></td>
          </tr>
          <tr>
            <td><code>v1.0.5</code></td>
            <td><code>ARCHIVED</code></td>
            <td><a href="./apk/ANI_LS-v1.0.5-stable.apk"><code>ANI_LS-v1.0.5-stable.apk</code></a></td>
            <td><a href="./CHANGELOG.md">4th Source (Shikimori), Self-Test/Recover, 18+ Blur &amp; Catalog</a></td>
          </tr>
          <tr>
            <td><code>v1.0.4</code></td>
            <td><code>ARCHIVED</code></td>
            <td><a href="./apk/ANI_LS-v1.0.4-stable.apk"><code>ANI_LS-v1.0.4-stable.apk</code></a></td>
            <td><a href="./CHANGELOG.md">Startup Crash Fix, Font Hardening &amp; Key Dedupe</a></td>
          </tr>
          <tr>
            <td><code>v1.0.3</code></td>
            <td><code>ARCHIVED</code></td>
            <td><a href="./apk/ANI_LS-v1.0.3-stable.apk"><code>ANI_LS-v1.0.3-stable.apk</code></a></td>
            <td><a href="./CHANGELOG.md">8 Palettes, Operator Hero, Tri-State Find, Stats Drill-Down</a></td>
          </tr>
          <tr>
            <td><code>v1.0.2</code></td>
            <td><code>ARCHIVED</code></td>
            <td><a href="./apk/ANI_LS-v1.0.2-stable.apk"><code>ANI_LS-v1.0.2-stable.apk</code></a></td>
            <td><a href="./CHANGELOG.md">Token Buckets, Data Saver, Lazy Payloads, Debug Lab</a></td>
          </tr>
          <tr>
            <td><code>v1.0.1</code></td>
            <td><code>ARCHIVED</code></td>
            <td><a href="./apk/ANI_LS-v1.0.1-stable.apk"><code>ANI_LS-v1.0.1-stable.apk</code></a></td>
            <td><a href="./CHANGELOG.md">Multi-Server Circuit Breaker &amp; Search Fixes</a></td>
          </tr>
          <tr>
            <td><code>v1.0.0</code></td>
            <td><code>ARCHIVED</code></td>
            <td><a href="./apk/ANI_LS-v1.0.0-stable.apk"><code>ANI_LS-v1.0.0-stable.apk</code></a></td>
            <td><a href="./CHANGELOG.md">Initial TUI Release</a></td>
          </tr>
        </tbody>
      </table>
    </td>
  </tr>
</table>

</div>

---

## 🎨 Palettes & Typography

Every palette in `v1.0.6` ships with verified **WCAG 2.1 AA (`>= 4.5:1`)** text & inverted selection contrast tokens (`selBg` / `selFg` / `selSub` / `accentText`), enforced automatically by unit tests.

<div align="center">
  <img src="./assets/themes-preview.svg" alt="ANI_LS 8 Themes Preview" width="100%" />
</div>

<br/>

<table>
  <tr>
    <td width="33%" valign="top">
      <strong>◈ 8 Palettes + SYSTEM (AUTO)</strong><br/>
      <code>PAPER</code> · <code>INK</code> · <code>BLUEPRINT</code> · <code>PHOSPHOR</code> · <code>AMBER</code> · <code>SLATE</code> · <code>SAKURA</code> · <code>CONCRETE</code>, plus adaptive day/night switching.
    </td>
    <td width="33%" valign="top">
      <strong>◈ 13 Bundled OFL Fonts</strong><br/>
      6 display name fonts (<code>Doto Black</code>, <code>Pixelify Sans</code>, <code>Tiny5</code>, <code>Silkscreen</code>, <code>Jersey 10</code>, <code>Sixtyfour</code>), <code>DotGothic16</code> native titles, and 7 switchable monospace body fonts.
    </td>
    <td width="33%" valign="top">
      <strong>◈ Tactile Surface &amp; Pixel Icons</strong><br/>
      24dp graph-paper canvas, film grain (pauses in Data Saver &amp; reduced motion), CRT scanlines, halftone / <code>MONO DITHER</code> posters, segmented <code>▮▮▮▯</code> bars, and custom Canvas 8×8 pixel icons.
    </td>
  </tr>
</table>

---

## 🧩 What's Inside

<table>
  <tr>
    <td width="50%" valign="top">
      <h3><code>HOM</code> // Operator Dashboard</h3>
      <ul>
        <li>Framed hero card with 8×8 procedural/preset pixel avatar, selectable name font &amp; blinking cursor, and <code>LV // XP</code> progress bar</li>
        <li>Tappable 2×3 overview stats, today's watched counter, 7-day sparkline &amp; streak</li>
        <li><strong>Continue Watching</strong> with 300ms-coalesced <code>+1 EP</code> &amp; undo toast</li>
        <li><strong>Airing Today</strong> deduped feed split into <code>AIRED</code> / <code>NOW</code> / upcoming + 15 reorderable/collapsible Home sections</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3><code>FND</code> // Tri-State Discovery</h3>
      <ul>
        <li>Live debounced search (<code>&gt; search anime_</code>) + zero-permission <strong><code>[ SCREENSHOT ]</code></strong> frame lookup via <strong>trace.moe</strong></li>
        <li>Expandable, searchable full-source genre/tag catalog (<code>[ EXPAND ▾ ]</code>) with tri-state filters (<code>include</code> → <code>exclude (−)</code> → <code>clear</code>)</li>
        <li>Strict <code>18+</code> gating (OFF by default) + tap-to-reveal explicit poster blur veil across Android 7.0+</li>
        <li>Year range picker, 0.5-step min score bar, up to 10 saved filter presets &amp; <code>GRID | LIST | TABLE</code> views</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3><code>LST</code> // Offline Library</h3>
      <ul>
        <li>Auto-scrolling tabs (<code>ALL | WATCH | DONE | HOLD | DROP | PLAN | ♥ FAVS</code>) with gradient edges</li>
        <li>Swipe-left for <code>+1 EP</code> (auto-promotes <code>PLAN → WATCHING</code>); swipe-right for status &amp; quick 1–10 score</li>
        <li>Pinned offline metadata + configurable Coil LRU poster cache (<strong>50–500 MB</strong>)</li>
        <li>Zero-permission SAF export/import (<strong>JSON</strong> &amp; <strong>MAL XML</strong>)</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3><code>CAL</code> // Local Airing Schedule</h3>
      <ul>
        <li>Synced directly to the global top-bar source health indicator (<code>AL● MAL◐ KT○ SH●</code>)</li>
        <li><code>MON–SUN</code> day strip with per-day episode counts &amp; <code>[ TODAY ]</code> jump</li>
        <li>Grouped cleanly into <code>AIRED</code> / <code>NOW</code> / <code>UPCOMING</code> with <code>MY LIST</code> filtering</li>
        <li>Quick <code>[ + LIST ]</code> / <code>✓ IN LIST</code> toggle directly from any slot</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3><code>DTL</code> // Sticky 5-Tab Detail</h3>
      <ul>
        <li>Tappable <code>SRC: XX ▾</code> cross-source switcher + sticky action bar</li>
        <li>Sticky tabs: <code>OVERVIEW | EPISODES | CAST | STATS | RELATED</code></li>
        <li>Spoiler-toggle tags, clickable studio search, lazy <strong>AnimeThemes</strong> OP/ED tracks, score/status histograms, and <code>[ ≤ MARK ]</code> batch check</li>
        <li>On-demand <strong><code>[ COMPARE SOURCES ]</code></strong> across AniList, MAL, Kitsu &amp; Shikimori</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3><code>SYS</code> + <code>DEBUG</code> + <code>&gt;_</code> // Telemetry &amp; CLI</h3>
      <ul>
        <li>Tap any chart, status bar, decade, studio, or 7×12 square heatmap cell to drill down</li>
        <li><strong>Data Saver</strong> (<code>AUTO | ON | OFF</code>), <strong>HD Posters</strong>, per-provider toggles/URL overrides &amp; typed <code>RESET</code> / 18+ safety gates</li>
        <li><strong><code>SYS &gt; DEBUG</code></strong>: live HTTP ring buffer, <code>[ RUN SELF-TEST ]</code>, <code>[ COPY REPORT ]</code>, <code>[ RECOVER ]</code> &amp; failure injector</li>
        <li>Keyboard-docked <strong><code>&gt;_</code> Terminal</strong> with autocomplete, scrollable output &amp; 20-command history</li>
      </ul>
    </td>
  </tr>
</table>

---

## 🌐 Multi-Source Engine

Zero API keys, zero accounts, zero tracking. Every screen runs on top of `AnimeRepository` with per-provider rate limiters, request deduplication, L1/Room L2 caching, self-healing failover, and a central `ProviderRegistry`:

```text
  UI / ViewModels ──▶ AnimeRepository (v4 TTL Cache + Advisory Breaker + Auto-Failover)
                             │
                             ▼
     NetworkClient (Token Buckets + USER/BG Priority + In-Flight Dedupe)
         ┌───────────────────┼───────────────────┬───────────────────┐
         ▼                   ▼                   ▼                   ▼
  AniListProvider      JikanProvider       KitsuProvider     ShikimoriProvider
   (<= 30 req/min)    (>= 400ms / 3rps)   (<= 5 req/sec)     (<= 5rps / 90rpm)
                                                 │
                             ┌───────────────────┴───────────────────┐
                             ▼                                       ▼
                    AnimeThemesProvider                      TraceMoeProvider
                      (OP/ED Metadata)                     (Screenshot Lookup)
```

| Provider | Protocol | Rate Limit &amp; Payload Notes |
| :--- | :--- | :--- |
| **AniList** `[AL]` | GraphQL (`graphql.anilist.co`) | `<= 30/min` token bucket, `Retry-After` jitter backoff, minimal `LIST_CARD_FIELDS` |
| **Jikan / MAL** `[MAL]` | REST v4 (`api.jikan.moe/v4`) | `>= 400ms` spacing, lazy Detail sub-calls (episodes, pictures, themes), lenient item parser |
| **Kitsu** `[KT]` | JSON:API (`kitsu.io/api/edge`) | `<= 5/s` bucket, sparse `fields[anime]`, hyphenated slug normalization &amp; MAL ID mapping |
| **Shikimori** `[SH]` | REST v1 (`shikimori.io/api`) | `<= 5/s` &amp; `<= 90/min`, MAL-linked IDs, calendar/roles/genres, `censored` 18+ gating |
| **AnimeThemes** | REST (`api.animethemes.moe`) | 7-day cached OP/ED enrichment with safe `[ OPEN ↗ ]` browser links |
| **trace.moe** | Multipart REST (`api.trace.moe`) | Optional `FND` screenshot search via zero-permission Android Photo Picker |

---

## 🤖 Automated `apk/` Archive

All compiled APKs stay archived in [`./apk/`](./apk/) alongside [`CHANGELOG.md`](./CHANGELOG.md):

```bash
# Run unit, Robolectric, and automated WCAG 2.1 contrast tests
./gradlew :app:testDebugUnitTest

# Build and archive apk/ANI_LS-v<versionName>-stable.apk without deleting older builds
./gradlew :app:archiveStableApk
```

Or use `./scripts/release.sh <version> "<summary>"` to bump `versionCode`/`versionName`, verify tests, compute SHA-256, and prepend the new release entry automatically.

<details>
<summary><strong>📦 Stack &amp; Dependencies</strong></summary>

| Layer | Libraries |
| :--- | :--- |
| **UI &amp; Navigation** | Jetpack Compose M3 (BOM `2024.09.00`), Navigation Compose (`2.8.9`) |
| **Local Storage** | Room SQLite (`2.7.0`, KSP), Preferences DataStore (`1.1.7`) |
| **Network &amp; JSON** | OkHttp (`4.10.0`), Retrofit (`2.12.0`), Moshi (`1.15.2`) |
| **Images &amp; Tests** | Coil Compose (`2.7.0`), JUnit (`4.13.2`), Robolectric (`4.16.1`), Coroutines Test (`1.10.2`) |

</details>

---

## 👨‍💻 Maintainer

<div align="center">

<table>
  <tr>
    <td colspan="2" align="left">
      <code>┌─ MAINTAINER // OPEN SOURCE ──────────────────────────────────────────────┐</code><br/>
      <code>│ operator@krishkumarcodes :: ~/workspace/ANI_LS &gt; cat ./profile.sys         │</code>
    </td>
  </tr>
  <tr>
    <td width="136" align="center" valign="middle">
      <br/>
      <a href="https://github.com/krishkumarcodes">
        <img src="./assets/maintainer-avatar.svg" width="96" height="96" alt="Pixel Identicon Avatar" />
      </a>
      <br/><br/>
      <code>ID: #2026</code><br/>
      <code>[ ACTIVE ]</code>
      <br/><br/>
    </td>
    <td width="644" valign="top">
      <br/>
      <code>HEY, @KRISHKUMARCODES_</code><br/>
      <sub><code>LV 99 // INDIE BUILDER · NATIVE KOTLIN &amp; TERMINAL INTERFACES</code></sub>
      <br/><br/>
      <table>
        <tr>
          <td><code>HANDLE</code></td>
          <td><a href="https://github.com/krishkumarcodes"><code>@krishkumarcodes</code></a></td>
        </tr>
        <tr>
          <td><code>CONTACT</code></td>
          <td><a href="mailto:krishkumarcodes@gmail.com"><code>krishkumarcodes@gmail.com</code></a></td>
        </tr>
        <tr>
          <td><code>STACK</code></td>
          <td><code>Kotlin · Jetpack Compose M3 · Room · OkHttp · Multi-Source REST/GraphQL</code></td>
        </tr>
        <tr>
          <td><code>ETHOS</code></td>
          <td><code>Offline-first storage, clean telemetry, zero bloat, zero dark patterns</code></td>
        </tr>
      </table>
      <br/>
      <p>
        <a href="https://github.com/krishkumarcodes/ANI_LS/stargazers">
          <img src="https://img.shields.io/badge/%E2%98%85%20STAR%20REPO-ANI__LS-C63D14?style=for-the-badge&labelColor=0E0E0C" alt="Star ANI_LS" />
        </a>
        <a href="https://github.com/krishkumarcodes">
          <img src="https://img.shields.io/badge/%5B%20GITHUB%20%5D-%40krishkumarcodes-1A1A17?style=for-the-badge&labelColor=0E0E0C" alt="GitHub" />
        </a>
        <a href="https://github.com/krishkumarcodes/ANI_LS/issues/new">
          <img src="https://img.shields.io/badge/%5B%20REPORT%20BUG%20%5D-ISSUES-1B1F4B?style=for-the-badge&labelColor=0E0E0C" alt="Issues" />
        </a>
      </p>
    </td>
  </tr>
</table>

</div>

---

## 📄 License & Disclaimer

- Open-source under the **[MIT License](./LICENSE)** © 2026 **`@krishkumarcodes`**.
- Anime metadata, posters, themes, and airing schedules are sourced directly from **AniList**, **MyAnimeList (via Jikan)**, **Kitsu**, **Shikimori**, **AnimeThemes**, and **trace.moe**. `ANI_LS` is an independent client and is not affiliated with any upstream provider.
