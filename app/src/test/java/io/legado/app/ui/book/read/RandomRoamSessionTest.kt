package io.legado.app.ui.book.read

import io.legado.app.feature.reader.core.random.RandomRoamFadeEffect
import io.legado.app.feature.reader.core.random.RandomRoamPadAppearance
import io.legado.app.feature.reader.core.random.RandomRoamScope
import io.legado.app.feature.reader.core.random.RandomRoamStop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomRoamSessionTest {

    private class FakeSettings(
        override val historyLimit: Int = 100,
        initialSlots: String = "",
        initialAppearance: String = "",
    ) : RandomRoamSettingsSource {
        override val padSlotsFlow = MutableStateFlow(initialSlots)
        override val initialPadSlots: String
            get() = padSlotsFlow.value
        var savedSlots: String? = null
        override suspend fun savePadSlots(slots: String) {
            savedSlots = slots
            padSlotsFlow.value = slots
        }

        override val padAppearanceFlow = MutableStateFlow(initialAppearance)
        override val initialPadAppearance: String
            get() = padAppearanceFlow.value
        var savedAppearance: String? = null
        override suspend fun savePadAppearance(appearance: String) {
            savedAppearance = appearance
            padAppearanceFlow.value = appearance
        }
    }

    private fun session(
        settings: FakeSettings = FakeSettings(),
        clock: () -> Long = { System.nanoTime() / 1_000_000L },
    ) = RandomRoamSession(settings, clock)

    private fun stop(
        chapter: Int,
        scope: RandomRoamScope = RandomRoamScope.Bookshelf,
        book: String = "book-a",
    ) = RandomRoamStop(
        bookUrl = book,
        bookName = book,
        chapterIndex = chapter,
        chapterPos = 0,
        chapterTitle = "Chapter $chapter",
        chapterCount = 10,
        createdAt = chapter.toLong(),
        scope = scope,
    )

    @Test
    fun `first open accepts the entry scope`() {
        val session = session()

        session.setScopeFromEntry(RandomRoamScope.LocalShelf, "book-a")

        assertEquals(RandomRoamScope.LocalShelf, session.state.value.scope)
    }

    @Test
    fun `same book and entry keeps a manual scope on configuration rerun`() {
        val session = session()
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")
        session.setScope(RandomRoamScope.LocalShelf)

        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")

        assertEquals(RandomRoamScope.LocalShelf, session.state.value.scope)
    }

    @Test
    fun `same book from another entry accepts the new entry scope`() {
        val session = session()
        session.setScopeFromEntry(RandomRoamScope.LocalShelf, "book-a")
        session.setScope(RandomRoamScope.LocalAndBookshelf)

        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")

        assertEquals(RandomRoamScope.Bookshelf, session.state.value.scope)
    }

    @Test
    fun `cross book roam handoff keeps the target scope`() {
        val session = session()
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")
        session.setScope(RandomRoamScope.LocalShelf)

        session.markRoamNavigation()
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-b")

        assertEquals(RandomRoamScope.LocalShelf, session.state.value.scope)
    }

    @Test
    fun `closing the panel does not clear the manual scope`() {
        val session = session()
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")
        session.setScope(RandomRoamScope.LocalShelf)
        session.close()

        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")

        assertEquals(RandomRoamScope.LocalShelf, session.state.value.scope)
    }

    @Test
    fun `reader exit clears manual scope so the next open reinitializes`() {
        val session = session()
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")
        session.setScope(RandomRoamScope.LocalShelf)
        val generation = session.currentGeneration()

        session.closeIfGeneration(generation)
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")

        assertEquals(RandomRoamScope.Bookshelf, session.state.value.scope)
    }

    @Test
    fun `reader exit ignores a stale generation`() {
        val session = session()
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")
        session.setScope(RandomRoamScope.LocalShelf)
        val stale = session.currentGeneration()
        session.markRoamNavigation()

        session.closeIfGeneration(stale)

        assertEquals(RandomRoamScope.LocalShelf, session.state.value.scope)
        assertTrue(session.state.value.pendingOpen)
    }

    @Test
    fun `fresh cross book handoff still opens the pad`() {
        var now = 1_000L
        val session = session(clock = { now })
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")
        session.markRoamNavigation()
        now += 500L

        session.consumeRoamNavigation()

        assertFalse(session.state.value.pendingOpen)
        assertTrue(session.state.value.open)
    }

    @Test
    fun `stale cross book handoff is discarded instead of reopening`() {
        var now = 1_000L
        val session = session(clock = { now })
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")
        session.setScope(RandomRoamScope.LocalShelf)
        session.markRoamNavigation()
        now += 30_001L

        session.consumeRoamNavigation()

        assertFalse(session.state.value.pendingOpen)
        assertFalse(session.state.value.open)
        // 过期交接不能继续污染下一本书的范围。
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-b")
        assertEquals(RandomRoamScope.Bookshelf, session.state.value.scope)
    }

    @Test
    fun `open clears a pending handoff scope`() {
        val session = session()
        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-a")
        session.setScope(RandomRoamScope.LocalShelf)
        session.markRoamNavigation()
        session.open()

        session.setScopeFromEntry(RandomRoamScope.Bookshelf, "book-b")

        assertEquals(RandomRoamScope.Bookshelf, session.state.value.scope)
    }

    @Test
    fun `recording a random stop adopts its scope`() {
        val session = session()

        session.recordRandom(stop(1, scope = RandomRoamScope.LocalShelf))

        assertEquals(RandomRoamScope.LocalShelf, session.state.value.scope)
        assertEquals(1, session.state.value.entries.size)
        assertEquals(0, session.state.value.cursor)
    }

    @Test
    fun `external pad layout changes are applied`() {
        val settings = FakeSettings()
        val session = session(settings)
        val changed = session.state.value.padLayout.withSlot(
            8,
            io.legado.app.feature.reader.core.random.RandomRoamPadAction.ReaderMenu("catalog"),
        )

        settings.padSlotsFlow.value =
            io.legado.app.feature.reader.core.random.RandomRoamPadLayout.encode(changed)

        val deadline = System.currentTimeMillis() + 2_000
        while (session.state.value.padLayout != changed && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertEquals(changed, session.state.value.padLayout)
    }

    @Test
    fun `history navigation restores the stop scope`() {
        val session = session()
        session.recordRandom(stop(1, scope = RandomRoamScope.Bookshelf))
        session.recordRandom(stop(2, scope = RandomRoamScope.LocalShelf))

        session.previous()

        assertEquals(RandomRoamScope.Bookshelf, session.state.value.scope)
    }

    @Test
    fun `pad layout is persisted through the settings source`() = runBlocking {
        val settings = FakeSettings()
        val session = session(settings)
        val layout = session.state.value.padLayout

        session.setPadLayout(layout)

        // 持久化是异步的；等待写任务把值交给 fake。
        val deadline = System.currentTimeMillis() + 2_000
        while (settings.savedSlots == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertTrue(settings.savedSlots != null)
    }

    @Test
    fun `directory resolution state is reset when the book changes`() {
        val session = session()
        session.setScopeFromEntry(RandomRoamScope.LocalShelf, "book-a")
        session.setBookDirectory(
            RandomRoamScope.LocalDirectory("s1", "novels/a", recursive = true),
        )
        assertTrue(session.state.value.bookDirectoryResolved)

        session.setScopeFromEntry(RandomRoamScope.LocalShelf, "book-b")

        assertFalse(session.state.value.bookDirectoryResolved)
        assertNull(session.state.value.bookDirectory)
    }

    @Test
    fun `pad appearance is loaded and persisted through the settings source`() = runBlocking {
        val stored = RandomRoamPadAppearance(
            autoFadeTargetAlpha = 0.5f,
            startDelaySeconds = 4,
            autoFadeEffect = RandomRoamFadeEffect.Instant,
            autoFadeDurationSeconds = 2,
            autoCollapseEnabled = true,
        )
        val settings = FakeSettings(initialAppearance = RandomRoamPadAppearance.encode(stored))
        val session = session(settings)
        assertEquals(stored, session.state.value.padAppearance)

        val changed = stored.copy(autoFadeTargetAlpha = 0.2f)
        session.setPadAppearance(changed)

        // 持久化是异步的；等待写任务把值交给 fake，再等收集器回写会话。
        val deadline = System.currentTimeMillis() + 2_000
        while (settings.savedAppearance == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        while (
            session.state.value.padAppearance != changed &&
            System.currentTimeMillis() < deadline
        ) {
            Thread.sleep(10)
        }
        assertEquals(changed, session.state.value.padAppearance)
        assertEquals(changed, RandomRoamPadAppearance.fromStorage(settings.savedAppearance))
    }
}
