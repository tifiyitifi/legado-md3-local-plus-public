package io.legado.app.ui.book.read

import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RandomReadingTargetPickerTest {

    private val book = Book(
        bookUrl = "book",
        name = "Book",
        author = "Author",
        wordCount = "1000",
    )

    @Test
    fun `empty chapter list has no target`() {
        assertNull(RandomReadingTargetPicker.pick(book, emptyList()))
    }

    @Test
    fun `volume chapters are never picked`() {
        val chapters = listOf(
            BookChapter(bookUrl = "book", url = "v", index = 0, isVolume = true, wordCount = "9999"),
            BookChapter(bookUrl = "book", url = "c1", index = 1, wordCount = "100"),
        )

        repeat(50) { seed ->
            val target = requireNotNull(
                RandomReadingTargetPicker.pick(book, chapters, Random(seed))
            )
            assertEquals(1, target.chapterIndex)
        }
    }

    @Test
    fun `locked chapters are skipped when a readable chapter exists`() {
        val chapters = listOf(
            BookChapter(bookUrl = "book", url = "vip", index = 0, wordCount = "100", isVip = true),
            BookChapter(bookUrl = "book", url = "free", index = 1, wordCount = "100"),
        )

        repeat(50) { seed ->
            val target = requireNotNull(
                RandomReadingTargetPicker.pick(book, chapters, Random(seed))
            )
            assertEquals(1, target.chapterIndex)
        }
    }

    @Test
    fun `all locked chapters still produce a target`() {
        val chapters = listOf(
            BookChapter(bookUrl = "book", url = "vip1", index = 0, wordCount = "100", isVip = true),
            BookChapter(bookUrl = "book", url = "vip2", index = 1, wordCount = "100", isVip = true),
        )

        assertNotNull(RandomReadingTargetPicker.pick(book, chapters, Random(1)))
    }

    @Test
    fun `longer chapters win the weighted draw`() {
        val chapters = listOf(
            BookChapter(bookUrl = "book", url = "short", index = 0, wordCount = "10"),
            BookChapter(bookUrl = "book", url = "long", index = 1, wordCount = "990"),
        )
        var longCount = 0
        repeat(200) { seed ->
            if (RandomReadingTargetPicker.pick(book, chapters, Random(seed))?.chapterIndex == 1) {
                longCount++
            }
        }

        assertTrue("long chapter picked $longCount/200", longCount > 150)
    }

    @Test
    fun `position stays inside the known chapter length`() {
        val chapters = listOf(
            BookChapter(bookUrl = "book", url = "c", index = 0, wordCount = "100"),
        )
        val positions = mutableSetOf<Int>()

        repeat(100) { seed ->
            val target = requireNotNull(
                RandomReadingTargetPicker.pick(book, chapters, Random(seed))
            )
            assertTrue(target.chapterPos in 0..99)
            positions += target.chapterPos
        }

        assertTrue("random positions should vary", positions.size > 10)
    }

    @Test
    fun `unknown word count falls back to a random position`() {
        val chapters = listOf(
            BookChapter(bookUrl = "book", url = "c", index = 0),
        )

        val positions = mutableSetOf<Int>()
        repeat(100) { seed ->
            val target = requireNotNull(
                RandomReadingTargetPicker.pick(book, chapters, Random(seed))
            )
            assertTrue(target.chapterPos >= 0)
            positions += target.chapterPos
        }

        assertTrue(positions.size > 10)
    }
}
