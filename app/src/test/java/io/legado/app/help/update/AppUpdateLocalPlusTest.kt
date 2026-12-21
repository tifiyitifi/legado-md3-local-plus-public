package io.legado.app.help.update

import io.legado.app.utils.GSON
import io.legado.app.utils.fromJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateLocalPlusTest {

    private fun apk(
        product: String,
        abi: String,
        versionCode: Int = 19_200,
    ) = LocalPlusReleaseApk(
        product = product,
        abi = abi,
        file = "$product/$abi/legado-md3-local-plus_3.27.0-upstream-3.26.34_${product}_${abi}_release.apk",
        versionCode = versionCode,
    )

    @Test
    fun `update source points at the Local plus public repository`() {
        assertTrue(AppUpdateLocalPlus.RepoUrl.startsWith("https://github.com/"))
        assertTrue(AppUpdateLocalPlus.RepoUrl.endsWith("/legado-md3-local-plus-public"))
        // 旧检查指向上游仓库；新的入口绝不能退回那里。
        assertFalse(AppUpdateLocalPlus.RepoUrl.contains("HapeLee"))
    }

    @Test
    fun `selects the current product and the first supported abi`() {
        val arm64 = apk("core", "arm64-v8a")
        val x86 = apk("core", "x86_64")
        val selected = AppUpdateLocalPlus.selectReleaseApk(
            apks = listOf(x86, arm64),
            product = AppProduct.CORE,
            supportedAbis = listOf("arm64-v8a", "x86_64"),
        )
        assertSame(arm64, selected)
    }

    @Test
    fun `abi priority follows the device order`() {
        val arm64 = apk("core", "arm64-v8a")
        val x86 = apk("core", "x86_64")
        val selected = AppUpdateLocalPlus.selectReleaseApk(
            apks = listOf(arm64, x86),
            product = AppProduct.CORE,
            supportedAbis = listOf("x86_64", "arm64-v8a"),
        )
        assertSame(x86, selected)
    }

    @Test
    fun `never falls back to another product`() {
        val selected = AppUpdateLocalPlus.selectReleaseApk(
            apks = listOf(apk("comic", "arm64-v8a")),
            product = AppProduct.CORE,
            supportedAbis = listOf("arm64-v8a"),
        )
        assertNull(selected)
    }

    @Test
    fun `prefers an exact abi over universal`() {
        val universal = apk("core", "universal")
        val arm64 = apk("core", "arm64-v8a")
        val selected = AppUpdateLocalPlus.selectReleaseApk(
            apks = listOf(universal, arm64),
            product = AppProduct.CORE,
            supportedAbis = listOf("arm64-v8a"),
        )
        assertSame(arm64, selected)
    }

    @Test
    fun `uses universal when no abi matches`() {
        val universal = apk("core", "universal")
        val selected = AppUpdateLocalPlus.selectReleaseApk(
            apks = listOf(universal, apk("core", "x86_64")),
            product = AppProduct.CORE,
            supportedAbis = listOf("arm64-v8a"),
        )
        assertSame(universal, selected)
    }

    @Test
    fun `returns null when neither abi nor universal exists`() {
        val selected = AppUpdateLocalPlus.selectReleaseApk(
            apks = listOf(apk("core", "x86_64")),
            product = AppProduct.CORE,
            supportedAbis = listOf("arm64-v8a"),
        )
        assertNull(selected)
    }

    @Test
    fun `release manifest decodes the app and apk fields`() {
        val json = """
            {
              "schema": 1,
              "identity": "legado-md3-local-plus",
              "package": "io.legato.localplus",
              "versionName": "3.27.0-upstream-3.26.34",
              "versionCode": 19200,
              "buildType": "release",
              "apks": [
                {
                  "product": "core",
                  "abi": "arm64-v8a",
                  "file": "core/arm64-v8a/app.apk",
                  "bytes": 123,
                  "sha256": "abc",
                  "versionName": "3.27.0-upstream-3.26.34",
                  "versionCode": 19200
                }
              ]
            }
        """.trimIndent()

        val manifest = GSON.fromJsonObject<LocalPlusReleaseManifest>(json).getOrThrow()

        assertEquals("legado-md3-local-plus", manifest.identity)
        assertEquals("io.legato.localplus", manifest.packageName)
        assertEquals(19_200, manifest.versionCode)
        assertEquals(1, manifest.apks.size)
        assertEquals("core", manifest.apks[0].product)
        assertEquals("arm64-v8a", manifest.apks[0].abi)
    }
}
