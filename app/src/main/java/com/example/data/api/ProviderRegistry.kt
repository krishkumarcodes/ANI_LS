package com.example.data.api

import com.example.data.model.AnimeSource
import com.example.data.model.AppSettings
import com.example.data.model.ProviderCapability
import com.example.data.model.ProviderConfig
import java.util.concurrent.ConcurrentHashMap

object ProviderRegistry {

    const val DEFAULT_ANILIST_BASE = "https://graphql.anilist.co"
    const val DEFAULT_JIKAN_BASE = "https://api.jikan.moe/v4"
    const val DEFAULT_KITSU_BASE = "https://kitsu.io/api/edge"
    const val DEFAULT_SHIKIMORI_BASE = "https://shikimori.one/api"
    const val DEFAULT_ANIMETHEMES_BASE = "https://api.animethemes.moe"
    const val DEFAULT_TRACEMOE_BASE = "https://api.trace.moe"

    private val basePresets: List<ProviderConfig> = listOf(
        ProviderConfig(
            source = AnimeSource.ANILIST,
            id = "anilist",
            label = "ANILIST (GRAPHQL)",
            shortCode = "AL",
            defaultBaseUrl = DEFAULT_ANILIST_BASE,
            capabilities = setOf(
                ProviderCapability.LIST,
                ProviderCapability.SEARCH,
                ProviderCapability.DETAIL,
                ProviderCapability.SCHEDULE,
                ProviderCapability.CHARACTERS,
                ProviderCapability.GENRES,
                ProviderCapability.ADULT,
                ProviderCapability.RECOMMENDATIONS
            ),
            perSecond = 2,
            perMinute = 30
        ),
        ProviderConfig(
            source = AnimeSource.JIKAN,
            id = "jikan",
            label = "JIKAN / MAL (REST)",
            shortCode = "MAL",
            defaultBaseUrl = DEFAULT_JIKAN_BASE,
            capabilities = setOf(
                ProviderCapability.LIST,
                ProviderCapability.SEARCH,
                ProviderCapability.DETAIL,
                ProviderCapability.SCHEDULE,
                ProviderCapability.CHARACTERS,
                ProviderCapability.EPISODES,
                ProviderCapability.GENRES,
                ProviderCapability.ADULT,
                ProviderCapability.THEMES,
                ProviderCapability.RECOMMENDATIONS
            ),
            perSecond = 3,
            perMinute = 60
        ),
        ProviderConfig(
            source = AnimeSource.KITSU,
            id = "kitsu",
            label = "KITSU (JSON:API)",
            shortCode = "KT",
            defaultBaseUrl = DEFAULT_KITSU_BASE,
            capabilities = setOf(
                ProviderCapability.LIST,
                ProviderCapability.SEARCH,
                ProviderCapability.DETAIL,
                ProviderCapability.CHARACTERS,
                ProviderCapability.EPISODES,
                ProviderCapability.GENRES,
                ProviderCapability.ADULT
            ),
            perSecond = 5,
            perMinute = 240
        ),
        ProviderConfig(
            source = AnimeSource.SHIKIMORI,
            id = "shikimori",
            label = "SHIKIMORI (REST)",
            shortCode = "SH",
            defaultBaseUrl = DEFAULT_SHIKIMORI_BASE,
            capabilities = setOf(
                ProviderCapability.LIST,
                ProviderCapability.SEARCH,
                ProviderCapability.DETAIL,
                ProviderCapability.SCHEDULE,
                ProviderCapability.CHARACTERS,
                ProviderCapability.GENRES,
                ProviderCapability.ADULT,
                ProviderCapability.RECOMMENDATIONS
            ),
            perSecond = 5,
            perMinute = 90
        ),
        ProviderConfig(
            source = null,
            id = "animethemes",
            label = "ANIMETHEMES (OP/ED)",
            shortCode = "AT",
            defaultBaseUrl = DEFAULT_ANIMETHEMES_BASE,
            capabilities = setOf(ProviderCapability.THEMES),
            perSecond = 3,
            perMinute = 90,
            isExtra = true
        ),
        ProviderConfig(
            source = null,
            id = "tracemoe",
            label = "TRACE.MOE (FRAME ID)",
            shortCode = "TM",
            defaultBaseUrl = DEFAULT_TRACEMOE_BASE,
            capabilities = setOf(ProviderCapability.IMAGE_SEARCH),
            perSecond = 1,
            perMinute = 10,
            isExtra = true
        )
    )

    private val customBaseUrlOverrides = ConcurrentHashMap<AnimeSource, String>()
    private val enabledOverrides = ConcurrentHashMap<AnimeSource, Boolean>()
    @Volatile
    private var orderedSources: List<AnimeSource> = AppSettings.defaultProviderOrder()

    fun syncFromSettings(settings: AppSettings) {
        customBaseUrlOverrides.clear()
        settings.customBaseUrls.forEach { (k, v) ->
            val clean = v.trim().trimEnd('/')
            if (clean.startsWith("http://") || clean.startsWith("https://")) {
                customBaseUrlOverrides[k] = clean
            }
        }
        enabledOverrides.clear()
        AnimeSource.entries.forEach { src ->
            enabledOverrides[src] = settings.isProviderEnabled(src)
        }
        orderedSources = settings.providerOrder
    }

    fun getPrimaryProviders(): List<ProviderConfig> {
        val bySrc = basePresets.filter { it.source != null }.associateBy { it.source!! }
        val order = (orderedSources + AnimeSource.entries).distinct()
        return order.mapNotNull { src ->
            bySrc[src]?.copy(
                customBaseUrl = customBaseUrlOverrides[src].orEmpty(),
                enabled = enabledOverrides[src] ?: true
            )
        }
    }

    fun getExtraProviders(): List<ProviderConfig> = basePresets.filter { it.isExtra }

    fun getConfig(source: AnimeSource): ProviderConfig {
        val base = basePresets.first { it.source == source }
        return base.copy(
            customBaseUrl = customBaseUrlOverrides[source].orEmpty(),
            enabled = enabledOverrides[source] ?: true
        )
    }

    fun isEnabled(source: AnimeSource): Boolean = enabledOverrides[source] ?: true

    fun baseUrl(source: AnimeSource): String {
        val custom = customBaseUrlOverrides[source]?.trim()?.trimEnd('/')
        if (!custom.isNullOrBlank()) return custom
        return getConfig(source).defaultBaseUrl
    }

    fun hostOrigin(source: AnimeSource): String {
        val url = baseUrl(source)
        return runCatching {
            val uri = java.net.URI(url)
            val port = if (uri.port > 0) ":${uri.port}" else ""
            "${uri.scheme}://${uri.host}$port"
        }.getOrElse { "https://shikimori.one" }
    }

    fun hasCapability(source: AnimeSource, capability: ProviderCapability): Boolean =
        capability in getConfig(source).capabilities
}
