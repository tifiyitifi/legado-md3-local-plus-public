package io.legado.app.domain.usecase

import io.legado.app.domain.gateway.BookSourceCallbackGateway
import io.legado.app.domain.gateway.LocalBookGateway
import io.legado.app.domain.gateway.LocalShelfBookIndexGateway
import io.legado.app.domain.model.BookGroupAssignment
import io.legado.app.domain.model.CacheableBook
import io.legado.app.domain.model.DeletableBook
import io.legado.app.domain.repository.BookDomainRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class DeleteBooksUseCaseTest {

    private class FakeBookRepository(
        private val books: List<DeletableBook>,
    ) : BookDomainRepository {
        val deletedBooks = mutableSetOf<String>()
        val deletedChapters = mutableSetOf<String>()

        override fun flowSeriesCovers(): Flow<Map<String, String>> = emptyFlow()
        override suspend fun getCacheableBooks(bookUrls: Set<String>): List<CacheableBook> = emptyList()
        override suspend fun getDeletableBooks(bookUrls: Set<String>): List<DeletableBook> =
            books.filter { it.bookUrl in bookUrls }
        override suspend fun getBookGroupAssignments(bookUrls: Set<String>): List<BookGroupAssignment> =
            emptyList()
        override suspend fun updateBookGroups(assignments: List<BookGroupAssignment>) = Unit
        override suspend fun removeGroupFromBooks(groupId: Long) = Unit
        override suspend fun deleteBooks(bookUrls: Set<String>) {
            deletedBooks += bookUrls
        }
        override suspend fun deleteChaptersByBook(bookUrl: String) {
            deletedChapters += bookUrl
        }
        override suspend fun getSeriesNames(): List<String> = emptyList()
        override suspend fun getMaxSeriesOrder(seriesName: String): Int = 0
        override suspend fun assignSeries(bookUrls: List<String>, seriesName: String, startOrder: Int) = Unit
        override suspend fun ensureSeries(seriesName: String) = Unit
        override suspend fun setSeriesCover(seriesName: String, cover: String?) = Unit
        override suspend fun renameSeries(oldName: String, newName: String) = Unit
        override suspend fun dissolveSeries(seriesName: String) = Unit
        override suspend fun removeBooksFromSeries(bookUrls: Set<String>) = Unit
    }

    private class FakeLocalBookGateway(
        private val result: Boolean,
    ) : LocalBookGateway {
        val calls = mutableListOf<Pair<String, Boolean>>()
        override suspend fun deleteBook(bookUrl: String, deleteOriginal: Boolean): Boolean {
            calls += bookUrl to deleteOriginal
            return result
        }
    }

    private class FakeBookSourceCallback : BookSourceCallbackGateway {
        override suspend fun onDeleteFromShelf(bookUrl: String) = Unit
    }

    private class FakeIndexGateway : LocalShelfBookIndexGateway {
        val removed = mutableListOf<String>()
        override suspend fun isIndexedBook(bookUrl: String): Boolean = false
        override suspend fun onBookRemoved(
            bookUrl: String,
            deleteOriginal: Boolean,
            sourceIsBookUrl: Boolean,
        ) {
            removed += bookUrl
        }
    }

    @Test
    fun `original delete failure keeps the local shelf index entry`() = runBlocking {
        val book = DeletableBook("content://book/a", "local", isLocal = true)
        val repository = FakeBookRepository(listOf(book))
        val localBook = FakeLocalBookGateway(result = false)
        val index = FakeIndexGateway()
        val useCase = DeleteBooksUseCase(
            repository,
            localBook,
            FakeBookSourceCallback(),
            index,
        )

        val deleted = useCase.execute(setOf(book.bookUrl), deleteOriginal = true)

        assertEquals(listOf(book.bookUrl), deleted)
        assertEquals(listOf(book.bookUrl to true), localBook.calls)
        assertTrue("Book 行仍按现有语义删除", book.bookUrl in repository.deletedBooks)
        assertTrue(index.removed.isEmpty())
    }

    @Test
    fun `successful original delete still syncs the local shelf index`() = runBlocking {
        val book = DeletableBook("content://book/a", "local", isLocal = true)
        val repository = FakeBookRepository(listOf(book))
        val index = FakeIndexGateway()
        val useCase = DeleteBooksUseCase(
            repository,
            FakeLocalBookGateway(result = true),
            FakeBookSourceCallback(),
            index,
        )

        useCase.execute(setOf(book.bookUrl), deleteOriginal = true)

        assertEquals(listOf(book.bookUrl), index.removed)
    }

    @Test
    fun `remove from shelf does not require original file deletion`() = runBlocking {
        val book = DeletableBook("content://book/a", "local", isLocal = true)
        val repository = FakeBookRepository(listOf(book))
        val localBook = FakeLocalBookGateway(result = false)
        val index = FakeIndexGateway()
        val useCase = DeleteBooksUseCase(
            repository,
            localBook,
            FakeBookSourceCallback(),
            index,
        )

        useCase.execute(setOf(book.bookUrl), deleteOriginal = false)

        assertEquals(listOf(book.bookUrl to false), localBook.calls)
        assertEquals(listOf(book.bookUrl), index.removed)
    }
}
