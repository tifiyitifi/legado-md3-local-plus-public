package io.legado.app.help.update

import android.os.Build
import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import io.legado.app.BuildConfig
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.help.http.newCallResponse
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.http.text
import io.legado.app.utils.GSON
import io.legado.app.utils.fromJsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Local+ 自己的在线更新检查，只读公开发布库的 GitHub Release。
 *
 * 旧的上游检查 [AppUpdateGitHub] 保持原样；这里不经过任何上游仓库，也不受
 * `UpdatePolicy` 的禁用开关影响。发布库为空或还没有 Release 时按“已是最新版本”
 * 处理，不把 404 当成网络错误。
 */
object AppUpdateLocalPlus : AppUpdate.AppUpdateInterface {

    /** 唯一的公开库地址；API 地址也从它派生，避免两个常量各写一份。 */
    internal const val RepoUrl = "https://github.com/tifiyitifi/legado-md3-local-plus-public"

    private const val AppIdentity = "legado-md3-local-plus"
    private const val ManifestAssetName = "release-manifest.json"
    private const val CheckTimeoutMillis = 15_000L

    private val repoPath: String
        get() = RepoUrl.removePrefix("https://github.com/")

    private val githubApiBaseUrl: String
        get() = "https://api.github.com/repos/$repoPath/releases"

    override fun check(scope: CoroutineScope): Coroutine<AppUpdate.UpdateInfo> =
        Coroutine.async(scope) { checkNow() }

    /**
     * 可直接 await 的版本检查。
     *
     * 没有可用更新时抛 [NoStackTraceException]（沿用旧入口的错误提示通道），
     * 网络或清单错误则给出可读原因。
     */
    suspend fun checkNow(): AppUpdate.UpdateInfo = try {
        withTimeout(CheckTimeoutMillis) { resolveLatest() }
    } catch (error: TimeoutCancellationException) {
        // 超时本身也是 CancellationException，直接外抛会连带取消调用方的启动协程。
        throw NoStackTraceException("检查更新超时")
    }

    private suspend fun resolveLatest(): AppUpdate.UpdateInfo {
        val release = fetchLatestRelease()
        val assets = release.assets.orEmpty()
        val manifestAsset = assets.firstOrNull { it.name == ManifestAssetName }
            ?: throw NoStackTraceException("发布信息不完整：缺少 $ManifestAssetName")
        val manifest = fetchManifest(manifestAsset.apkUrl)
        if (manifest.identity != AppIdentity) {
            throw NoStackTraceException("发布清单不属于 Local+")
        }
        if (manifest.packageName != BuildConfig.APPLICATION_ID.removeSuffix(".debug")) {
            throw NoStackTraceException("发布清单的包名与当前应用不一致")
        }
        if (manifest.versionCode <= BuildConfig.VERSION_CODE) {
            throw NoStackTraceException("已是最新版本")
        }
        val apk = selectReleaseApk(
            apks = manifest.apks,
            product = AppProduct.current,
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
        ) ?: throw NoStackTraceException("没有适用于当前设备和产品的安装包")
        if (apk.versionCode != manifest.versionCode) {
            throw NoStackTraceException("发布清单的版本信息不一致")
        }
        val fileName = apk.file.substringAfterLast('/')
        val asset = assets.firstOrNull { it.name == fileName }
            ?: throw NoStackTraceException("发布中缺少安装包 $fileName")
        return AppUpdate.UpdateInfo(
            tagName = release.tagName,
            updateLog = release.body.orEmpty(),
            downloadUrl = asset.apkUrl,
            fileName = asset.name,
        )
    }

    private suspend fun fetchLatestRelease(): GithubRelease {
        val body = requestGithubApi("$githubApiBaseUrl/latest")
        return GSON.fromJsonObject<GithubRelease>(body)
            .getOrElse { throw NoStackTraceException("解析发布信息失败 ${it.localizedMessage}") }
    }

    private suspend fun fetchManifest(url: String): LocalPlusReleaseManifest {
        val body = fetchText(url)
        return GSON.fromJsonObject<LocalPlusReleaseManifest>(body)
            .getOrElse { throw NoStackTraceException("解析发布清单失败 ${it.localizedMessage}") }
    }

    private suspend fun requestGithubApi(url: String): String {
        val response = okHttpClient.newCallResponse {
            url(url)
            header("Accept", "application/vnd.github+json")
            header("X-GitHub-Api-Version", "2026-03-10")
        }
        response.use {
            val body = it.body.text()
            // 空库或还没有 Release：没有更新，也不是失败。
            if (it.code == 404) throw NoStackTraceException("已是最新版本")
            if (!it.isSuccessful) throw githubApiException(it.code, it.headers, body)
            if (body.isBlank()) throw NoStackTraceException("获取新版本出错")
            return body
        }
    }

    private suspend fun fetchText(url: String): String {
        val response = okHttpClient.newCallResponse { url(url) }
        response.use {
            if (!it.isSuccessful) {
                throw NoStackTraceException("获取发布清单失败 (${it.code})")
            }
            return it.body.text()
        }
    }

    /**
     * 按当前产品与设备 ABI 选包，失败即返回 null，绝不回落到另一个产品。
     * Universal 只在没有匹配 ABI 时作为后备。
     */
    internal fun selectReleaseApk(
        apks: List<LocalPlusReleaseApk>,
        product: AppProduct,
        supportedAbis: List<String>,
    ): LocalPlusReleaseApk? {
        val productApks = apks.filter { it.product.equals(product.tag, ignoreCase = true) }
        if (productApks.isEmpty()) return null
        for (abi in supportedAbis) {
            productApks.firstOrNull { it.abi.equals(abi, ignoreCase = true) }?.let { return it }
        }
        return productApks.firstOrNull { it.abi.equals("universal", ignoreCase = true) }
    }
}

/** `release-manifest.json` 的应用级字段，见 scripts/build-apk.ps1。 */
@Keep
internal data class LocalPlusReleaseManifest(
    val schema: Int = 0,
    val identity: String = "",
    @SerializedName("package")
    val packageName: String = "",
    val versionName: String = "",
    val versionCode: Int = 0,
    val buildType: String = "",
    val apks: List<LocalPlusReleaseApk> = emptyList(),
)

/** 清单里的单个 APK；[file] 形如 `core/arm64-v8a/<apk 文件名>`。 */
@Keep
internal data class LocalPlusReleaseApk(
    val product: String = "",
    val abi: String = "",
    val file: String = "",
    val bytes: Long = 0,
    val sha256: String = "",
    val versionName: String = "",
    val versionCode: Int = 0,
)
