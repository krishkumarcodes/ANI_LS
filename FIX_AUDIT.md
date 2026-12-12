# FIX_AUDIT — ANI_LS v1.0.6 (Round 4 Home Sections, Search Failover & Rate-Limit Audit)

> Systematic symptom -> root cause -> fix -> verification audit for the Android (Kotlin + Jetpack Compose + OkHttp + Coil + Room + DataStore) codebase.

---

## 0. Round 4 (`v1.0.6`) — Home Sections Stuck Empty & Search / Browse Stalls

### Root Causes Found in Codebase & Live Provider Probes

1. **AniList 30 req/min Burst Exhaustion & 429 Retry Stalls (`NetworkClient.kt`, `AnimeRepository.kt`)**
   - **Symptom:** Only `TRENDING NOW` rendered on Home; `THIS SEASON`, `TOP RATED`, `MOST POPULAR`, and Search hung for 20–40+ seconds or failed silently.
   - **Root Cause:** AniList enforces a strict `30 req/min` ceiling (`x-ratelimit-limit: 30`), while boot pings, Airing Schedule (up to 2 pages), Wave 2 feeds, and 8 lazy category sections in `HomeScreen` fired simultaneously. `ProviderRateLimiter` allowed `BACKGROUND` calls to consume the entire bucket and queued `USER` searches behind sleeping background slots; `executeWithRetry()` also slept up to `20s` per `429` before failing over.
   - **Fix:**
     - Reserved exclusive `USER` quota headroom inside `ProviderRateLimiter` (`AL`: 8 of 28, `MAL`: 10 of 56, `KT`: 20 of 220, `SH`: 12 of 80), doubled `BACKGROUND` spacing, prevented slot claiming while sleeping so `USER` requests preempt `BACKGROUND`, and added lock-free `cooldownUntilMs` tracking (`isRateLimited`, `clearRateLimitCooldown`).
     - Added `failFastOn429` propagation and tightened `okHttp` call timeouts (`11s` call / `5s` connect), caching 429 cooldowns (`5–45s`) and letting `AnimeRepository.orderedCandidates()` route immediately to healthy fallbacks (`Kitsu` / `Shikimori`) on the first attempt when fallback candidates remain.

2. **Dead Jikan Socket Timeout & Shikimori 301 Redirect Overhead (`ProviderRegistry.kt`, `JikanProvider.kt`, `ShikimoriProvider.kt`)**
   - **Symptom:** Fallback into Jikan or calling `getFilterCatalog()` stalled for up to `42s–168s` when `api.jikan.moe` timed out on connect; Shikimori requests incurred extra `301` redirect hops from `shikimori.one` -> `shikimori.io`.
   - **Root Cause:** `JikanProvider.getFilterCatalog()` ran 4 sequential calls with default retries without aborting on connect timeouts, and `ProviderRegistry.DEFAULT_SHIKIMORI_BASE` pointed to `https://shikimori.one/api`.
   - **Fix:** Updated `ProviderRegistry.DEFAULT_SHIKIMORI_BASE` (and origin fallback) to `https://shikimori.io/api`, propagated `maxRetries` & `failFastOn429` across all providers, and aborted `JikanProvider.getFilterCatalog()` immediately on `0 / 408 / 429`.

3. **Home Wave 2 All-or-Nothing Await & Early Skeleton Clearing (`HomeViewModel.kt`, `HomeScreen.kt`)**
   - **Symptom:** If any of `THIS SEASON`, `TOP RATED`, or `MOST POPULAR` timed out or hit `429`, Wave 2 stayed blank with no retry button and `state.loading = false` hid skeletons while feeds were still in flight; 8 lazy categories simultaneously contended via `Semaphore(2)`.
   - **Fix:** Detached Airing Schedule (`maxPages = 1` on Home) so it never delays `TRENDING NOW` or Wave 2; split Wave 2 into 3 staggered independent coroutines with per-section `Loading` / `Error` flags + `retryHomeSection(...)`; serialized lazy dynamic category loads (`Semaphore(1)` gated behind Wave 2); and added inline `[ RETRY ]` controls in `HomeScreen.kt`.

4. **Search Stomped by Browse, View-Mode Toggles & Live Catalog Blocking (`FindViewModel.kt`, `FindScreen.kt`, `KitsuProvider.kt`)**
   - **Symptom:** Typing or submitting a query stalled behind background catalog/browse requests, and toggling `GRID | LIST | TABLE` or `2C | 3C` triggered full API reloads because `defaultViewMode` and `gridColumns` lived inside `FindPrefsKey`.
   - **Fix:** Split display prefs (`defaultViewMode`, `findGridColumns`) out of `FindPrefsKey`, seeded `StaticFilterCatalog` immediately before async live catalog refresh, canceled `browseJob` whenever Search/Filters execute, made browse feeds emit incrementally with `filter.isEmpty` guards, and preserved explicit sort parameters alongside Kitsu `filter[text]`.

5. **Round 4 Verification (`v1.0.6`):**
   - `./gradlew :app:testDebugUnitTest`: **30 / 30 passed** (including new tests for 429 cooldown failover ordering, `HomeViewModel` Wave 2 state completion, and `FindViewModel` view-mode toggle preservation & static catalog seeding).
   - `./gradlew :app:archiveStableApk`: Archived `apk/ANI_LS-v1.0.6-stable.apk` (`versionCode: 7`, `versionName: "1.0.6"`, `21M`, SHA-256: `a811602d11e84229160e58248fdeaf072440ceebe93335ace5c069aa5de6265f`).

---

## 1. Priority 1 — Why Anime Lists & Posters Were Failing / Showing Zero Traffic (v1.0.5)

### Root Causes Found in Codebase

1. **Hard Fail-Closed Offline Gate (`NetworkMonitor.kt:41-43`, `NetworkClient.kt:245-248`, `AnimeRepository.kt`, `TuiPoster.kt:137`)**
   - **Symptom:** Header health dots stay hollow (`AL○ MAL○ KT○`), `DATA USED THIS SESSION: 0.00 MB`, lists stay empty/erroring, and image cache hovers around `1.0 MB`.
   - **Root Cause:** `NetworkMonitor.refresh()` requires both a non-null `activeNetwork` and `NET_CAPABILITY_INTERNET` before callbacks settle. On emulators, VPNs, Private DNS configurations, or cold app launches prior to callback delivery, `NetworkMonitor.status.value.isOnline` reads `false`. Both `NetworkClient.executeWithRetry()` (fail-fast `TerminalApiException(0, "ERR NET // OFFLINE // NO NETWORK")` before opening a socket) and `TuiPosterImage` (`.networkCachePolicy(CachePolicy.READ_ONLY)`) fail closed instead of trying the socket.
   - **Fix:**
     - Make `NetworkMonitor.status` strictly an **advisory hint**; add `NetworkMonitor.reprobe(context)` triggered on user actions/recovery/self-test.
     - Remove the hard pre-request `if (!NetworkMonitor.status.value.isOnline) throw` block in `NetworkClient.executeWithRetry()` and the `if (!NetworkMonitor.status.value.isOnline)` short-circuits in `AnimeRepository` (`browse`, `getSeasonal`, `getDetailCore`, `getWeeklySchedule`, `getFilterCatalog`, `getCrossSourceScores`, `resolveCrossSourceTarget`, `loadDetailSection`). Only fall back to stale cache or surface offline status after an actual socket/`UnknownHostException` failure.
     - Remove `CachePolicy.READ_ONLY` lockouts in `TuiPosterImage` (`TuiPoster.kt`) so Coil always attempts image requests when not explicitly in `tapToLoad` / `dataSaver` user-hold mode.

2. **Startup `pingAllSources()` Poisoning 60s Circuit Breakers (`AnimeRepository.kt:167-194`)**
   - **Symptom:** If cold TLS handshakes on emulator/slow mobile take >1.5s during the splash screen, `pingAllSources()` sets `degradedUntilMs[src] = now + 60_000L` and `consecutiveFailures[src] = 3` (`SourceStatus.DOWN`), locking out providers in `loadDetailSection` (`isDegraded(ANILIST/JIKAN)`) and `getCrossSourceScores` (`isDegraded(...)`), while leaving header dots hollow/red.
   - **Root Cause:** `pingHttp` used `1.2s/1.5s` timeouts (`1.8s` coroutine timeout) and fed directly into the circuit breaker and hard-skip guards.
   - **Fix:**
     - Make circuit state **advisory only** (used strictly to deprioritize failing providers in `orderedCandidates`, NEVER to refuse or suppress requests in `loadDetailSection` or `getCrossSourceScores`).
     - Boot pings only **seed** initial status latency without tripping 60s DOWN circuit breakers.
     - Health dots and `SourceHealthInfo` track a **rolling window of the last 5 real request outcomes** plus real latency.

3. **Empty Results & Strict Item Validation Not Triggering Fallback (`AnimeRepository.kt:240-266`, Providers)**
   - **Symptom:** A query returning 200 OK with `[]` or partially unexpected nullable fields leaves screens blank with no fallback.
   - **Root Cause:** `AnimeRepository.browse()` returned immediately even when `tagged.items.isEmpty()` on an unfiltered/discovery browse; item parsers lacked `parsed / dropped` telemetry and didn't trigger fallback when >50% of a non-empty array dropped.
   - **Fix:**
     - Make provider JSON parsing lenient (keep items as long as ID + some title exist; coerce nullable images/fields). Track `parsed X / dropped Y` in `HttpDebugLog`; if >50% of non-empty items fail parsing, emit a warning and throw a fallback-eligible parse error so the next provider takes over.
     - In `AnimeRepository.browse()` and `getWeeklySchedule()`, if an unfiltered discovery/schedule call returns 0 items and fallback candidates remain, automatically try the next enabled source in the same cycle and label `SRC: <ACTUAL> (FALLBACK)` along with aggregated per-provider failure reasons (e.g., `AL: HTTP 429 | MAL: TIMEOUT`). Never cache empty results.

4. **Data Counter Undercounting & Missing Poster Retry (`NetworkClient.kt:121`, `TuiPoster.kt:190-211`)**
   - **Symptom:** `DATA USED THIS SESSION` stays at `0.00 MB` when chunked/cached responses omit `Content-Length`, and failed posters stick permanently at `[ NO IMG ]`.
   - **Root Cause:** `imageOkHttp` read `res.body?.contentLength() ?: 0L` which returns `-1` on chunked transfers; `TuiPosterImage` had no retry nonce/tap action on error state and suppressed images whenever Data Saver defaulted aggressively.
   - **Fix:**
     - Count real transferred bytes in `imageOkHttp` via a lightweight tee/counting `ResponseBody` wrapper plus API request/response payload bytes in `HttpDebugLog` (and record non-2xx bytes accurately).
     - Add tap-to-retry (`retryNonce`) on `[ NO IMG ]` error states in `TuiPosterImage`.

5. **No Self-Test, Copy Report, or Self-Healing Recover (`SystemScreen.kt`, `HomeViewModel.kt`)**
   - **Fix:**
     - Added **`[ RUN SELF-TEST ]`** in `SYS → DEBUG` executing real uncached requests bypassing circuit breakers for `AniList`, `Jikan`, `Kitsu`, `Shikimori`, `AnimeThemes`, plus a real sample poster image fetch (reporting PASS/FAIL, HTTP code, ms, bytes, first error).
     - Added **`[ COPY REPORT ]`** (plain-text diagnostics) and **`[ RECOVER ]`** (resets breakers/in-flight state, clears API Room/LRU cache + Coil image cache without touching user's `LibraryEntry` Room records, re-probes network, refreshes Home/Find).
     - Added a 15-second auto-recovery watchdog on Home (runs once per session if Trending & Seasonal remain empty and self-test finds a passing provider).

*(Also audited Web-specific checklist items for completeness on Android: OkHttp uses a single `Call` per coroutine wrapped in `suspendCancellableCoroutine` canceling cleanly only when that coroutine cancels; `ProviderRateLimiter` releases mutex slots in `withLock` without starvation; there is no Service Worker or iframe CSP in native Android, and `AndroidManifest.xml` already grants `INTERNET` and `ACCESS_NETWORK_STATE`.)*

---

## 2. Priority 2 — Provider Registry & New Free Sources (No Key, No Login)

- **Provider Registry (`ProviderRegistry.kt`, `SettingsModels.kt`, `SettingsRepository.kt`):**
  - Central registry declaring `id`, `shortCode`, `label`, `defaultBaseUrl`, `capabilities` (`LIST`, `SEARCH`, `DETAIL`, `SCHEDULE`, `CHARACTERS`, `EPISODES`, `GENRES`, `ADULT`, `THEMES`, `RECOMMENDATIONS`, `IMAGE_SEARCH`), rate limits, persisted `enabled` flags, fallback chain `providerOrder`, and collapsible per-provider custom base URL overrides + `[ RESET ]`.
- **Shikimori (`SH` — `ShikimoriProvider.kt`):**
  - Full 4th source (`https://shikimori.one/api`, 5 req/s & 90 req/min). Implements browse/search/sorts/filters/seasons, full detail, roles/cast, similar & related, weekly `/calendar` schedule, `/genres` (anime), relative image prefixing (`https://shikimori.one`), `malId = id`, and `censored=true|false` gating.
- **AnimeThemes (`AnimeThemesProvider.kt`):**
  - Lazy OP/ED enrichment (`https://api.animethemes.moe/anime`) cached 7 days, displaying `OP1 "Song" - Artist` with safe `[ OPEN ↗ ]` browser links only (no auto-stream).
- **trace.moe (`TraceMoeProvider.kt`):**
  - Optional `Find → [ SCREENSHOT ]` using zero-permission Android Photo Picker (`PickVisualMedia(ImageOnly)`), displaying top 3 matches with similarity %, episode, timestamp, opening Detail via `anilistId`, and handling `402/429` cleanly.

---

## 3. Priority 3 — Expandable Genre / Tag Catalog & Strict 18+ Gating

- **`StaticFilterCatalog.kt` + `FindFilterSheet.kt`:**
  - Bundled complete fallback catalog (Genres, Themes/Tags, Demographics, Setting, Technical, Mature (18+)) merged with live provider catalogs (7-day cache) and mapped to unified groups: `GENRES`, `THEMES`, `DEMOGRAPHICS`, `SETTING`, `TECHNICAL`, `MATURE (18+)`.
  - Added `[ EXPAND ▾ ]` / `[ LESS ▴ ]` searchable panel (`> find genre or tag_`), tri-state chips (+ / − / clear), live `+N −M` summary, sticky `[ CLEAR GENRES ]`, and `ADULT CONTENT: OFF [ CHANGE ]` shortcut.
- **Consistent 18+ Gating:**
  - Added `Anime.isAdult: Boolean` across all 4 providers (`AniList isAdult`, `Jikan sfw=true` / `Rx - Hentai` rating, `Shikimori censored=true` / `rx`, `Kitsu R18` / `nsfw` categories). When `showAdult == false`, adult items and `MATURE (18+)` / `Erotica` / `Hentai` categories are strictly excluded everywhere while `Ecchi` remains visible.
  - Added `BLUR EXPLICIT POSTERS` setting (default **ON**): adult posters blur until tapped to reveal for the current session, with `18+` badges on adult cards & mature group.

---

## 4. Priority 4 — Toggle & Settings Layout Fixes

- **`TuiToggleRow` & `TuiSegmented` (`TuiComponents.kt`, `SystemSettingsTab.kt`):**
  - Replaced wrapping `[ OFF ]` text toggles with `TuiToggleRow(label, hint, checked, onCheckedChange)` (`minHeight = 56.dp`, `weight(1f)` label + micro hint, fixed `84.dp x 36.dp` 2-segment `[ OFF | ON ]` with `maxLines = 1, softWrap = false`, `Role.Switch`).
  - Added `TuiSegmented` (`weight(1f)` per option, `40.dp` height, `maxLines = 1`) for multi-option groups.
- **Sticky Sub-Nav, `TuiTabs`, & Storage Table (`SystemScreen.kt`, `SystemSettingsTab.kt`):**
  - Vertically centered `TuiTabs` labels inside fixed `48.dp` height.
  - Fixed sticky `SETTINGS_SECTIONS` index mapping (`DATA` pointed to `7` instead of `6`), added scroll-spy active section highlighting based on `LazyListState`, and added explicit top padding so section headers are never clipped.
  - Replaced crowded cache/session line with aligned `TuiKVTable` (`IMAGE CACHE`, `DATA USED THIS SESSION`) above full-width `[ CLEAR IMAGES ]`.

---

## 5. Verification Log

- **Unit & Robolectric Suite (`./gradlew :app:testDebugUnitTest`):** **27 / 27 passed** (26 in `ExampleRobolectricTest`, 1 in `ExampleUnitTest`), **0 failures, 0 skipped**, including:
  - Offline-hint `NetworkClient` pass-through & `MOCK_FAIL` (`429 | 500 | MALFORMED`) injection tests
  - `ProviderRegistry` enable/order/custom base URL sync tests
  - `ShikimoriProvider`, `AnimeThemesProvider`, and `TraceMoeProvider` JSON parser + `showAdult` filtering tests
  - `StaticFilterCatalog` 18+ gating (strictly hiding `Hentai`/`Erotica`/`Rx` when OFF while keeping `Ecchi`) and legacy `showAdult` preference migration tests
  - `DetailViewModel.mergeSectionFields` concurrent section preservation (`STATS` + `THEMES`) test
  - 360dp narrow-viewport Compose layout checks for `TuiToggleRow`, `TuiSegmented`, expandable `FindFilterSheet` catalog, and `SettingsTabContent` navigation
  - Automated WCAG 2.1 AA (`>= 4.5:1`) contrast validation across all 8 palettes + all 13 bundled font loading checks
- **Additional Safety Hardening Verified During Final Audit:**
  - `TuiPosterImage` (`TuiPoster.kt`) and `DetailScreen` banner add an opaque frosted veil when `blurExplicitPosters` is active on Android API 24–30 (where `Modifier.blur` is unsupported), ensuring 18+ covers stay hidden on Android 7.0–11 until tapped.
  - `SourceSwitcherSheet` (`TuiSheets.kt`) wraps its 4 provider cards in a bounded scrollable container so `[ RE-PING ALL SERVERS ]` never clips on compact displays.
  - `DetailViewModel.loadSection` merges partial section results against the latest UI state so concurrent `STATS`/`THEMES` or `RELATIONS`/`PICTURES` loads never overwrite each other.
- **Compilation & Archive (`./gradlew :app:archiveStableApk`):** Build succeeded cleanly (`BUILD SUCCESSFUL`).
- **Release Artifact:** `apk/ANI_LS-v1.0.5-stable.apk` (`versionCode: 6`, `versionName: "1.0.5"`, `22M`, SHA-256: `0be27bde4acf2adb61f6e900a84e067840e467b83fba563e53bf90b4d36bd4f7`). Earlier builds (`v1.0.0`–`v1.0.4`) remain preserved in `apk/`.

