package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AnimeFilter
import com.example.data.model.AnimeSource
import com.example.data.model.FilterCatalogItem
import com.example.data.model.FilterPreset
import com.example.data.model.SortOption
import com.example.data.repository.StaticFilterCatalog
import com.example.ui.components.TriFilterState
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiSegBar
import com.example.ui.components.TuiToggleRow
import com.example.ui.theme.TuiTheme
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindFilterSheet(
    currentFilter: AnimeFilter,
    availableGenres: List<String>,
    filterCatalog: List<FilterCatalogItem>,
    presets: List<FilterPreset>,
    globalShowAdult: Boolean,
    previewCount: Int?,
    previewLoading: Boolean,
    onDraftChange: (AnimeFilter) -> Unit,
    onRequestEnableAdult: () -> Unit,
    onDisableAdult: () -> Unit,
    onSavePreset: (String, AnimeFilter) -> Unit,
    onDeletePreset: (String) -> Unit,
    onApply: (AnimeFilter) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    activeSource: AnimeSource = AnimeSource.ANILIST
) {
    val type = TuiTheme.type
    val colors = TuiTheme.colors

    var format by remember { mutableStateOf(currentFilter.format) }
    var status by remember { mutableStateOf(currentFilter.status) }
    var season by remember { mutableStateOf(currentFilter.season) }
    var year by remember { mutableStateOf(currentFilter.year) }
    var yearFrom by remember { mutableStateOf(currentFilter.yearFrom) }
    var yearTo by remember { mutableStateOf(currentFilter.yearTo) }
    var olderYearsExpanded by remember { mutableStateOf(false) }
    var yearRangeMode by remember { mutableStateOf(currentFilter.yearFrom != null || currentFilter.yearTo != null) }

    var genres by remember { mutableStateOf(currentFilter.genres) }
    var excludedGenres by remember { mutableStateOf(currentFilter.excludedGenres) }
    var tags by remember { mutableStateOf(currentFilter.tags) }
    var excludedTags by remember { mutableStateOf(currentFilter.excludedTags) }
    var sort by remember { mutableStateOf(currentFilter.sort) }
    var minScoreTenths by remember { mutableIntStateOf(currentFilter.minScoreTenths) }
    var studio by remember { mutableStateOf(currentFilter.studio) }

    var expandedCatalog by remember { mutableStateOf(false) }
    var tagSearch by remember { mutableStateOf("") }
    var savePresetOpen by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }

    // Ensure explicit terms are stripped immediately if user turns adult OFF
    LaunchedEffect(globalShowAdult) {
        if (!globalShowAdult) {
            genres = genres.filterNot { StaticFilterCatalog.isExplicitName(it) }
            excludedGenres = excludedGenres.filterNot { StaticFilterCatalog.isExplicitName(it) }
            tags = tags.filterNot { StaticFilterCatalog.isExplicitName(it) }
            excludedTags = excludedTags.filterNot { StaticFilterCatalog.isExplicitName(it) }
        }
    }

    val draft = remember(
        currentFilter.query, format, status, season, year, yearFrom, yearTo,
        genres, excludedGenres, tags, excludedTags, sort, minScoreTenths, studio
    ) {
        currentFilter.copy(
            format = format,
            status = status,
            season = season,
            year = year,
            yearFrom = yearFrom,
            yearTo = yearTo,
            genres = genres,
            excludedGenres = excludedGenres,
            tags = tags,
            excludedTags = excludedTags,
            sort = sort,
            minScoreTenths = minScoreTenths,
            studio = studio
        )
    }

    LaunchedEffect(draft) {
        onDraftChange(draft)
    }

    val effectiveCatalog = remember(filterCatalog, globalShowAdult) {
        StaticFilterCatalog.mergeWithStatic(filterCatalog, globalShowAdult)
    }

    val toggleCatalogItem: (FilterCatalogItem) -> Unit = { item ->
        val isGenreBucket = item.category == "GENRES" ||
            item.name.equals("Erotica", ignoreCase = true) ||
            item.name.equals("Hentai", ignoreCase = true)
        val n = item.name
        if (isGenreBucket) {
            when {
                n in genres -> {
                    genres = genres - n
                    excludedGenres = excludedGenres + n
                }
                n in excludedGenres -> excludedGenres = excludedGenres - n
                else -> genres = genres + n
            }
        } else {
            when {
                n in tags -> {
                    tags = tags - n
                    excludedTags = excludedTags + n
                }
                n in excludedTags -> excludedTags = excludedTags - n
                else -> tags = tags + n
            }
        }
    }

    val triStateFor: (FilterCatalogItem) -> TriFilterState = { item ->
        val n = item.name
        when {
            n in genres || n in tags -> TriFilterState.INCLUDED
            n in excludedGenres || n in excludedTags -> TriFilterState.EXCLUDED
            else -> TriFilterState.NEUTRAL
        }
    }

    val totalIncluded = genres.size + tags.size
    val totalExcluded = excludedGenres.size + excludedTags.size

    TuiBottomSheet(title = "SEARCH FILTERS", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // SAVED PRESETS
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "SAVED PRESETS (${presets.size}/10)", style = type.microLabel, color = colors.inkDim)
                Text(
                    text = if (savePresetOpen) "[ CANCEL ]" else "[ + SAVE PRESET ]",
                    style = type.microLabel,
                    color = colors.accentText,
                    modifier = Modifier.clickable { savePresetOpen = !savePresetOpen }
                )
            }
            if (savePresetOpen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = presetNameInput,
                        onValueChange = { if (it.length <= 24) presetNameInput = it },
                        singleLine = true,
                        textStyle = type.bodyCompact.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.accent),
                        decorationBox = { inner ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.bg, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                            ) {
                                if (presetNameInput.isEmpty()) Text("Preset name…", style = type.microLabel, color = colors.inkDim)
                                inner()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TuiBtn(
                        label = "SAVE",
                        onClick = {
                            if (presetNameInput.isNotBlank()) {
                                onSavePreset(presetNameInput, draft)
                                presetNameInput = ""
                                savePresetOpen = false
                            }
                        },
                        minHeight = 36.dp,
                        variant = TuiBtnVariant.ACCENT
                    )
                }
            }
            if (presets.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                        ) {
                            Text(
                                text = preset.name.uppercase(),
                                style = type.microLabel,
                                color = colors.ink,
                                modifier = Modifier
                                    .clickable {
                                        val f = preset.filter
                                        format = f.format
                                        status = f.status
                                        season = f.season
                                        year = f.year
                                        yearFrom = f.yearFrom
                                        yearTo = f.yearTo
                                        genres = f.genres
                                        excludedGenres = f.excludedGenres
                                        tags = f.tags
                                        excludedTags = f.excludedTags
                                        sort = f.sort
                                        minScoreTenths = f.minScoreTenths
                                        studio = f.studio
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                            Text(
                                text = "✕",
                                style = type.microLabel,
                                color = colors.err,
                                modifier = Modifier
                                    .clickable { onDeletePreset(preset.name) }
                                    .padding(end = 8.dp, top = 6.dp, bottom = 6.dp)
                            )
                        }
                    }
                }
            }

            Text(text = "SORT ORDER", style = type.microLabel, color = colors.inkDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SortOption.entries.forEach { s ->
                    TuiChip(label = s.label, selected = sort == s, onClick = { sort = s })
                }
            }

            Text(text = "FORMAT", style = type.microLabel, color = colors.inkDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("TV", "MOVIE", "OVA", "ONA", "SPECIAL").forEach { f ->
                    TuiChip(
                        label = f,
                        selected = format == f,
                        onClick = { format = if (format == f) null else f }
                    )
                }
            }

            Text(text = "STATUS", style = type.microLabel, color = colors.inkDim)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("AIRING", "FINISHED", "UPCOMING").forEach { st ->
                    TuiChip(
                        label = st,
                        selected = status == st,
                        onClick = { status = if (status == st) null else st }
                    )
                }
            }

            // SEASON & YEAR
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "SEASON & YEAR", style = type.microLabel, color = colors.inkDim)
                Text(
                    text = if (yearRangeMode) "[ SINGLE YEAR ]" else "[ RANGE ]",
                    style = type.microLabel,
                    color = colors.accentText,
                    modifier = Modifier.clickable {
                        yearRangeMode = !yearRangeMode
                        if (yearRangeMode) {
                            year = null
                            yearFrom = yearFrom ?: 2015
                            yearTo = yearTo ?: 2026
                        } else {
                            yearFrom = null
                            yearTo = null
                        }
                    }
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TuiChip(label = "ANY", selected = season == null, onClick = { season = null })
                listOf("WINTER", "SPRING", "SUMMER", "FALL").forEach { sea ->
                    TuiChip(
                        label = sea,
                        selected = season == sea,
                        onClick = { season = if (season == sea) null else sea }
                    )
                }
            }
            if (!yearRangeMode) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TuiChip(label = "ANY", selected = year == null, onClick = { year = null })
                    val upperYears = (2026 downTo 2015).toList()
                    val lowerYears = if (olderYearsExpanded) (2014 downTo 1960 step 2).toList() else emptyList()
                    (upperYears + lowerYears).forEach { y ->
                        TuiChip(
                            label = y.toString(),
                            selected = year == y,
                            onClick = { year = if (year == y) null else y }
                        )
                    }
                    TuiChip(
                        label = if (olderYearsExpanded) "LESS ▴" else "OLDER (1960–2014) ▾",
                        selected = olderYearsExpanded,
                        onClick = { olderYearsExpanded = !olderYearsExpanded }
                    )
                }
            } else {
                val fromVal = yearFrom ?: 2010
                val toVal = yearTo ?: 2026
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("FROM: $fromVal", style = type.microLabel, color = colors.ink)
                    TuiBtn(label = "−5Y", minHeight = 32.dp, onClick = { yearFrom = (fromVal - 5).coerceAtLeast(1960) })
                    TuiBtn(label = "+5Y", minHeight = 32.dp, onClick = { yearFrom = (fromVal + 5).coerceAtMost(toVal) })
                    Text("TO: $toVal", style = type.microLabel, color = colors.ink)
                    TuiBtn(label = "−5Y", minHeight = 32.dp, onClick = { yearTo = (toVal - 5).coerceAtLeast(fromVal) })
                    TuiBtn(label = "+5Y", minHeight = 32.dp, onClick = { yearTo = (toVal + 5).coerceAtMost(2027) })
                }
            }

            // MIN SCORE 0.5 STEP
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "MIN SCORE (0.5 STEP)", style = type.microLabel, color = colors.inkDim)
                Text(
                    text = if (minScoreTenths > 0) "${String.format(Locale.US, "%.1f", minScoreTenths / 10.0)} / 10" else "ANY",
                    style = type.microLabel,
                    color = colors.accentText
                )
            }
            TuiSegBar(
                value = (minScoreTenths / 5).toFloat(),
                max = 20f,
                segments = 20,
                segmentHeight = 16.dp,
                onSelectSegment = { seg ->
                    val nextTenths = seg * 5
                    minScoreTenths = if (minScoreTenths == nextTenths) 0 else nextTenths
                }
            )

            // GENRES & EXPANDABLE CATALOG (TRI-STATE: + INCLUDE / − EXCLUDE / CLEAR)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "GENRES (+$totalIncluded −$totalExcluded)",
                    style = type.microLabel,
                    color = colors.inkDim,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (expandedCatalog) "[ LESS ▴ ]" else "[ EXPAND ▾ ]",
                    style = type.microLabel,
                    color = colors.accentText,
                    modifier = Modifier
                        .clickable { expandedCatalog = !expandedCatalog }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("filter_expand_btn")
                )
            }

            if (activeSource == AnimeSource.KITSU && (excludedGenres.isNotEmpty() || excludedTags.isNotEmpty())) {
                Text(
                    text = "NOTE: EXCLUDE FILTERED ON DEVICE FOR KITSU",
                    style = type.microLabel,
                    color = colors.warn
                )
            }

            if (!expandedCatalog) {
                val quickGenres = remember(availableGenres, effectiveCatalog) {
                    val primary = effectiveCatalog.filter { it.category == "GENRES" }
                    if (primary.isNotEmpty()) primary
                    else availableGenres.map { FilterCatalogItem(it, "GENRES") }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickGenres.take(18).forEach { item ->
                        TuiChip(
                            label = item.name,
                            triState = triStateFor(item),
                            onClick = { toggleCatalogItem(item) }
                        )
                    }
                }
            } else {
                // Expanded grouped searchable catalog
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.bg, RoundedCornerShape(2.dp))
                        .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CATALOG // +$totalIncluded −$totalExcluded",
                            style = type.microLabel,
                            color = colors.ink
                        )
                        Text(
                            text = "[ CLEAR GENRES ]",
                            style = type.microLabel,
                            color = colors.err,
                            modifier = Modifier.clickable {
                                genres = emptyList()
                                excludedGenres = emptyList()
                                tags = emptyList()
                                excludedTags = emptyList()
                            }
                        )
                    }

                    BasicTextField(
                        value = tagSearch,
                        onValueChange = { tagSearch = it },
                        singleLine = true,
                        textStyle = type.bodyCompact.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.accent),
                        decorationBox = { inner ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.surface, RoundedCornerShape(2.dp))
                                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = "> ", style = type.microLabel, color = colors.accentText)
                                if (tagSearch.isEmpty()) {
                                    Text("find genre or tag_", style = type.microLabel, color = colors.inkDim)
                                }
                                inner()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("filter_catalog_search")
                    )

                    val q = tagSearch.trim().lowercase()
                    val grouped = remember(effectiveCatalog, q, globalShowAdult) {
                        val filtered = effectiveCatalog.filter { item ->
                            (globalShowAdult || (!item.isAdult && item.category != "MATURE (18+)" && !StaticFilterCatalog.isExplicitName(item.name))) &&
                                (q.isEmpty() || item.name.lowercase().contains(q))
                        }
                        StaticFilterCatalog.GROUP_ORDER.mapNotNull { groupName ->
                            if (groupName == "MATURE (18+)" && !globalShowAdult) return@mapNotNull null
                            val itemsInGroup = filtered.filter { it.category == groupName }
                            if (itemsInGroup.isEmpty()) null else groupName to itemsInGroup
                        }
                    }

                    if (grouped.isEmpty()) {
                        Text(
                            text = "NO GENRE/TAG MATCHES \"$tagSearch\"",
                            style = type.microLabel,
                            color = colors.inkDim
                        )
                    } else {
                        grouped.forEach { (groupName, groupItems) ->
                            val isMature = groupName == "MATURE (18+)"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$groupName (${groupItems.size})",
                                    style = type.microLabel,
                                    color = if (isMature) colors.err else colors.accentText
                                )
                                if (isMature) {
                                    Text(
                                        text = "18+",
                                        style = type.microLabel,
                                        color = colors.bg,
                                        modifier = Modifier
                                            .background(colors.err, RoundedCornerShape(1.dp))
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                groupItems.forEach { item ->
                                    TuiChip(
                                        label = item.name,
                                        triState = triStateFor(item),
                                        onClick = { toggleCatalogItem(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 18+ STATUS SHORTCUT + TUI TOGGLE ROW
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ADULT CONTENT: ${if (globalShowAdult) "ON" else "OFF"}",
                    style = type.microLabel,
                    color = if (globalShowAdult) colors.err else colors.inkDim
                )
                Text(
                    text = "[ CHANGE ]",
                    style = type.microLabel,
                    color = colors.accentText,
                    modifier = Modifier.clickable {
                        if (!globalShowAdult) onRequestEnableAdult() else onDisableAdult()
                    }
                )
            }

            TuiToggleRow(
                label = "SHOW ADULT CONTENT (18+)",
                hint = "UNLOCKS MATURE (18+) & EXPLICIT TAGS",
                checked = globalShowAdult,
                onCheckedChange = { wantEnable ->
                    if (wantEnable) onRequestEnableAdult() else onDisableAdult()
                },
                testTag = "filter_adult_toggle"
            )
        }

        TuiDottedDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TuiBtn(label = "RESET", onClick = onReset, variant = TuiBtnVariant.OUTLINE, modifier = Modifier.weight(1f))
            val applyLabel = when {
                previewLoading -> "APPLY (…)"
                previewCount != null -> "APPLY ($previewCount)"
                else -> "APPLY"
            }
            TuiBtn(
                label = applyLabel,
                onClick = { onApply(draft) },
                variant = TuiBtnVariant.ACCENT,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
