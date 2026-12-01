package com.zying.zysu.ui.viewmodel

import com.zying.zysu.data.repository.RepositoryModule

internal fun countRepositoryModulesById(catalog: List<RepositoryModule>): Map<String, Int> =
    catalog.groupingBy(RepositoryModule::moduleId).eachCount()

internal fun visibleRepositoryModules(
    catalog: List<RepositoryModule>,
    search: String,
    selectedSourceId: String?,
    installedModuleIds: Set<String>,
): List<RepositoryModule> {
    val query = search.trim()
    return catalog.asSequence()
        .filter { selectedSourceId == null || it.sourceId == selectedSourceId }
        .filter {
            query.isEmpty() ||
                it.moduleId.contains(query, ignoreCase = true) ||
                it.name.contains(query, ignoreCase = true) ||
                it.author.contains(query, ignoreCase = true) ||
                it.description.contains(query, ignoreCase = true)
        }
        .sortedWith(
            compareByDescending<RepositoryModule> { it.moduleId in installedModuleIds }
                .thenByDescending { it.declaredArtifact()?.timestamp ?: 0L }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                .thenBy { it.sourceId }
        )
        .toList()
}
