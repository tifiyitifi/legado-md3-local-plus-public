package io.legado.app.feature.reader.core.random

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RandomRoamScopeCodecTest {

    @Test
    fun `static scopes round trip`() {
        listOf(
            RandomRoamScope.Bookshelf,
            RandomRoamScope.LocalShelf,
            RandomRoamScope.LocalAndBookshelf,
        ).forEach { scope ->
            assertEquals(scope, RandomRoamScopeCodec.decode(RandomRoamScopeCodec.encode(scope)))
        }
    }

    @Test
    fun `directory scope keeps source path recursion and display path`() {
        val scope = RandomRoamScope.LocalDirectory(
            sourceId = "source-1",
            path = "novels/author",
            recursive = false,
            displayPath = "内部存储/Books/novels/author",
        )

        assertEquals(scope, RandomRoamScopeCodec.decode(RandomRoamScopeCodec.encode(scope)))
    }

    @Test
    fun `directory scope without display path still decodes`() {
        val scope = RandomRoamScope.LocalDirectory(
            sourceId = "source-1",
            path = "novels/author",
            recursive = true,
        )

        val decoded = RandomRoamScopeCodec.decode(RandomRoamScopeCodec.encode(scope))
            as RandomRoamScope.LocalDirectory

        assertEquals("", decoded.displayPath)
        assertEquals(scope, decoded)
    }

    @Test
    fun `invalid stored scope is null`() {
        assertNull(RandomRoamScopeCodec.decode(null))
        assertNull(RandomRoamScopeCodec.decode(""))
        assertNull(RandomRoamScopeCodec.decode("not-json"))
    }

    @Test
    fun `legacy enum names still restore`() {
        assertEquals(
            RandomRoamScope.Bookshelf,
            RandomRoamScopeCodec.decode("Bookshelf"),
        )
        assertEquals(
            RandomRoamScope.LocalShelf,
            RandomRoamScopeCodec.decode("LocalShelf"),
        )
    }

    @Test
    fun `choice maps only global scopes`() {
        assertEquals(
            RandomRoamScope.Bookshelf,
            RandomRoamScopeChoice.Bookshelf.staticScopeOrNull(),
        )
        assertEquals(
            RandomRoamScope.LocalShelf,
            RandomRoamScopeChoice.LocalShelf.staticScopeOrNull(),
        )
        assertEquals(
            RandomRoamScope.LocalAndBookshelf,
            RandomRoamScopeChoice.LocalAndBookshelf.staticScopeOrNull(),
        )
        assertNull(RandomRoamScopeChoice.CurrentDirectoryRecursive.staticScopeOrNull())
        assertNull(RandomRoamScopeChoice.CurrentDirectoryNonRecursive.staticScopeOrNull())
    }
}
