package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.LibraryEntry
import com.example.ui.theme.TuiTheme

enum class PixelIconType {
    HEART,
    HEART_FILLED,
    CLOCK,
    STAR,
    PLAY,
    PLUS,
    CHECK,
    DICE,
    SEARCH,
    SETTINGS,
    HOME,
    LIST,
    CALENDAR,
    TERMINAL,
    SHARE,
    CHEVRON_DOWN,
    CHEVRON_LEFT,
    CHEVRON_RIGHT,
    MORE
}

private val PIXEL_GRIDS: Map<PixelIconType, Array<String>> = mapOf(
    PixelIconType.HEART to arrayOf(
        ".##..##.",
        "#..##..#",
        "#......#",
        "#......#",
        ".#....#.",
        "..#..#..",
        "...##...",
        "........"
    ),
    PixelIconType.HEART_FILLED to arrayOf(
        ".##..##.",
        "########",
        "########",
        "########",
        ".######.",
        "..####..",
        "...##...",
        "........"
    ),
    PixelIconType.CLOCK to arrayOf(
        "..####..",
        ".#....#.",
        "#..#...#",
        "#..#...#",
        "#..###.#",
        "#......#",
        ".#....#.",
        "..####.."
    ),
    PixelIconType.STAR to arrayOf(
        "...##...",
        "...##...",
        "########",
        ".######.",
        "..####..",
        ".##..##.",
        "#......#",
        "........"
    ),
    PixelIconType.PLAY to arrayOf(
        ".#......",
        ".##.....",
        ".####...",
        ".######.",
        ".######.",
        ".####...",
        ".##.....",
        ".#......"
    ),
    PixelIconType.PLUS to arrayOf(
        "...##...",
        "...##...",
        "...##...",
        "########",
        "########",
        "...##...",
        "...##...",
        "...##..."
    ),
    PixelIconType.CHECK to arrayOf(
        "........",
        ".......#",
        "......##",
        "#....##.",
        "##..##..",
        ".####...",
        "..##....",
        "........"
    ),
    PixelIconType.DICE to arrayOf(
        "########",
        "#......#",
        "#.#..#.#",
        "#..##..#",
        "#..##..#",
        "#.#..#.#",
        "#......#",
        "########"
    ),
    PixelIconType.SEARCH to arrayOf(
        "..####..",
        ".#....#.",
        "#......#",
        "#......#",
        ".#....#.",
        "..#####.",
        "......##",
        ".......#"
    ),
    PixelIconType.SETTINGS to arrayOf(
        "..#..#..",
        ".######.",
        "##.##.##",
        "#......#",
        "#......#",
        "##.##.##",
        ".######.",
        "..#..#.."
    ),
    PixelIconType.HOME to arrayOf(
        "...##...",
        "..####..",
        ".######.",
        "########",
        ".#....#.",
        ".#.##.#.",
        ".#.##.#.",
        ".######."
    ),
    PixelIconType.LIST to arrayOf(
        "#..#####",
        "........",
        "#..#####",
        "........",
        "#..#####",
        "........",
        "#..#####",
        "........"
    ),
    PixelIconType.CALENDAR to arrayOf(
        ".#....#.",
        "########",
        "#......#",
        "########",
        "#.#..#.#",
        "#......#",
        "#.#..#.#",
        "########"
    ),
    PixelIconType.TERMINAL to arrayOf(
        "########",
        "#......#",
        "#.#....#",
        "#..#...#",
        "#.#.##.#",
        "#......#",
        "########",
        "........"
    ),
    PixelIconType.SHARE to arrayOf(
        "...##...",
        "..####..",
        ".#.##.#.",
        "...##...",
        "#..##..#",
        "#......#",
        "########",
        "........"
    ),
    PixelIconType.CHEVRON_DOWN to arrayOf(
        "........",
        "........",
        "#......#",
        "##....##",
        ".##..##.",
        "..####..",
        "...##...",
        "........"
    ),
    PixelIconType.CHEVRON_LEFT to arrayOf(
        "....#...",
        "...##...",
        "..##....",
        ".##.....",
        ".##.....",
        "..##....",
        "...##...",
        "....#..."
    ),
    PixelIconType.CHEVRON_RIGHT to arrayOf(
        "...#....",
        "...##...",
        "....##..",
        ".....##.",
        ".....##.",
        "....##..",
        "...##...",
        "...#...."
    ),
    PixelIconType.MORE to arrayOf(
        "........",
        "........",
        "........",
        "#..##..#",
        "#..##..#",
        "........",
        "........",
        "........"
    )
)

@Composable
fun PixelIcon(
    type: PixelIconType,
    tint: Color = TuiTheme.colors.ink,
    size: Dp = 14.dp,
    contentDescription: String? = null,
    modifier: Modifier = Modifier
) {
    val grid = PIXEL_GRIDS[type] ?: PIXEL_GRIDS.getValue(PixelIconType.MORE)
    val semanticsModifier = if (contentDescription != null) {
        modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else modifier

    Canvas(modifier = semanticsModifier.size(size)) {
        val cellW = this.size.width / 8f
        val cellH = this.size.height / 8f
        for (y in 0 until 8) {
            val row = grid[y]
            for (x in 0 until 8) {
                if (row[x] == '#') {
                    drawRect(
                        color = tint,
                        topLeft = Offset(x * cellW, y * cellH),
                        size = Size(cellW + 0.35f, cellH + 0.35f)
                    )
                }
            }
        }
    }
}

val AVATAR_PRESET_LABELS = listOf(
    "HASH",
    "BOT",
    "SKULL",
    "CROWN",
    "ORB",
    "SWORD",
    "CAT",
    "EYE",
    "BOLT",
    "STAR",
    "SHIP",
    "HEART",
    "GHOST"
)

private val PRESET_AVATARS: List<Array<String>> = listOf(
    emptyArray(), // 0 uses deterministic hash
    arrayOf( // 1 BOT
        "..####..",
        ".#....#.",
        "#.#..#.#",
        "#......#",
        "#.####.#",
        ".######.",
        "..#..#..",
        ".##..##."
    ),
    arrayOf( // 2 SKULL
        "..####..",
        ".######.",
        "##.##.##",
        "##.##.##",
        ".######.",
        "..####..",
        "..#.#.#.",
        "........"
    ),
    arrayOf( // 3 CROWN
        "........",
        "#..##..#",
        "##.##.##",
        "########",
        "########",
        ".######.",
        ".######.",
        "........"
    ),
    arrayOf( // 4 ORB
        "..####..",
        ".##..##.",
        "#..##..#",
        "#.#..#.#",
        "#.#..#.#",
        "#..##..#",
        ".##..##.",
        "..####.."
    ),
    arrayOf( // 5 SWORD
        "......##",
        ".....###",
        "....###.",
        "#..###..",
        ".####...",
        "..##....",
        ".#..#...",
        "#......."
    ),
    arrayOf( // 6 CAT
        "#......#",
        "##....##",
        "########",
        "#.#..#.#",
        "########",
        ".##..##.",
        "..####..",
        "........"
    ),
    arrayOf( // 7 EYE
        "........",
        "..####..",
        ".#....#.",
        "#..##..#",
        "#..##..#",
        ".#....#.",
        "..####..",
        "........"
    ),
    arrayOf( // 8 BOLT
        "....###.",
        "...###..",
        "..###...",
        ".######.",
        "....###.",
        "...###..",
        "..###...",
        ".##....."
    ),
    arrayOf( // 9 STAR
        "...##...",
        "...##...",
        "########",
        ".######.",
        "..####..",
        ".##..##.",
        "#......#",
        "........"
    ),
    arrayOf( // 10 SHIP
        "...##...",
        "...##...",
        "..####..",
        ".######.",
        "########",
        "#.#..#.#",
        "..####..",
        "........"
    ),
    arrayOf( // 11 HEART
        ".##..##.",
        "########",
        "########",
        "########",
        ".######.",
        "..####..",
        "...##...",
        "........"
    ),
    arrayOf( // 12 GHOST
        "..####..",
        ".######.",
        "##.##.##",
        "##.##.##",
        "########",
        "########",
        "########",
        "#.#..#.#"
    )
)

@Composable
fun PixelIdenticonAvatar(
    name: String,
    preset: Int = 0,
    seed: Int = 0,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val colors = TuiTheme.colors
    val matrix = remember(name, preset, seed) {
        if (preset in 1 until PRESET_AVATARS.size) {
            Array(8) { y ->
                BooleanArray(8) { x -> PRESET_AVATARS[preset][y][x] == '#' }
            }
        } else {
            var hash = (name.trim().uppercase().hashCode() xor seed) * 0x45d9f3b
            Array(8) { _ ->
                val row = BooleanArray(8)
                for (x in 0 until 4) {
                    hash = hash * 1664525 + 1013904223
                    val on = ((hash ushr 24) and 1) == 1
                    row[x] = on
                    row[7 - x] = on
                }
                row
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .background(colors.surface2, RoundedCornerShape(2.dp))
            .border(1.dp, colors.line, RoundedCornerShape(2.dp))
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val pad = 4.dp.toPx()
            val usable = (this.size.width - pad * 2f).coerceAtLeast(8f)
            val cell = usable / 8f
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    if (matrix[y][x]) {
                        val isCenterAccent = x in 3..4 && y in 2..5
                        drawRect(
                            color = if (isCenterAccent) colors.accent else colors.ink,
                            topLeft = Offset(pad + x * cell, pad + y * cell),
                            size = Size(cell - 0.5f, cell - 0.5f)
                        )
                    }
                }
            }
        }
    }
}

object TuiFormatters {
    fun formatEpisodes(n: Int?): String = if (n != null && n > 0) "$n EP" else "? EP"

    fun formatMediaType(raw: String?): String {
        val cleaned = raw?.trim()?.uppercase() ?: return "TV"
        return when (cleaned) {
            "TV_SHORT", "TV SHORT" -> "SHORT"
            "TV" -> "TV"
            "MOVIE" -> "MOVIE"
            "OVA" -> "OVA"
            "ONA" -> "ONA"
            "SPECIAL" -> "SPECIAL"
            "MUSIC" -> "MUSIC"
            else -> cleaned.replace('_', ' ')
        }
    }

    fun formatStatus(raw: String?): String {
        val cleaned = raw?.trim()?.uppercase() ?: return "UNKNOWN"
        return when (cleaned) {
            "RELEASING", "AIRING", "CURRENT", "CURRENTLY AIRING" -> "AIRING"
            "FINISHED", "FINISHED AIRING", "COMPLETE" -> "FINISHED"
            "NOT_YET_RELEASED", "NOT YET AIRED", "UPCOMING", "UNRELEASED" -> "UPCOMING"
            "HIATUS", "ON_HIATUS" -> "HIATUS"
            "CANCELLED" -> "CANCELLED"
            else -> cleaned.replace('_', ' ')
        }
    }

    fun formatSourceMaterial(raw: String?): String {
        val cleaned = raw?.trim()?.uppercase() ?: return "UNKNOWN"
        return when (cleaned) {
            "LIGHT_NOVEL" -> "LIGHT NOVEL"
            "VISUAL_NOVEL" -> "VISUAL NOVEL"
            "VIDEO_GAME" -> "GAME"
            "WEB_MANGA" -> "WEB MANGA"
            "WEB_NOVEL" -> "WEB NOVEL"
            "FOUR_KOMA_MANGA", "4_KOMA_MANGA" -> "4-KOMA"
            else -> cleaned.replace('_', ' ')
        }
    }

    fun formatGenresTruncated(genres: List<String>, maxCount: Int = 2, maxChars: Int = 22): String {
        val clean = genres.map { it.trim() }.filter { it.isNotBlank() }
        if (clean.isEmpty()) return ""
        val picked = mutableListOf<String>()
        var totalChars = 0
        for (g in clean) {
            if (picked.size >= maxCount) break
            val addedLen = if (picked.isEmpty()) g.length else g.length + 3 // " / "
            if (picked.isNotEmpty() && totalChars + addedLen > maxChars) break
            picked.add(g)
            totalChars += addedLen
        }
        val remaining = clean.size - picked.size
        val base = picked.joinToString(" / ")
        return if (remaining > 0) "$base +$remaining" else base
    }
}

data class UserRankInfo(
    val level: Int,
    val tierTitle: String,
    val xp: Int,
    val currentTierFloorXp: Int,
    val nextTierXp: Int?
) {
    val progressFraction: Float
        get() = if (nextTierXp == null) 1f
        else ((xp - currentTierFloorXp).toFloat() / (nextTierXp - currentTierFloorXp).coerceAtLeast(1)).coerceIn(0f, 1f)
}

object RankSystem {
    private val TIERS = listOf(
        0 to "NEWBIE",
        200 to "VIEWER",
        1000 to "OPERATOR",
        3000 to "SENPAI",
        8000 to "SAGE",
        20000 to "LEGEND"
    )

    fun calculate(entries: List<LibraryEntry>): UserRankInfo {
        val totalEpisodes = entries.sumOf { it.episodesWatched.coerceAtLeast(0) }
        val completedCount = entries.count { it.status == com.example.data.model.LibraryStatus.COMPLETED }
        val xp = totalEpisodes * 10 + completedCount * 100
        var tierIdx = 0
        for (i in TIERS.indices) {
            if (xp >= TIERS[i].first) tierIdx = i
        }
        val level = (xp / 250) + 1
        val floor = TIERS[tierIdx].first
        val next = TIERS.getOrNull(tierIdx + 1)?.first
        return UserRankInfo(
            level = level.coerceAtLeast(1),
            tierTitle = TIERS[tierIdx].second,
            xp = xp,
            currentTierFloorXp = floor,
            nextTierXp = next
        )
    }
}
