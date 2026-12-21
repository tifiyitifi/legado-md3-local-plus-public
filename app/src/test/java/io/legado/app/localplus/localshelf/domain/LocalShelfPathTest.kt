package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfPathTest {

    @Test
    fun normalizesSeparatorsAndTraversal() {
        assertEquals("a/b/c", LocalShelfPath.normalize("\\" + "a//b/./c"))
        assertEquals("a/b", LocalShelfPath.normalize("/a/b/"))
        assertEquals("", LocalShelfPath.normalize(null))
        assertEquals("", LocalShelfPath.normalize(".."))
    }

    @Test
    fun joinAndParent() {
        assertEquals("a/b", LocalShelfPath.join("a", "b"))
        assertEquals("b", LocalShelfPath.join("", "b"))
        assertEquals("", LocalShelfPath.parent("a"))
        assertEquals("a", LocalShelfPath.parent("a/b"))
        assertEquals(null, LocalShelfPath.parent(""))
    }

    @Test
    fun depthAndSegments() {
        assertEquals(0, LocalShelfPath.depth(""))
        assertEquals(1, LocalShelfPath.depth("a"))
        assertEquals(3, LocalShelfPath.depth("a/b/c"))
        assertEquals(listOf("a", "b"), LocalShelfPath.segments("a/b"))
    }

    @Test
    fun subtreeMatching() {
        assertTrue(LocalShelfPath.isUnder("a/b/c", "a"))
        assertTrue(LocalShelfPath.isUnder("a", "a"))
        assertFalse(LocalShelfPath.isUnder("ab/c", "a"))
        assertTrue(LocalShelfPath.isUnder("a", ""))
    }

    @Test
    fun likePrefixEscapesWildcards() {
        assertEquals("a\\%b\\_c", LocalShelfPath.likePrefix("a%b_c"))
        assertEquals("a/b", LocalShelfPath.likePrefix("a\\b"))
        assertEquals("", LocalShelfPath.likePrefix(""))
    }

    @Test
    fun parentPathIsNullAtSourceRoot() {
        assertEquals(null, LocalShelfPath.parentPath("a"))
        assertEquals("a", LocalShelfPath.parentPath("a/b"))
        assertEquals(null, LocalShelfPath.parentPath(""))
    }

    @Test
    fun relativePathFromDocumentIds() {
        assertEquals(
            "SciFi/Three-Body.epub",
            LocalShelfPath.fromDocumentId(
                "primary:Books",
                "primary:Books/SciFi/Three-Body.epub",
            ),
        )
        assertEquals("", LocalShelfPath.fromDocumentId("primary:Books", "primary:Books"))
        // 同前缀但不是子目录（primary:Books2）不能误判
        assertEquals(
            null,
            LocalShelfPath.fromDocumentId("primary:Books", "primary:Books2/x.epub"),
        )
        assertEquals(
            null,
            LocalShelfPath.fromDocumentId("primary:Books", "1A2B-3C4D:Other/x.epub"),
        )
    }
}
