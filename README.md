# ANI_LS

A native Android (Kotlin + Jetpack Compose) terminal-UI anime list and discovery app backed by **AniList**, **MyAnimeList (via Jikan v4)**, and **Kitsu**. All user data and offline caches stay 100% on-device.

## Features
- **3 Live Data Sources + Fallback Chain:** AniList GraphQL, Jikan v4 REST (throttled), and Kitsu JSON:API with per-screen `[AL] [MAL] [KT]` switching and cross-source score comparison.
- **5 Screens + Detail:** `HOM` (Continue Watching, Airing Today, Trending, Seasonal, Top/Popular), `FND` (Debounced search, multi-facet filter sheet, Grid/List/Table views), `LST` (Offline-capable Room library, swipe actions, JSON & MAL XML export/import), `CAL` (Weekly timezone-aware airing schedule), `SYS` (Stats histogram, activity heatmap, theme/font/FX settings, About), and `Detail` (Editable MY ENTRY panel, episodes checklist, characters/VAs, relations, reminders).
- **TUI Design System:** 3 switchable themes (`PAPER`, `INK`, `BLUEPRINT`), bundled `Doto` + `DotGothic16` + 7 selectable `[OFL]` monospace fonts, 24dp graph-paper grid, optional grain/scanlines, poster halftone/mono-dither FX, and collapsible `>_` Command Bar.

## Build & Test
```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```
