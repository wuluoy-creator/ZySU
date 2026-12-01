package com.zying.zysu.ui.viewmodel

import com.zying.zysu.data.repository.RepositoryModule
import com.zying.zysu.data.repository.RepositoryModuleVersion
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModuleRepositoryPresentationTest {
    @Test fun sourceCountsIncludeCatalogEntriesOutsideTheVisibleResults() {
        val visible = module("shared", "first", name = "Match")
        val catalog = listOf(
            visible,
            module("shared", "second", name = "Other"),
            module("SHARED", "third"),
        )

        assertEquals(listOf(visible), visibleRepositoryModules(catalog, "match", "first", emptySet()))
        assertEquals(mapOf("shared" to 2, "SHARED" to 1), countRepositoryModulesById(catalog))
    }

    @Test fun trimmedCaseInsensitiveSearchMatchesIdNameAuthorAndDescription() {
        val matches = listOf(
            module("Needle-id", name = "A"),
            module("by-name", name = "B NEEDLE"),
            module("by-author", name = "C", author = "needle"),
            module("by-description", name = "D", description = "Needle"),
        )
        val excluded = module("other-source", sourceId = "outside", name = "needle")
        val catalog = matches.reversed() + excluded + module("miss")

        assertEquals(matches, visibleRepositoryModules(catalog, "  nEeDlE  ", "first", emptySet()))
        assertEquals(matches + excluded, visibleRepositoryModules(catalog, "needle", null, emptySet()))
        assertEquals(catalog.size, visibleRepositoryModules(catalog, "   ", null, emptySet()).size)
    }

    @Test fun rankingUsesInstalledStateDeclaredTimestampNameAndSourceInThatOrder() {
        val installed = module("installed", name = "Z")
        val recent = module("recent", name = "Y", versions = listOf(version(1, 30)))
        val older = module("older", name = "A", versions = listOf(version(2, 99), version(1, 20)))
        val first = module("tied", "first", name = "Same", versions = listOf(version(1, 0)))
        val second = module("tied", "second", name = "SAME")
        val last = module("last", name = "X", versions = listOf(version(1, -1)))
        val catalog = listOf(last, second, older, recent, first, installed)

        assertEquals(
            listOf(installed, recent, older, first, second, last),
            visibleRepositoryModules(catalog, "", null, setOf(installed.moduleId)),
        )
    }

    @Test fun emptyCatalogHasNoCardsOrSourceCounts() {
        assertTrue(visibleRepositoryModules(emptyList(), "", null, emptySet()).isEmpty())
        assertTrue(countRepositoryModulesById(emptyList()).isEmpty())
    }

    private fun module(
        id: String,
        sourceId: String = "first",
        name: String = id,
        author: String = "",
        description: String = "",
        versions: List<RepositoryModuleVersion> = emptyList(),
    ) = RepositoryModule(sourceId, id, name, author, description, "1", 1, versions)

    private fun version(code: Long, timestamp: Long) =
        RepositoryModuleVersion(code.toString(), code, "", timestamp = timestamp)
}
