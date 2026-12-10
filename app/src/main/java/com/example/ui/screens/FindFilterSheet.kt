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
import androidx.compose.ui.unit.dp
import com.example.data.model.AnimeFilter
import com.example.data.model.FilterCatalogItem
import com.example.data.model.FilterPreset
import com.example.data.model.SortOption
import com.example.ui.components.TriFilterState
import com.example.ui.components.TuiBottomSheet
import com.example.ui.components.TuiBtn
import com.example.ui.components.TuiBtnVariant
import com.example.ui.components.TuiChip
import com.example.ui.components.TuiDottedDivider
import com.example.ui.components.TuiSegBar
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
    onDismiss: () -> Unit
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

    var showMoreTags by remember { mutableStateOf(false) }
    var tagSearch by remember { mutableStateOf("") }
    var savePresetOpen by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }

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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

            // GENRES TRI-STATE (+ INCLUDE / − EXCLUDE)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "GENRES (TAP: + / −)  +${genres.size} −${excludedGenres.size}",
                    style = type.microLabel,
                    color = colors.inkDim
                )
                if (filterCatalog.isNotEmpty()) {
                    Text(
                        text = if (showMoreTags) "[ LESS TAGS ▴ ]" else "[ MORE TAGS ▾ ]",
                        style = type.microLabel,
                        color = colors.accentText,
                        modifier = Modifier.clickable { showMoreTags = !showMoreTags }
                    )
                }
            }
            val genreNames = remember(availableGenres, filterCatalog) {
                filterCatalog.filter { it.category.equals("Genre", true) }
                    .map { it.name }
                    .ifEmpty { availableGenres }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                genreNames.forEach { g ->
                    val st = when {
                        g in genres -> TriFilterState.INCLUDED
                        g in excludedGenres -> TriFilterState.EXCLUDED
                        else -> TriFilterState.NEUTRAL
                    }
                    TuiChip(
                        label = g,
                        triState = st,
                        onClick = {
                            when (st) {
                                TriFilterState.NEUTRAL -> genres = genres + g
                                TriFilterState.INCLUDED -> {
                                    genres = genres - g
                                    excludedGenres = excludedGenres + g
                                }
                                TriFilterState.EXCLUDED -> excludedGenres = excludedGenres - g
                            }
                        }
                    )
                }
            }

            if (showMoreTags) {
                Text(
                    text = "TAGS CATALOG (+${tags.size} −${excludedTags.size})",
                    style = type.microLabel,
                    color = colors.inkDim
                )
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
                                .background(colors.bg, RoundedCornerShape(2.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                                .padding(horizontal = 8.dp, vertical = 7.dp)
                        ) {
                            if (tagSearch.isEmpty()) Text("search tags (isekai, cyberpunk, iyashikei)…", style = type.microLabel, color = colors.inkDim)
                            inner()
                        }
                    }
                )
                val q = tagSearch.trim().lowercase()
                val tagItems = remember(filterCatalog, q) {
                    filterCatalog.filter { !it.category.equals("Genre", true) }
                        .filter { q.isEmpty() || it.name.lowercase().contains(q) }
                        .take(40)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tagItems.forEach { item ->
                        val t = item.name
                        val st = when {
                            t in tags -> TriFilterState.INCLUDED
                            t in excludedTags -> TriFilterState.EXCLUDED
                            else -> TriFilterState.NEUTRAL
                        }
                        TuiChip(
                            label = t,
                            triState = st,
                            onClick = {
                                when (st) {
                                    TriFilterState.NEUTRAL -> tags = tags + t
                                    TriFilterState.INCLUDED -> {
                                        tags = tags - t
                                        excludedTags = excludedTags + t
                                    }
                                    TriFilterState.EXCLUDED -> excludedTags = excludedTags - t
                                }
                            }
                        )
                    }
                }
            }

            // 18+ TOGGLE
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bg, RoundedCornerShape(2.dp))
                    .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                    .clickable {
                        if (!globalShowAdult) {
                            onRequestEnableAdult()
                        } else {
                            onDisableAdult()
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "INCLUDE 18+ ADULT TITLES", style = type.microLabel, color = colors.ink)
                Text(
                    text = if (globalShowAdult) "[ ON ]" else "[ OFF ]",
                    style = type.microLabel,
                    color = if (globalShowAdult) colors.accentText else colors.inkDim
                )
            }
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
