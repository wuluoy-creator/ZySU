package com.zying.zysu.ui.screen.home

internal data class HomeFact(val id: String, val label: String, val value: String, val summary: String = compactHomeValue(value))

internal data class HomeStatusPresentation(
    val title: String,
    val installed: Boolean,
    val safeMode: Boolean = false,
    val version: HomeFact? = null,
    val badges: List<String> = emptyList(),
    val needsAuthentication: Boolean = false,
)

/** Pure presentation input. No renderer reads native state or opens a root shell. */
internal data class HomeOverviewState(
    val status: HomeStatusPresentation,
    val facts: List<HomeFact> = emptyList(),
    val buildFacts: List<HomeFact> = emptyList(),
    val showBuildDetails: Boolean = false,
)

/** Collapse machine output to one readable line while keeping the original available in details. */
internal fun compactHomeValue(value: String, limit: Int = 48): String {
    require(limit >= 2)
    val normalized = value.trim().replace(Regex("\\s+"), " ")
    return if (normalized.length <= limit) normalized else normalized.take(limit - 1).trimEnd() + "…"
}

internal fun homeReleaseLabel(value: String): String =
    Regex("[vV]?\\d+(?:\\.\\d+){1,3}").find(value)?.value ?: compactHomeValue(value, 24)
