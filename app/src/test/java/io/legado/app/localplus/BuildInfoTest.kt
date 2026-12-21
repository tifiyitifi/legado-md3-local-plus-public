package io.legado.app.localplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildInfoTest {
    private fun safeJson(
        hostHash: String = "0123456789abcdef",
        branch: String = "localplus/test",
        versionSource: String = "git"
    ) = """
        {
          "schema": 1,
          "identity": "legado-md3-local-plus",
          "applicationId": "io.legato.localplus.debug",
          "versionName": "3.26.31-localplus.9068_debug",
          "versionCode": 19068,
          "versionSource": "$versionSource",
          "gitSha": "222978c5d00aec0f285610e6f3ed0d0936596743",
          "gitBranch": "$branch",
          "buildTimeUtc": "2026-11-24T12:00:00Z",
          "buildHostHash": "$hostHash",
          "variant": "appCoreDebug",
          "product": "core",
          "abi": "universal",
          "buildType": "debug"
        }
    """.trimIndent()

    @Test
    fun parsesStampVersionSource() {
        val info = BuildInfo.parse(safeJson(versionSource = "stamp"))
        assertNotNull(info)
        assertEquals("stamp", info!!.versionSource)
        assertTrue(info.toDisplayText().contains("Version source: stamp"))
    }

    @Test
    fun defaultsVersionSourceWhenFieldIsOmitted() {
        val raw = safeJson().lineSequence()
            .filterNot { it.contains("\"versionSource\"") }
            .joinToString("\n")
        val info = BuildInfo.parse(raw)
        assertNotNull(info)
        assertEquals("git", info!!.versionSource)
    }

    @Test
    fun parsesGeneratedIdentity() {
        val info = BuildInfo.parse(safeJson())
        assertNotNull(info)
        assertEquals("legado-md3-local-plus", info!!.identity)
        assertEquals("io.legato.localplus.debug", info.applicationId)
        assertEquals(19068, info.versionCode)
        assertTrue(info.privacyViolations().isEmpty())
        assertTrue(info.toDisplayText().contains("Host hash: 0123456789abcdef"))
    }

    @Test
    fun rejectsRawHostName() {
        val info = BuildInfo.parse(safeJson(hostHash = "workstation-name"))
        assertNotNull(info)
        assertTrue(info!!.privacyViolations().contains("unsafe build host hash"))
    }

    @Test
    fun rejectsLocalPath() {
        val info = BuildInfo.parse(safeJson(branch = "D" + ":" + "/private-checkout/branch"))
        assertNotNull(info)
        assertTrue(info!!.privacyViolations().contains("user path"))
    }

    @Test
    fun rejectsTildePath() {
        val info = BuildInfo.parse(safeJson(branch = "~" + "/private-checkout/branch"))
        assertNotNull(info)
        assertTrue(info!!.privacyViolations().contains("home path"))
    }

    @Test
    fun hostHashValidationIsStrict() {
        assertTrue(BuildInfo.isSafeHostHash("unset"))
        assertTrue(BuildInfo.isSafeHostHash("local"))
        assertTrue(BuildInfo.isSafeHostHash("ci-ubuntu"))
        assertTrue(BuildInfo.isSafeHostHash("0123456789abcdef"))
        assertFalse(BuildInfo.isSafeHostHash("machine-name"))
    }

    @Test
    fun defaultsSchemaWhenFieldIsOmitted() {
        val raw = safeJson().lineSequence()
            .filterNot { it.contains("\"schema\"") }
            .joinToString("\n")
        val info = BuildInfo.parse(raw)
        assertNotNull(info)
        assertEquals(1, info!!.schema)
        assertEquals("localplus/other", info.copy(gitBranch = "localplus/other").gitBranch)
    }

    @Test
    fun reportsIdentityAndApplicationIdMismatch() {
        val info = BuildInfo.parse(safeJson())!!
        val identityViolation = info.copy(identity = "other-fork").privacyViolations()
        assertTrue(identityViolation.contains("unexpected identity"))
        val foreignId = "com.example" + ".app"
        val idViolation = info.copy(applicationId = foreignId).privacyViolations()
        assertTrue(idViolation.contains("unexpected applicationId"))
    }

    @Test
    fun rejectsUserHomeAndEmailLikeValues() {
        val info = BuildInfo.parse(safeJson())!!
        val windowsUserPath = "C:" + "\\" + "Users" + "\\" + "someone" + "\\" + "build"
        assertTrue(
            info.copy(versionName = windowsUserPath).privacyViolations()
                .contains("user path")
        )
        val unixHomePath = "/" + "home" + "/" + "someone" + "/" + "build"
        assertTrue(
            info.copy(versionName = unixHomePath).privacyViolations()
                .contains("home path")
        )
        assertTrue(
            info.copy(gitBranch = "dev@example.com").privacyViolations()
                .contains("email-like value")
        )
    }

    @Test
    fun rejectsMalformedJson() {
        assertEquals(null, BuildInfo.parse("{not-json"))
    }

    @Test
    fun fallbackOmitsUnsafeHostAndGitFields() {
        val text = BuildInfo.fallbackDisplayText(
            identity = "legado-md3-local-plus",
            applicationId = "io.legato.localplus",
            versionName = "3.26.31-localplus.9076_debug",
            versionCode = 19076,
            variant = "appCoreDebug",
            product = "core",
            abi = "universal",
            buildType = "debug",
            hostHash = "workstation-name",
        )
        assertFalse(text.contains("workstation-name"))
        assertFalse(text.contains("Git:"))
        assertTrue(text.contains("Build identity: unavailable"))
        assertTrue(text.contains("Version: 3.26.31-localplus.9076_debug (19076)"))
    }

    @Test
    fun fallbackKeepsSafeHostHash() {
        val text = BuildInfo.fallbackDisplayText(
            identity = "legado-md3-local-plus",
            applicationId = "io.legato.localplus",
            versionName = "3.26.31-localplus.9076",
            versionCode = 19076,
            variant = "appCoreRelease",
            product = "core",
            abi = "universal",
            buildType = "release",
            hostHash = "0123456789abcdef",
        )
        assertTrue(text.contains("Host hash: 0123456789abcdef"))
    }
}
