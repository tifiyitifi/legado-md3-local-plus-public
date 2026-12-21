package io.legado.app.localplus.localshelf.data

import io.legado.app.localplus.localshelf.domain.LocalRename
import io.legado.app.localplus.localshelf.domain.LocalScanPlan
import io.legado.app.localplus.localshelf.domain.LocalScannedChild
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfIndexInvalidationTest {

    private var now = 1_000L
    private val invalidation = LocalShelfIndexInvalidation { now }

    @Test
    fun `marker only blocks scans that started before the invalidation`() {
        now = 1_050L
        invalidation.invalidate("s1", "novels/a.txt")

        assertTrue(invalidation.isInvalidated("s1", "novels/a.txt", scanStartedAt = 1_000L))
        assertFalse(invalidation.isInvalidated("s1", "novels/a.txt", scanStartedAt = 1_050L))
        assertFalse(invalidation.isInvalidated("s1", "novels/a.txt", scanStartedAt = 1_100L))
    }

    @Test
    fun `subtree invalidation matches children but not siblings`() {
        invalidation.invalidateSubtree("s1", "novels/author")

        assertTrue(
            invalidation.isInvalidated("s1", "novels/author/book.txt", scanStartedAt = 0L),
        )
        assertTrue(
            invalidation.isInvalidated("s1", "novels/author/deep/book.txt", scanStartedAt = 0L),
        )
        assertFalse(
            invalidation.isInvalidated("s1", "novels/other/book.txt", scanStartedAt = 0L),
        )
    }

    @Test
    fun `source root invalidation blocks every path in that source`() {
        invalidation.invalidateSubtree("s1", "")

        assertTrue(invalidation.isInvalidated("s1", "a.txt", scanStartedAt = 0L))
        assertTrue(invalidation.isInvalidated("s1", "dir/a.txt", scanStartedAt = 0L))
        assertFalse(invalidation.isInvalidated("s2", "a.txt", scanStartedAt = 0L))
    }

    @Test
    fun `clear source forgets only that source`() {
        invalidation.invalidate("s1", "a.txt")
        invalidation.invalidate("s2", "a.txt")

        invalidation.clearSource("s1")

        assertFalse(invalidation.isInvalidated("s1", "a.txt", scanStartedAt = 0L))
        assertTrue(invalidation.isInvalidated("s2", "a.txt", scanStartedAt = 0L))
    }

    @Test
    fun `scan plan drops invalidated upserts and renames but keeps missing rows`() {
        val upsert = child("novels/a.txt")
        val rename = LocalRename(
            oldPath = "novels/old.txt",
            oldName = "old.txt",
            newPath = "novels/new.txt",
            newName = "new.txt",
        )
        val plan = LocalScanPlan(
            upserts = listOf(upsert),
            missingFiles = listOf("novels/deleted.txt"),
            missingDirs = listOf("novels/gone"),
            renames = listOf(rename),
        )
        invalidation.invalidate("s1", "novels/a.txt")
        invalidation.invalidate("s1", "novels/new.txt")

        val filtered = plan.excludeScanStartInvalidations("s1", 0L, invalidation)

        assertTrue(filtered.upserts.isEmpty())
        assertTrue(filtered.renames.isEmpty())
        assertEquals(listOf("novels/deleted.txt"), filtered.missingFiles)
        assertEquals(listOf("novels/gone"), filtered.missingDirs)
    }

    @Test
    fun `plan from a scan started after the delete is untouched`() {
        invalidation.invalidate("s1", "novels/a.txt")
        val plan = LocalScanPlan(
            upserts = listOf(child("novels/a.txt")),
            missingFiles = emptyList(),
            missingDirs = emptyList(),
        )

        val filtered = plan.excludeScanStartInvalidations("s1", now, invalidation)

        assertEquals(plan, filtered)
    }

    private fun child(path: String) = LocalScannedChild(
        path = path,
        name = path.substringAfterLast('/'),
        kind = LocalEntryKind.BOOK,
        size = 1L,
        modifiedAt = 1L,
        format = "TXT",
    )
}
