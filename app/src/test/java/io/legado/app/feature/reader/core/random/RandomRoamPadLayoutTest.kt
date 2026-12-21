package io.legado.app.feature.reader.core.random

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomRoamPadLayoutTest {

    @Test
    fun `default layout keeps the requested order and fills the last slot`() {
        val layout = RandomRoamPadLayout.Default

        assertEquals(9, layout.slots.size)
        assertEquals(RandomRoamPadAction.ThisBook, layout.actionAt(0))
        assertEquals(RandomRoamPadAction.ShelfRandom, layout.actionAt(1))
        assertEquals(RandomRoamPadAction.Close, layout.actionAt(2))
        assertEquals(RandomRoamPadAction.Previous, layout.actionAt(3))
        assertEquals(RandomRoamPadAction.Next, layout.actionAt(4))
        assertEquals(RandomRoamPadAction.History, layout.actionAt(5))
        assertEquals(RandomRoamPadAction.Settings, layout.actionAt(6))
        assertEquals(RandomRoamPadAction.Scope, layout.actionAt(7))
        assertEquals(RandomRoamPadAction.DirectBlock, layout.actionAt(8))
    }

    @Test
    fun `safe repairs missing required actions`() {
        val layout = RandomRoamPadLayout.safe(List(9) { null })

        assertTrue(layout.actions.any { it.isRandomAction })
        assertTrue(layout.actions.contains(RandomRoamPadAction.Close))
        assertTrue(layout.actions.contains(RandomRoamPadAction.Settings))
    }

    @Test
    fun `safe does not add this-book when shelf random already exists`() {
        val layout = RandomRoamPadLayout.safe(
            listOf(RandomRoamPadAction.ShelfRandom) + List(8) { null },
        )

        assertFalse(layout.actions.contains(RandomRoamPadAction.ThisBook))
        assertTrue(layout.actions.contains(RandomRoamPadAction.ShelfRandom))
    }

    @Test
    fun `required actions cannot be cleared`() {
        val layout = RandomRoamPadLayout.Default
        val closeIndex = layout.slots.indexOf(RandomRoamPadAction.Close)
        val settingsIndex = layout.slots.indexOf(RandomRoamPadAction.Settings)

        assertFalse(layout.canClear(closeIndex))
        assertFalse(layout.canClear(settingsIndex))
        assertEquals(layout, layout.withSlot(closeIndex, null))
        assertEquals(layout, layout.withSlot(settingsIndex, null))
    }

    @Test
    fun `the last random action cannot be cleared`() {
        val layout = RandomRoamPadLayout.safe(
            listOf(
                RandomRoamPadAction.ThisBook,
                RandomRoamPadAction.Close,
                RandomRoamPadAction.Settings,
            ) + List(6) { null },
        )
        val index = layout.slots.indexOf(RandomRoamPadAction.ThisBook)

        assertFalse(layout.canClear(index))
        assertEquals(layout, layout.withSlot(index, null))
    }

    @Test
    fun `encoding keeps the full layout including reader menu actions`() {
        val layout = RandomRoamPadLayout.Default
            .withSlot(8, null)
            .withActionAdded(RandomRoamPadAction.ReaderMenu("catalog"))

        val encoded = RandomRoamPadLayout.encode(layout)
        val decoded = RandomRoamPadLayout.fromStorage(encoded)

        assertEquals(layout, decoded)
        assertEquals(RandomRoamPadAction.ReaderMenu("catalog"), decoded.actionAt(8))
    }

    @Test
    fun `old layout fills an empty last slot with manual collapse`() {
        val legacy = "this_book;shelf_random;close;previous;next;history;settings;scope;-"

        val decoded = RandomRoamPadLayout.fromStorage(legacy)

        assertEquals(RandomRoamPadAction.DirectBlock, decoded.actionAt(8))
    }

    @Test
    fun `old layout with an occupied last slot is not changed`() {
        val legacy =
            "this_book;shelf_random;close;previous;next;history;settings;scope;menu:search"

        val decoded = RandomRoamPadLayout.fromStorage(legacy)

        assertEquals(RandomRoamPadAction.ReaderMenu("search"), decoded.actionAt(8))
        assertFalse(decoded.actions.contains(RandomRoamPadAction.DirectBlock))
    }

    @Test
    fun `versioned layout keeps a cleared manual collapse slot`() {
        val layout = RandomRoamPadLayout.Default.withSlot(8, null)

        val decoded = RandomRoamPadLayout.fromStorage(RandomRoamPadLayout.encode(layout))

        assertNull(decoded.actionAt(8))
    }

    @Test
    fun `corrupt storage falls back to the default layout`() {
        assertEquals(RandomRoamPadLayout.Default, RandomRoamPadLayout.fromStorage(""))
        assertEquals(RandomRoamPadLayout.Default, RandomRoamPadLayout.fromStorage("bad"))
        assertEquals(
            RandomRoamPadLayout.Default,
            RandomRoamPadLayout.fromStorage("a;b;c"),
        )
    }

    @Test
    fun `adding an existing action is ignored`() {
        val layout = RandomRoamPadLayout.Default

        assertEquals(layout, layout.withActionAdded(RandomRoamPadAction.ThisBook))
    }

    @Test
    fun `full pad refuses to replace a required action and drop another action`() {
        val full = RandomRoamPadLayout.Default.withSlot(
            index = 8,
            action = RandomRoamPadAction.ReaderMenu("search"),
        )
        assertEquals(9, full.actions.size)
        val closeIndex = full.slots.indexOf(RandomRoamPadAction.Close)

        val next = full.withSlot(closeIndex, RandomRoamPadAction.ReaderMenu("theme"))

        assertEquals(full, next)
        assertTrue(next.actions.contains(RandomRoamPadAction.ReaderMenu("search")))
        assertTrue(next.actions.contains(RandomRoamPadAction.Close))
    }

    @Test
    fun `moving a required action re-adds it instead of losing it`() {
        val layout = RandomRoamPadLayout.Default.withSlot(8, null)
        val closeIndex = layout.slots.indexOf(RandomRoamPadAction.Close)
        val next = layout.withSlot(closeIndex, RandomRoamPadAction.ReaderMenu("search"))

        assertNotNull(next.slots.indexOf(RandomRoamPadAction.Close).takeIf { it >= 0 })
        assertTrue(next.actions.contains(RandomRoamPadAction.Close))
        assertTrue(next.actions.contains(RandomRoamPadAction.ReaderMenu("search")))
    }
}
