package io.legado.app.localplus

import io.legado.app.BuildConfig

/** Fork identity and isolation defaults. Keep upstream package names unchanged. */
object LocalPlusIdentity {
    const val APP_IDENTITY = "legado-md3-local-plus"
    const val DISPLAY_NAME = "Legado MD3 Local+"
    const val APPLICATION_ID = "io.legato.localplus"
    const val DEBUG_APPLICATION_ID = "io.legato.localplus.debug"

    val IMPORT_SCHEMES = listOf("legadolp", "legado", "yuedu")
    const val PRIMARY_IMPORT_SCHEME = "legadolp"

    const val DEFAULT_WEB_PORT = 18222
    const val DEFAULT_WEBSOCKET_PORT = 18223
    const val DEFAULT_WEBDAV_DIR = "legado-local-plus"

    const val CHANNEL_PREFIX = "localplus_channel_"
    const val CHANNEL_DOWNLOAD = "${CHANNEL_PREFIX}download"
    const val CHANNEL_BOOK_SOURCE_CHECK = "${CHANNEL_PREFIX}book_source_check"
    const val CHANNEL_READ_ALOUD = "${CHANNEL_PREFIX}read_aloud"
    const val CHANNEL_WEB = "${CHANNEL_PREFIX}web"

    val isLocalPlusBuild: Boolean
        get() = BuildConfig.APP_IDENTITY == APP_IDENTITY

    fun isImportScheme(url: String): Boolean =
        IMPORT_SCHEMES.any { url.startsWith("$it://", ignoreCase = true) }

    fun isAllowedApplicationId(id: String): Boolean =
        id == APPLICATION_ID || id == DEBUG_APPLICATION_ID
}
