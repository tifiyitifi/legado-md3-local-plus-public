package io.legado.app.localplus.localshelf.data

import android.app.Application
import androidx.room.Room
import io.legado.app.data.entities.Book
import io.legado.app.help.config.AppConfigStore
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfSource
import io.legado.app.localplus.localshelf.domain.LocalSourceKind
import io.legado.app.localplus.localshelf.settings.LocalShelfSourceRepository
import io.legado.app.support.InMemoryAppDatabaseFixture
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import splitties.init.injectAsAppCtx
import java.io.File

/**
 * 进入目录时的单层补列只是懒加载，不是可暂停/取消的整源扫描。
 *
 * 回归：`syncDirectory()` 曾复用 `scanDir()` 的进度上报，把共享状态置成
 * `running = true` 后再也没有恢复，界面会永久显示“正在扫描 <当前目录>”。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class LocalShelfScannerLazySyncTest {

    private lateinit var indexDb: LocalShelfDatabase
    private lateinit var appDbFixture: InMemoryAppDatabaseFixture
    private lateinit var source: LocalShelfSource
    private lateinit var root: File
    private lateinit var scanner: LocalShelfScanner

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication().also {
            it.injectAsAppCtx()
            AppConfigStore.init(it)
        }
        indexDb = Room.inMemoryDatabaseBuilder(app, LocalShelfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        appDbFixture = InMemoryAppDatabaseFixture(app)
        root = File(app.cacheDir, "local-shelf-lazy-${System.nanoTime()}").apply { mkdirs() }
        root.resolve("book.txt").writeText("第1章 测试\n正文")
        source = LocalShelfSource(
            displayName = "test",
            location = root.absolutePath,
            kind = LocalSourceKind.FILE_PATH,
        )
        scanner = LocalShelfScanner(
            db = indexDb,
            dao = indexDb.entryDao(),
            queueDao = indexDb.scanQueueDao(),
            sourceRepository = LocalShelfSourceRepository(),
            aggregates = LocalShelfAggregates(indexDb.entryDao()),
            binder = LocalShelfBookBinder(appDbFixture.database),
            invalidation = LocalShelfIndexInvalidation(),
        )
    }

    @After
    fun tearDown() {
        appDbFixture.close()
        indexDb.close()
        root.deleteRecursively()
    }

    @Test
    fun lazyDirectorySyncNeverPublishesRunningScan() = runBlocking {
        scanner.syncDirectory(source, "")

        withTimeout(5_000) {
            scanner.state.first { it.version > 0 }
        }

        val state = scanner.state.value
        assertFalse("懒加载结束后仍在 running", state.running)
        assertEquals("懒加载不应写 currentPath", "", state.currentPath)

        val rows = indexDb.entryDao().listRootChildren(source.id)
        assertTrue("懒加载应写入索引", rows.any { it.name == "book.txt" })
        assertEquals(LocalEntryKind.BOOK.name, rows.first { it.name == "book.txt" }.kind)
    }

    @Test
    fun renameMigratesMaterializedBookAndDoesNotReuseStaleRow() = runBlocking {
        val mtime = 1_700_000_000_000L
        root.resolve("book.txt").setLastModified(mtime)
        scanner.syncDirectory(source, "")
        withTimeout(5_000) {
            scanner.state.first { it.version > 0 }
        }

        val dao = indexDb.entryDao()
        val oldDoc = LocalShelfSaf.resolve(source, "book.txt")!!
        val oldBookUrl = oldDoc.toString()
        dao.updateBookUrl(source.id, "book.txt", oldBookUrl)
        appDbFixture.database.bookDao.insert(
            Book(bookUrl = oldBookUrl, name = "book", originName = "book.txt"),
        )

        val versionBeforeRename = scanner.state.value.version
        val renamed = root.resolve("book-renamed.txt")
        assertTrue("测试文件应可改名", root.resolve("book.txt").renameTo(renamed))
        renamed.setLastModified(mtime)
        scanner.syncDirectory(source, "")
        withTimeout(5_000) {
            scanner.state.first { it.version > versionBeforeRename }
        }

        val rows = dao.listRootChildren(source.id)
        assertTrue("改名后旧路径不应保留", rows.none { it.path == "book.txt" })
        val newRow = rows.first { it.path == "book-renamed.txt" }
        assertNotNull("改名后的索引应沿用 Book", newRow.bookUrl)
        assertNotEquals(oldBookUrl, newRow.bookUrl)
        assertNotNull(appDbFixture.database.bookDao.getBook(newRow.bookUrl!!))
        assertEquals(null, appDbFixture.database.bookDao.getBook(oldBookUrl))
    }
}
