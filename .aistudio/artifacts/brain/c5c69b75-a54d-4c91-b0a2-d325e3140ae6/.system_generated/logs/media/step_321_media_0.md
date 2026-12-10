# OPTIMIZATION & STABILITY PROMPT: ANI_LS

You are a senior performance and reliability engineer. The existing app **ANI_LS** (React + TypeScript + Vite + Tailwind, TanStack Query, Dexie, Zustand, PWA/Capacitor-ready, with three data sources: **AniList (GraphQL), Jikan v4 (REST), Kitsu (JSON:API)**) has these problems:

1. The three data sources do not work reliably. Some requests fail, return empty data, or are rate limited.
2. **The app sometimes crashes**, most likely because of bad or missing API data, unhandled errors, request floods and memory pressure.
3. It uses too much internet data, mainly from thumbnails/posters and from fetching more data than needed.

**Goal:** make the app stable, fast and data-efficient **without removing any feature and without lowering visual quality**. The terminal-UI design, themes, fonts, screens, library, schedule, stats and settings must stay exactly as they are. Optimize how they work underneath. Posters must still look sharp wherever they are shown; the savings come from loading the *right size once*, never twice, and only when needed.

**Work method (mandatory):**
1. **Audit first.** Read the whole codebase. Before changing anything, write a short `OPTIMIZATION_AUDIT.md` listing every problem found (file, cause, fix planned), grouped by sections 1–9 below. Include measured baselines: requests per screen, total KB transferred per screen (Home, Find, Detail, List), time to first content, and memory use after scrolling 200 posters.
2. **Fix everything in the audit**, then re-measure and add an "after" table to the same file.
3. Do not rewrite the app from scratch. Refactor in place and keep all existing behavior working.

---

## 1. CRASH-PROOFING (highest priority)

- Add a top-level **React Error Boundary** plus one per screen and per major panel (Detail sections, rows, cards). A failure in one panel must show a terminal-style inline error (`ERR // PANEL FAILED [ RETRY ]`) and never take down the app. Add a global `window.onerror` / `unhandledrejection` handler that logs to the in-app debug log and shows a toast instead of a white screen.
- **Validate every API response** at the adapter boundary with **zod** schemas (or equivalent hand-written guards). Treat every field as possibly `null`/`undefined`/wrong type. Normalize into the unified `Anime` model with safe defaults (`title` fallback chain: english → romaji → native → `"Untitled"`; `genres: []`; `score: undefined`, never `NaN`). A bad item must be **skipped and logged**, never thrown.
- Guard all rendering: optional chaining everywhere, no `.map` on undefined, no `.toFixed` on undefined, safe date parsing (invalid date → `—`), safe HTML stripping for synopsis, safe handling of `null` `nextAiringEpisode`, missing `studios`, missing images.
- Fix state bugs: stale closures, setState on unmounted components, effects without cleanup, duplicate keys in lists (use `uid` = `${source}:${id}`), infinite re-render loops, unstable query keys.
- **StrictMode double-invocation** must not cause duplicate requests or duplicate DB writes (idempotent writes keyed by `uid`).
- Wrap all Dexie/IndexedDB calls in try/catch; if the DB fails to open or is blocked, fall back to in-memory state and show a warning toast, never crash. Add a DB version/migration check so old data never breaks new code.
- Limit memory: cap the in-memory query cache (`gcTime` ~10 min, max ~150 entries), never keep full API payloads for off-screen lists, revoke any `URL.createObjectURL` blobs on unmount, and remove event listeners/observers on cleanup.
- In the Android WebView (Capacitor) build, huge simultaneous image decodes are a common crash cause: see section 4 for concurrency and size limits.

## 2. NETWORK LAYER REWRITE (stability for all three sources)

Create/replace a single `http` module used by all three adapters:

- **Per-provider rate limiter + queue** (token bucket): AniList ≤ 30 req/min (the safe value; it may be throttled below the documented 90), Jikan ≤ 3 req/s and ≤ 60 req/min (≥ 400 ms spacing), Kitsu ≤ ~5 req/s. Requests wait in a priority queue instead of firing in parallel. **User-initiated requests (opening a screen, searching) outrank background ones (prefetch, cross-source scores).**
- **Timeouts and retries:** 10 s timeout via `AbortController`; retry only on network errors, `429`, `502/503/504` with exponential backoff + jitter (e.g. 600 ms, 1.5 s, 3.5 s, max 3 tries). Respect `Retry-After` on `429`. Never retry `4xx` other than `429`.
- **Request de-duplication:** identical in-flight requests share one promise. Search cancels the previous in-flight request (`AbortController`) on every new keystroke after the 400 ms debounce, and ignores out-of-order responses.
- **Circuit breaker per provider:** after 3 consecutive failures, mark the provider "degraded" for 60 s, stop sending it traffic, and route to the fallback chain automatically (primary → next source). Show the small `SRC: <name> (fallback)` tag and a `[ RETRY PRIMARY ]` button. Half-open after the cooldown with a single probe request.
- **Fallback behavior must be real:** if AniList fails on a list, serve the equivalent Jikan/Kitsu query (map filters/sorts between providers; document the mapping table in code). If the fallback also fails, serve **stale cached data** with `ERR NET // SHOWING CACHED DATA`. Only if there is no cache, show the terminal-style error with retry.
- **Provider-specific fixes to verify and correct:**
  - **AniList:** GraphQL errors return HTTP 200 with an `errors` array: always check it. Use variables, never string-interpolate. `perPage` ≤ 25 for lists. Don't request `characters`, `relations`, `recommendations`, `staff`, `rankings` in list queries (see section 3). Convert `averageScore` 0–100 → 0–10.
  - **Jikan:** it is an unofficial MAL scraper and returns intermittent `500/504`/empty bodies: retry then fall back. Use `sfw=true`. Respect `pagination.has_next_page`. Never call `/anime/{id}/full` for lists. Never fire character/episode/recommendation calls in parallel; queue them one by one (and lazily, see section 3). Jikan responses are cached upstream: honor that and cache locally too.
  - **Kitsu:** requires `Accept: application/vnd.api+json`. Use **sparse fieldsets** (`fields[anime]=canonicalTitle,titles,posterImage,averageRating,subtype,status,episodeCount,startDate,ageRating,popularityRank,ratingRank`) and only `include` what the current screen shows. `averageRating` is a string (0–100) → number /10. Page with `page[limit]=20&page[offset]=`. Handle missing `posterImage` objects.
- **Startup pings (splash):** replace any heavy startup calls with one tiny, cheap probe per provider (AniList: `{ SiteStatistics { anime { nodes { count } } } }` limited, or a `perPage: 1` query; Jikan: `/anime/1` is heavy, so use `/genres/anime?filter=genres` cached; Kitsu: `/anime?page[limit]=1&fields[anime]=slug`). Run them in parallel with **non-blocking** UI: show `[OK]`/`[FAIL]` honestly but never delay Home beyond 1.2 s, and cache the last health result.
- **Offline detection:** use `navigator.onLine` + `online/offline` events; when offline, never fire network requests, serve cache only, and show a small `OFFLINE` indicator.
- Add one **in-app debug log** (Settings → SYS → `DEBUG`): last 100 requests with provider, URL (without noise), status, duration, bytes, cache hit/miss, retries, and failures per provider. This is how problems will be diagnosed later.

## 3. FETCH ONLY WHAT IS NEEDED (cut data usage)

- **Two query tiers for every provider:**
  - **List tier (cards/rows/grid):** minimal fields only: id, titles, poster (one size), score, format, year, episodes, status, genres (first 3), next episode. Nothing else.
  - **Detail tier:** loaded only when a Detail screen opens, split into **lazy sections** that load when their panel scrolls into view or its tab is opened: (a) core info + synopsis + trailer, (b) characters/voice actors, (c) relations + recommendations, (d) episodes list, (e) pictures, (f) cross-source scores. Do **not** load (b)–(f) on initial open.
- **Cross-source scores** (AniList ↔ Jikan ↔ Kitsu) are expensive: fetch only when the panel is visible or the user taps `[ COMPARE SOURCES ]`, queue them at low priority, cache the result for 24 h per title, and never block the Detail UI on them.
- Page sizes: 20 per page (grid) with infinite scroll triggered ~1.5 screens before the end. No "load everything".
- **Prefetching rules:** prefetch the next page of a list and the Detail core data of the first visible item only when idle (`requestIdleCallback`), on Wi-Fi or `effectiveType` 4g, and not in Data Saver. Never prefetch images off-screen.
- Home: don't fetch all sections at once. Load **Continue Watching** (local, instant) and the first visible section immediately; load remaining sections as they near the viewport. Reuse one trending query for both Home and Find browse (same query key).
- The schedule (CAL): fetch only the selected day's window (AniList `airingAt_greater/lesser`), cache each day for 30 min; prefetch only adjacent days when idle.
- Search: minimum 2 characters, 400 ms debounce, cache each query result (5 min); suggest from cache before hitting the network.
- Genre lists, season info and static lookups: fetch once, cache for 7 days.
- Compress where possible: ensure `Accept-Encoding` works (browser default) and avoid requesting fields that are never rendered.

## 4. IMAGE & THUMBNAIL OPTIMIZATION (the biggest data saver)

**Rule: every image is downloaded at most once, at the smallest size that still looks sharp on that screen, and only when it is about to be seen.**

- **Right size per use (per provider):**
  - Grid/list thumbnails: AniList `coverImage.medium` (≈ 100×150) for list rows and compact views; `coverImage.large` (≈ 230×345) for 2–3-column grid cards and horizontal rows on high-DPI screens. Jikan: `image_url` for small rows, `large_image_url` for grid cards. Kitsu: `posterImage.small` for rows, `medium` for grid.
  - Detail hero poster: `large` (AniList/Kitsu) or `large_image_url` (Jikan). **Never use `extraLarge`/`original` unless the user taps the poster to open the full-screen viewer.**
  - Banners: load only on Detail, one size, and skip entirely in Data Saver mode (use a flat duotone of the poster color instead).
  - Choose the size using the element's rendered width × `devicePixelRatio` (cap DPR at 2). Centralize this in one `<Poster src sizes>` component and one `pickImage(anime, width)` helper.
- **Lazy loading with priority:** `loading="lazy"` + `decoding="async"` on all posters except the first visible row (use `fetchpriority="high"` there). Add an `IntersectionObserver` with `rootMargin: '300px'` so images start just before they are visible; **cancel/skip images that scroll away before they finish loading** (unset `src` for unmounted/off-screen cells in virtualized lists).
- **Concurrency limit:** at most 4–6 images loading at once, via a small image-loader queue (use `new Image()` + queue, or `fetch` priority hints). This prevents bandwidth spikes and WebView memory crashes.
- **Zero layout shift:** every poster has a fixed `aspect-ratio: 2/3` and explicit `width/height`. Show the provider's dominant color (AniList `coverImage.color`) or `--surface-2` as the placeholder, then fade in (existing stepped fade).
- **Persistent image cache (no re-downloads):**
  - Service worker **Cache Storage** with a *cache-first* strategy for `s4.anilist.co`, `cdn.myanimelist.net`, `media.kitsu.app`/`media.kitsu.io` images. Cache opaque (`no-cors`) responses correctly, with `crossOrigin` handled so images still render.
  - **LRU eviction with a size cap**: default **120 MB** (configurable in Settings: 50/120/250/500 MB). Track entries and evict the least-recently-used on overflow. Never let the image cache grow unbounded.
  - Library posters (items the user saved) are **pinned** and never evicted, so the full list works offline.
  - Bump the cache name on app updates and delete old caches.
- **Dedupe across sources:** the same anime appears with different image URLs from each provider. In the library, store **one** chosen poster URL per entry (the one the user saw when adding) and keep using it. Do not swap images when the user changes primary source.
- **Data Saver mode (new Settings toggle, `DATA SAVER: AUTO | ON | OFF`):**
  - AUTO turns on when `navigator.connection.saveData` is true, or `effectiveType` is `2g/3g`, or the user is on mobile data and chose "Wi-Fi only for HD".
  - ON: use the smaller image size everywhere, skip banners and pictures galleries, disable all prefetching, load Detail extra sections only on tap, and show `[ LOAD IMAGE ]` tap-to-load on remote images in long lists if the user enables "tap to load".
  - Add `HD POSTERS: WIFI ONLY | ALWAYS | NEVER` so quality is the user's choice and never silently degraded.
- **Do not compromise quality:** posters displayed at their normal size must remain crisp on high-DPI screens; use `srcset`/size selection instead of just shrinking everything. MONO DITHER and POSTER FX stay pure CSS (no extra requests, no canvas re-encoding).
- Show a `CACHE: 38.2 MB / 120 MB [ CLEAR IMAGES ]` row and a `DATA USED THIS SESSION: 4.1 MB` counter in Settings (computed from the debug log / `PerformanceObserver` `resource` entries).
- Preconnect only to the three API hosts and the three image CDNs (`<link rel="preconnect">`), nothing else.

## 5. CACHING STRATEGY (TanStack Query + IndexedDB)

- Use **stale-while-revalidate** everywhere: render cached data instantly, refresh in the background only if stale.
- TTLs: trending/top lists 15 min, seasonal 6 h, search results 5 min, Detail core 24 h, characters/relations/recommendations/episodes 24 h, genres/static 7 days, schedule day 30 min.
- Persist the query cache to IndexedDB (throttled writes, max ~5 MB of JSON; drop the oldest entries first). Make persisted data **versioned** (`buster`) so schema changes never load broken data.
- Disable `refetchOnWindowFocus` and `refetchOnReconnect` for list data (enable only for the schedule and "Continue Watching" refresh). `retry` is controlled by the http layer, not by TanStack, to avoid double retries.
- Library entries keep a metadata snapshot so the library screen needs **zero** network calls to render; refresh a snapshot only when the user opens that entry's Detail and it is older than 7 days.
- Use structural sharing/`select` to avoid re-rendering lists when unrelated data changes.

## 6. RENDERING & MEMORY PERFORMANCE

- **Virtualize** every long list/grid with `@tanstack/react-virtual` (overscan 4–6). Keep DOM nodes under ~120 at any time.
- `React.memo` on cards/rows with stable props; stable callbacks (`useCallback`); stable keys (`uid`); avoid inline object/array props in lists; split large contexts so a library change doesn't re-render Find.
- Avoid expensive CSS on scrolling content: no `backdrop-filter`, no large `filter: blur()` on lists, no per-card box-shadows. The grain overlay must be a single fixed, GPU-friendly layer (pre-rendered tiny noise tile, `will-change: transform` only if needed) and auto-disabled in Data Saver and `prefers-reduced-motion`.
- Animations: only `transform`/`opacity`; limit the staggered "type-in" reveal to the first ~12 items, never to hundreds.
- Code-split by route (`React.lazy`), lazy-load the YouTube trailer embed (only when `[ ▶ TRAILER ]` is tapped, using a click-to-load facade), the stats charts, and the font files not in use.
- Fonts: load only the selected font + display font (subset Latin, `font-display: swap`), preload the two critical ones, and lazy-load the others when picked in Settings. Cache fonts in the service worker.
- Keep the initial JS under ~250 KB gzip; analyze with `vite build --report`/`rollup-plugin-visualizer` and remove unused dependencies and icon imports (import individual `pixelarticons` icons, never the whole set).
- Debounce/throttle scroll, resize and search handlers; use passive listeners.

## 7. SERVICE WORKER & OFFLINE

- Precache the app shell; runtime caches: images (cache-first, LRU), API GET responses for the three providers (network-first with fast timeout fallback to cache for lists; stale-while-revalidate for details), fonts (cache-first).
- Never cache `POST` GraphQL responses blindly in the SW; AniList uses `POST`, so cache those results in TanStack/IndexedDB keyed by query+variables instead.
- Safe update flow: show `UPDATE READY [ RELOAD ]`, never force-reload mid-use.
- App must open and show Library, cached Home sections and visited Details with **no connection**.

## 8. BACKGROUND WORK & BATTERY

- No polling timers except the 1-minute countdown tick (paused when the tab is hidden via `visibilitychange`).
- Pause all prefetching and refreshes when the app is in the background or the screen is off.
- Coalesce library writes (batch Dexie writes, e.g. episode `+1` taps debounced 300 ms) to avoid DB thrashing.

## 9. TESTING, MEASUREMENT & ACCEPTANCE

Add lightweight, real verification (no fake results):

1. **Stress tests (script or manual checklist in the repo):** rapid typing in search, rapid tab switching, scrolling 500 posters up and down, opening 30 Details in a row, toggling sources repeatedly, killing the network mid-request, forcing `429`/`500`/empty/malformed JSON responses (a `MOCK_FAIL` dev flag in the http layer). **The app must never crash and must never show a white screen.**
2. **Budgets (must be met and recorded in `OPTIMIZATION_AUDIT.md`):**
   - Home first meaningful content ≤ 1.5 s on a warm cache, ≤ 3 s cold on 4G.
   - Home data transferred cold ≤ ~1 MB of JSON+images above the fold; Find grid first page ≤ ~600 KB; Detail core open ≤ ~400 KB (excluding trailer).
   - Re-opening any previously viewed list/detail: **0 image bytes** and 0 API calls while fresh.
   - Memory stays stable (no growth trend) after 5 minutes of scrolling.
   - No request bursts: no more than the per-provider limits in section 2 in any rolling window.
3. **Regression checklist:** all three sources return real data; fallback chain works when one is blocked; search/filter/sort/infinite scroll work in all three views; library CRUD, export/import and offline mode work; themes/fonts/poster FX/grain still work; the design is visually unchanged.
4. Deliver: the refactored code, the updated `OPTIMIZATION_AUDIT.md` (before/after numbers), new Settings controls (Data Saver, HD posters, image cache size, debug log), and a short note on anything that still depends on third-party uptime (especially unofficial Jikan).
