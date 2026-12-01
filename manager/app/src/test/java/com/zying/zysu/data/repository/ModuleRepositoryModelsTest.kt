package com.zying.zysu.data.repository

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ModuleRepositoryModelsTest {
    @Test fun exactMatchTakesPrecedenceOverSeveralFallbacks() {
        val exact = artifact("declared", 7, "exact.zip")
        val module = module(
            7,
            artifact("fallback-a", 7, "first.zip"),
            artifact("fallback-b", 7, "second.zip"),
            exact,
        )

        assertSame(exact, module.declaredArtifact())
        assertTrue(module.hasConsistentLatestArtifact)
    }

    @Test fun duplicateExactMatchesUseTheFirstInHistory() {
        val first = artifact("declared", 7, "first.zip")
        val second = artifact("declared", 7, "second.zip")

        assertSame(first, module(7, first, second).declaredArtifact())
        assertSame(second, module(7, second, first).declaredArtifact())
    }

    @Test fun soleFallbackMatchesTheSignedVersionCode() {
        val fallback = artifact("different-name", Long.MIN_VALUE, "matching.zip")
        val module = module(
            Long.MIN_VALUE,
            artifact("declared", 0, "wrong-code.zip"),
            fallback,
            artifact("declared", Long.MAX_VALUE, "larger-code.zip"),
        )

        assertSame(fallback, module.declaredArtifact())
        assertTrue(module.hasConsistentLatestArtifact)
    }

    @Test fun ambiguousFallbacksReturnNoArtifactEvenWhenTheyAreEqual() {
        val candidate = artifact("different-name", 7, "matching.zip")
        val module = module(7, candidate, candidate.copy())

        assertNull(module.declaredArtifact())
        assertFalse(module.hasConsistentLatestArtifact)
    }

    @Test fun emptyHistoryOrDifferentVersionCodesReturnNoArtifact() {
        val differentCode = artifact("declared", 8, "wrong-code.zip")

        assertNull(module(7).declaredArtifact())
        assertNull(module(7, differentCode).declaredArtifact())
    }

    private fun module(code: Long, vararg history: RepositoryModuleVersion) = RepositoryModule(
        sourceId = "source",
        moduleId = "module",
        name = "Module",
        author = "",
        description = "",
        declaredVersion = "declared",
        declaredVersionCode = code,
        versions = history.toList(),
    )

    private fun artifact(name: String, code: Long, file: String) =
        RepositoryModuleVersion(name, code, "https://example.test/$file")
}
