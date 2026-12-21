package io.legado.app.localplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPlusIdentityTest {
    @Test
    fun applicationIdIsStable() {
        assertEquals("io.legato.localplus", LocalPlusIdentity.APPLICATION_ID)
        assertEquals("legado-md3-local-plus", LocalPlusIdentity.APP_IDENTITY)
        assertEquals("Legado MD3 Local+", LocalPlusIdentity.DISPLAY_NAME)
    }

    @Test
    fun debugIdIsStable() {
        assertEquals("io.legato.localplus.debug", LocalPlusIdentity.DEBUG_APPLICATION_ID)
        assertTrue(LocalPlusIdentity.isAllowedApplicationId(LocalPlusIdentity.APPLICATION_ID))
        assertTrue(LocalPlusIdentity.isAllowedApplicationId(LocalPlusIdentity.DEBUG_APPLICATION_ID))
        assertFalse(LocalPlusIdentity.isAllowedApplicationId("io.legato.kazusa"))
    }

    @Test
    fun deepLinkSchemesAreCompatible() {
        assertEquals(listOf("legadolp", "legado", "yuedu"), LocalPlusIdentity.IMPORT_SCHEMES)
        assertTrue(LocalPlusIdentity.isImportScheme("legadolp://import/bookSource?src=https://example.invalid/a.json"))
        assertTrue(LocalPlusIdentity.isImportScheme("legado://import/bookSource?src=https://example.invalid/a.json"))
        assertTrue(LocalPlusIdentity.isImportScheme("yuedu://import/bookSource?src=https://example.invalid/a.json"))
        assertFalse(LocalPlusIdentity.isImportScheme("https://example.invalid/"))
    }

    @Test
    fun defaultPortsAreIsolated() {
        assertEquals(18222, LocalPlusIdentity.DEFAULT_WEB_PORT)
        assertEquals(18223, LocalPlusIdentity.DEFAULT_WEBSOCKET_PORT)
    }

    @Test
    fun webDavDirectoryIsIsolated() {
        assertEquals("legado-local-plus", LocalPlusIdentity.DEFAULT_WEBDAV_DIR)
    }

    @Test
    fun notificationChannelsAreIsolated() {
        assertTrue(LocalPlusIdentity.CHANNEL_DOWNLOAD.startsWith("localplus_channel_"))
        assertTrue(LocalPlusIdentity.CHANNEL_BOOK_SOURCE_CHECK.startsWith("localplus_channel_"))
        assertTrue(LocalPlusIdentity.CHANNEL_READ_ALOUD.startsWith("localplus_channel_"))
        assertTrue(LocalPlusIdentity.CHANNEL_WEB.startsWith("localplus_channel_"))
    }

    @Test
    fun buildIdentityMatchesRuntimeConstant() {
        assertTrue(LocalPlusIdentity.isLocalPlusBuild)
        assertEquals(LocalPlusIdentity.APP_IDENTITY, io.legado.app.BuildConfig.APP_IDENTITY)
    }
}
