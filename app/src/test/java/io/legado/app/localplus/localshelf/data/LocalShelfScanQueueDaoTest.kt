package io.legado.app.localplus.localshelf.data

import androidx.room.Room
import io.legado.app.localplus.localshelf.domain.LocalShelfScanQueueStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class LocalShelfScanQueueDaoTest {

    private lateinit var db: LocalShelfDatabase
    private lateinit var dao: LocalShelfScanQueueDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            LocalShelfDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.scanQueueDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entry(
        path: String,
        status: String = LocalShelfScanQueueStatus.PENDING,
        depth: Int = path.count { it == '/' } + if (path.isEmpty()) 0 else 1,
        sourceId: String = "s1",
    ) = LocalShelfScanQueueEntry(
        sourceId = sourceId,
        path = path,
        depth = depth,
        status = status,
        updatedAt = 0,
    )

    @Test
    fun resumableListExcludesFinishedDirsAndOrdersShallowFirst() = runBlocking {
        dao.enqueueAll(
            listOf(
                entry("a/b", depth = 2),
                entry("", depth = 0, status = LocalShelfScanQueueStatus.DONE),
                entry("a", depth = 1, status = LocalShelfScanQueueStatus.SCANNING),
                entry("c", depth = 1, status = LocalShelfScanQueueStatus.ERROR),
                entry("d", depth = 1),
            )
        )
        val resumable = dao.loadResumable("s1")
        // done 的根与 error 的 c 不返回；a/b 仍 pending，但排在浅层之后。
        assertEquals(listOf("a", "d", "a/b"), resumable.map { it.path })
    }

    @Test
    fun enqueueDoesNotDowngradeAnAlreadyDoneDir() = runBlocking {
        dao.enqueueAll(listOf(entry("a", status = LocalShelfScanQueueStatus.DONE)))
        dao.enqueueAll(listOf(entry("a", status = LocalShelfScanQueueStatus.PENDING)))
        assertEquals(LocalShelfScanQueueStatus.DONE, dao.listAll("s1").single().status)
    }

    @Test
    fun statusMovesThroughScanningToDone() = runBlocking {
        dao.enqueueAll(listOf(entry("")))
        assertEquals(1, dao.updateStatus("s1", "", LocalShelfScanQueueStatus.SCANNING, 10))
        assertEquals(1, dao.updateStatus("s1", "", LocalShelfScanQueueStatus.DONE, 20))
        val row = dao.listAll("s1").single()
        assertEquals(LocalShelfScanQueueStatus.DONE, row.status)
        assertEquals(20, row.updatedAt)
        assertTrue(dao.loadResumable("s1").isEmpty())
    }

    @Test
    fun updateStatusOnMissingRowIsANoOp() = runBlocking {
        assertEquals(0, dao.updateStatus("s1", "ghost", LocalShelfScanQueueStatus.DONE, 1))
        assertTrue(dao.listAll("s1").isEmpty())
    }

    @Test
    fun clearSourceKeepsOtherSources() = runBlocking {
        dao.enqueueAll(
            listOf(
                entry("a", sourceId = "s1"),
                entry("b", sourceId = "s2"),
            )
        )
        assertEquals(1, dao.clearSource("s1"))
        assertTrue(dao.listAll("s1").isEmpty())
        assertEquals(listOf("b"), dao.listAll("s2").map { it.path })
    }
}
