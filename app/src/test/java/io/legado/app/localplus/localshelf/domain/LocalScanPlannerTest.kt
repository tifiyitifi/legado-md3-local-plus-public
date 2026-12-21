package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalScanPlannerTest {

    private fun file(
        path: String,
        name: String = path.substringAfterLast('/'),
        size: Long = 10,
        modifiedAt: Long = 1,
        format: String? = "EPUB",
    ) = LocalScannedChild(
        path = path,
        name = name,
        kind = LocalEntryKind.BOOK,
        size = size,
        modifiedAt = modifiedAt,
        format = format,
    )

    private fun dir(path: String) = LocalScannedChild(
        path = path,
        name = path.substringAfterLast('/'),
        kind = LocalEntryKind.DIR,
        size = 0,
        modifiedAt = 0,
        format = null,
    )

    private fun existing(
        child: LocalScannedChild,
        isPresent: Boolean = true,
    ) = LocalExistingChild(
        path = child.path,
        name = child.name,
        kind = child.kind,
        size = child.size,
        modifiedAt = child.modifiedAt,
        format = child.format,
        isPresent = isPresent,
    )

    @Test
    fun recursiveSourceKeepsNestedChildren() {
        // 递归扫描只是把每个目录的 listing 依次送进 planner；嵌套项由 scanner 递归传入。
        val plan = planLocalScan(
            existing = emptyList(),
            fresh = listOf(dir("SciFi"), file("SciFi/Three-Body.epub")),
        )
        assertEquals(
            setOf("SciFi", "SciFi/Three-Body.epub"),
            plan.upserts.map { it.path }.toSet(),
        )
        assertTrue(plan.missingDirs.isEmpty())
    }

    @Test
    fun nonRecursiveSourceOnlySeesDirectChildren() {
        val plan = planLocalScan(
            existing = emptyList(),
            fresh = listOf(file("Three-Body.epub")),
        )
        assertEquals(listOf("Three-Body.epub"), plan.upserts.map { it.path })
        assertTrue(plan.upserts.none { it.path.contains('/') })
    }

    @Test
    fun missingFileBecomesAbsent() {
        val row = file("Three-Body.epub")
        val plan = planLocalScan(
            existing = listOf(existing(row)),
            fresh = emptyList(),
        )
        assertEquals(listOf("Three-Body.epub"), plan.missingFiles)
        assertTrue(plan.missingDirs.isEmpty())
        assertTrue(plan.upserts.isEmpty())
    }

    @Test
    fun failedListingDoesNotPlanDeletes() {
        val row = file("Three-Body.epub")
        val plan = planLocalScan(
            listingSucceeded = false,
            existing = listOf(existing(row)),
            fresh = emptyList(),
        )
        assertNull(plan)
    }

    @Test
    fun unchangedFileIsNotRewritten() {
        val row = file("Three-Body.epub")
        val plan = planLocalScan(
            existing = listOf(existing(row)),
            fresh = listOf(row),
        )
        assertTrue(plan.upserts.isEmpty())
        assertTrue(plan.missingFiles.isEmpty())
    }

    @Test
    fun changedFileAndTypeChangeAreUpserted() {
        val oldFile = file("Book.epub", size = 10)
        val newFile = file("Book.epub", size = 11)
        val typeChange = dir("Book.epub")

        val changed = planLocalScan(listOf(existing(oldFile)), listOf(newFile))
        assertEquals(listOf("Book.epub"), changed.upserts.map { it.path })

        val replaced = planLocalScan(listOf(existing(oldFile)), listOf(typeChange))
        assertEquals(listOf("Book.epub"), replaced.upserts.map { it.path })
        assertTrue(replaced.missingFiles.isEmpty())
    }

    @Test
    fun removedDirectoryIsReportedForSubtreeSoftDelete() {
        val oldDir = dir("SciFi")
        val plan = planLocalScan(listOf(existing(oldDir)), emptyList())
        assertEquals(listOf("SciFi"), plan.missingDirs)
        assertTrue(plan.missingFiles.isEmpty())
    }

    @Test
    fun renamedFileKeepsIdentityInsteadOfMissingAndNew() {
        val old = file("Three-Body.epub", size = 42, modifiedAt = 7)
        val renamed = file("Three-Body-Vol1.epub", size = 42, modifiedAt = 7)
        val plan = planLocalScan(listOf(existing(old)), listOf(renamed))
        assertEquals(
            listOf(
                LocalRename(
                    oldPath = "Three-Body.epub",
                    oldName = "Three-Body.epub",
                    newPath = "Three-Body-Vol1.epub",
                    newName = "Three-Body-Vol1.epub",
                )
            ),
            plan.renames,
        )
        assertTrue(plan.upserts.isEmpty())
        assertTrue(plan.missingFiles.isEmpty())
    }

    @Test
    fun differentSignatureIsNotTreatedAsRename() {
        val old = file("A.epub", size = 42, modifiedAt = 7)
        val differentSize = file("B.epub", size = 43, modifiedAt = 7)
        val differentTime = file("C.epub", size = 42, modifiedAt = 8)
        val plan = planLocalScan(listOf(existing(old)), listOf(differentSize, differentTime))
        assertTrue(plan.renames.isEmpty())
        assertEquals(listOf("A.epub"), plan.missingFiles)
        assertEquals(setOf("B.epub", "C.epub"), plan.upserts.map { it.path }.toSet())
    }

    @Test
    fun missingModifiedTimeDisablesRenamePairing() {
        // provider 不提供 mtime 时不能只凭 size+format 猜测，否则同尺寸的两本书会被错配。
        val old = file("A.epub", size = 42, modifiedAt = 0)
        val plan = planLocalScan(
            listOf(existing(old)),
            listOf(file("B.epub", size = 42, modifiedAt = 0)),
        )
        assertTrue(plan.renames.isEmpty())
        assertEquals(listOf("A.epub"), plan.missingFiles)
    }

    @Test
    fun directoriesAreNeverPairedAsFileRenames() {
        val plan = planLocalScan(listOf(existing(dir("A"))), listOf(dir("B")))
        assertTrue(plan.renames.isEmpty())
        assertEquals(listOf("A"), plan.missingDirs)
        assertEquals(listOf("B"), plan.upserts.map { it.path })
    }

    @Test
    fun staleRowDoesNotStealIdentityFromNewFile() {
        // 上一轮已标记失效的 A，和本轮新出现的同尺寸/同 mtime 文件 B，不能被当成改名。
        val old = file("A.epub", size = 42, modifiedAt = 7)
        val fresh = file("B.epub", size = 42, modifiedAt = 7)
        val plan = planLocalScan(
            existing = listOf(existing(old, isPresent = false)),
            fresh = listOf(fresh),
        )
        assertTrue(plan.renames.isEmpty())
        assertTrue("B 必须作为新文件写入", plan.upserts.any { it.path == "B.epub" })
        assertTrue("失效的 A 不需要再次标记", plan.missingFiles.isEmpty())
    }

    @Test
    fun detectedMangaDirectoryKeepsItsKindWhenRescannedAsDir() {
        assertEquals(
            LocalEntryKind.MANGA_DIR.name,
            effectiveEntryKind(LocalEntryKind.MANGA_DIR.name, LocalEntryKind.DIR),
        )
        assertEquals(
            LocalEntryKind.DIR.name,
            effectiveEntryKind(LocalEntryKind.DIR.name, LocalEntryKind.DIR),
        )
        assertEquals(
            LocalEntryKind.BOOK.name,
            effectiveEntryKind(LocalEntryKind.MANGA_DIR.name, LocalEntryKind.BOOK),
        )
    }

    @Test
    fun renamePairsAreOneToOne() {
        val a = file("a.epub", size = 5, modifiedAt = 3)
        val b = file("b.epub", size = 5, modifiedAt = 3)
        val plan = planLocalScan(
            listOf(existing(a), existing(b)),
            listOf(
                file("c.epub", size = 5, modifiedAt = 3),
                file("d.epub", size = 5, modifiedAt = 3),
            ),
        )
        assertEquals(2, plan.renames.size)
        assertEquals(setOf("a.epub", "b.epub"), plan.renames.map { it.oldPath }.toSet())
        assertEquals(setOf("c.epub", "d.epub"), plan.renames.map { it.newPath }.toSet())
        assertTrue(plan.upserts.isEmpty())
        assertTrue(plan.missingFiles.isEmpty())
    }
}
