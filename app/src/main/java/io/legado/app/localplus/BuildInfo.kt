package io.legado.app.localplus

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class BuildInfo(
    @SerialName("schema") val schema: Int = 1,
    @SerialName("identity") val identity: String,
    @SerialName("applicationId") val applicationId: String,
    @SerialName("versionName") val versionName: String,
    @SerialName("versionCode") val versionCode: Int,
    @SerialName("versionSource") val versionSource: String = "git",
    @SerialName("gitSha") val gitSha: String,
    @SerialName("gitBranch") val gitBranch: String,
    @SerialName("buildTimeUtc") val buildTimeUtc: String,
    @SerialName("buildHostHash") val buildHostHash: String,
    @SerialName("variant") val variant: String,
    @SerialName("product") val product: String,
    @SerialName("abi") val abi: String,
    @SerialName("buildType") val buildType: String,
) {
    fun privacyViolations(): List<String> {
        val userPathMarker = "\\" + "Users" + "\\"
        val homePathMarker = "/" + "home" + "/"
        val violations = mutableListOf<String>()
        if (identity != LocalPlusIdentity.APP_IDENTITY) violations += "unexpected identity"
        if (!LocalPlusIdentity.isAllowedApplicationId(applicationId)) violations += "unexpected applicationId"
        if (!isSafeHostHash(buildHostHash)) violations += "unsafe build host hash"
        val values = listOf(
            identity, applicationId, versionName, versionSource, gitSha, gitBranch,
            buildTimeUtc, buildHostHash, variant, product, abi, buildType,
        )
        if (values.any {
                it.contains(userPathMarker, ignoreCase = true) ||
                    localDrivePath.containsMatchIn(it)
            }) violations += "user path"
        if (values.any {
                it.contains(homePathMarker) || localTildePath.containsMatchIn(it)
            }) violations += "home path"
        if (values.any { it.contains('@') }) violations += "email-like value"
        return violations
    }

    fun toDisplayText(): String = buildString {
        appendLine("Identity: $identity")
        appendLine("Application ID: $applicationId")
        appendLine("Version: $versionName ($versionCode)")
        appendLine("Version source: $versionSource")
        appendLine("Git: $gitSha")
        appendLine("Branch: $gitBranch")
        appendLine("Built (UTC): $buildTimeUtc")
        appendLine("Host hash: $buildHostHash")
        appendLine("Variant: $variant")
        appendLine("Product: $product")
        appendLine("ABI: $abi")
        appendLine("Build type: $buildType")
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val safeHostHash = Regex("^(unset|local|ci-[A-Za-z0-9._-]+|[0-9a-f]{8,64})$")
        private val localDrivePath = Regex("^[A-Za-z]:[\\\\/]")
        private val localTildePath = Regex("(^|[\\\\/])~[\\\\/]")

        fun isSafeHostHash(value: String): Boolean = safeHostHash.matches(value)

        /**
         * 被删除/校验失败的 build-info.json 不能把 BuildConfig 原始值直接展示给用户。
         * 这里只保留身份与版本等安全字段；无法确认安全的 host hash 直接省略。
         */
        fun fallbackDisplayText(
            identity: String,
            applicationId: String,
            versionName: String,
            versionCode: Int,
            variant: String,
            product: String,
            abi: String,
            buildType: String,
            hostHash: String,
        ): String = buildString {
            appendLine("Identity: $identity")
            appendLine("Application ID: $applicationId")
            appendLine("Version: $versionName ($versionCode)")
            appendLine("Variant: $variant")
            appendLine("Product: $product")
            appendLine("ABI: $abi")
            appendLine("Build type: $buildType")
            if (isSafeHostHash(hostHash)) {
                appendLine("Host hash: $hostHash")
            }
            appendLine("Build identity: unavailable (generated metadata missing or failed privacy validation)")
        }

        fun parse(raw: String): BuildInfo? = runCatching {
            json.decodeFromString<BuildInfo>(raw)
        }.getOrNull()
    }
}
