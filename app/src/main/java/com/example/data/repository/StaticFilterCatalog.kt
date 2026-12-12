package com.example.data.repository

import com.example.data.model.FilterCatalogItem

object StaticFilterCatalog {

    val GROUP_ORDER = listOf(
        "GENRES",
        "THEMES",
        "DEMOGRAPHICS",
        "SETTING",
        "TECHNICAL",
        "MATURE (18+)"
    )

    private val defaultGenres = listOf(
        "Action", "Adventure", "Avant Garde", "Award Winning", "Boys Love", "Comedy",
        "Drama", "Ecchi", "Fantasy", "Girls Love", "Gourmet", "Horror",
        "Mahou Shoujo", "Mecha", "Music", "Mystery", "Psychological", "Romance",
        "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Suspense", "Thriller"
    )

    private val defaultThemes = listOf(
        "Adult Cast", "Anthropomorphic", "CGDCT", "Childcare", "Combat Sports",
        "Crossdressing", "Delinquents", "Detective", "Educational", "Gag Humor",
        "Gore", "Harem", "High Stakes Game", "Historical", "Idols (Female)",
        "Idols (Male)", "Isekai", "Iyashikei", "Love Polygon", "Magical Sex Shift",
        "Martial Arts", "Medical", "Mythology", "Organized Crime", "Otaku Culture",
        "Parody", "Performing Arts", "Pets", "Racing", "Reincarnation",
        "Reverse Harem", "Romantic Subtext", "Samurai", "Showbiz", "Strategy Game",
        "Super Power", "Survival", "Team Sports", "Time Travel", "Vampire",
        "Video Game", "Workplace"
    )

    private val defaultDemographics = listOf(
        "Shounen", "Shoujo", "Seinen", "Josei", "Kids"
    )

    private val defaultSetting = listOf(
        "Military", "School", "Space", "Urban", "Post-Apocalyptic", "Dystopian", "Virtual World"
    )

    private val defaultTechnical = listOf(
        "Visual Arts", "CGI", "Rotoscoping", "Stop Motion", "Non-linear Narrative"
    )

    private val defaultMature = listOf(
        "Erotica", "Hentai"
    )

    fun isExplicitName(name: String): Boolean {
        val lower = name.trim().lowercase()
        return lower == "hentai" ||
            lower == "erotica" ||
            lower == "yaoi" && false || // Boys Love is in standard genres; Hentai/Erotica are gated
            lower.contains("hentai") ||
            lower.contains("erotica") ||
            lower == "smut" ||
            lower == "adult" ||
            lower == "nsfw"
    }

    fun buildStaticItems(showAdult: Boolean): List<FilterCatalogItem> = buildList {
        defaultGenres.forEach { add(FilterCatalogItem(name = it, category = "GENRES", isAdult = false)) }
        defaultThemes.forEach { add(FilterCatalogItem(name = it, category = "THEMES", isAdult = false)) }
        defaultDemographics.forEach { add(FilterCatalogItem(name = it, category = "DEMOGRAPHICS", isAdult = false)) }
        defaultSetting.forEach { add(FilterCatalogItem(name = it, category = "SETTING", isAdult = false)) }
        defaultTechnical.forEach { add(FilterCatalogItem(name = it, category = "TECHNICAL", isAdult = false)) }
        if (showAdult) {
            defaultMature.forEach { add(FilterCatalogItem(name = it, category = "MATURE (18+)", isAdult = true)) }
        }
    }

    fun unifyCategory(rawCategory: String, name: String, isAdult: Boolean): String {
        val explicit = isAdult || isExplicitName(name)
        if (explicit && !name.equals("Ecchi", ignoreCase = true)) {
            return "MATURE (18+)"
        }
        val cat = rawCategory.trim().lowercase()
        val n = name.trim().lowercase()
        return when {
            cat.contains("explicit") || cat.contains("mature") || cat.contains("sexual") -> "MATURE (18+)"
            cat.contains("demo") || n in setOf("shounen", "shoujo", "seinen", "josei", "kids") -> "DEMOGRAPHICS"
            cat.contains("setting") || n in setOf("military", "school", "space", "urban", "post-apocalyptic", "dystopian") -> "SETTING"
            cat.contains("tech") || n in setOf("visual arts", "cgi", "rotoscoping", "stop motion") -> "TECHNICAL"
            cat == "genre" || cat == "genres" || cat == "popular" || defaultGenres.any { it.equals(name, true) } -> "GENRES"
            else -> "THEMES"
        }
    }

    fun mergeWithStatic(liveItems: List<FilterCatalogItem>, showAdult: Boolean): List<FilterCatalogItem> {
        val merged = linkedMapOf<String, FilterCatalogItem>()
        // Normalize live items first so provider-specific slugs/metadata win on duplicates
        liveItems.forEach { item ->
            val explicit = item.isAdult || isExplicitName(item.name)
            if (!showAdult && explicit) return@forEach
            val normalizedCat = unifyCategory(item.category, item.name, explicit)
            if (!showAdult && normalizedCat == "MATURE (18+)") return@forEach
            val key = item.name.trim().lowercase()
            merged[key] = item.copy(category = normalizedCat, isAdult = explicit)
        }
        buildStaticItems(showAdult).forEach { fallback ->
            val key = fallback.name.trim().lowercase()
            merged.putIfAbsent(key, fallback)
        }
        return merged.values.sortedWith(
            compareBy<FilterCatalogItem>(
                { GROUP_ORDER.indexOf(it.category).let { idx -> if (idx >= 0) idx else 99 } },
                { it.name.lowercase() }
            )
        )
    }
}
