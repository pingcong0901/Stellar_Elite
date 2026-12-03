package com.stellarelite.core.update

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 下载站地址。安装包与 version.json 由 scripts/build-download-site.sh 生成后发布到这里。 */
const val DOWNLOAD_SITE = "https://www.app.stellarelite-xingyuzhenlv.com"

/** 当前运行的这个 App 是哪个渠道、哪个构建号。iOS 走 TestFlight / App Store 自带更新，不需要。 */
data class AppBuildInfo(
    /** version.json 中的键：passenger / driver / admin_windows / admin_mac */
    val updateKey: String,
    /** 构建号（Android versionCode / 后台安装包修订号），越大越新 */
    val build: Int,
)

/** version.json 中的一项。 */
@Serializable
data class ReleaseInfo(
    val file: String,
    val version: String,
    val build: Int = 0,
    val beta: Boolean = false,
    val size: String? = null,
    val updated: String? = null,
) {
    val downloadUrl: String get() = "$DOWNLOAD_SITE/files/$file?v=$version"
}

/** 读取下载站的 version.json，判断是否有新版本。任何网络或解析错误都当作“没有更新”，不打扰用户。 */
class UpdateChecker(
    private val manifestUrl: String = "$DOWNLOAD_SITE/version.json",
    private val http: HttpClient = HttpClient(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun findUpdate(app: AppBuildInfo): ReleaseInfo? = runCatching {
        val response = http.get(manifestUrl)
        if (!response.status.isSuccess()) return null
        newerRelease(response.bodyAsText(), app)
    }.getOrNull()

    /** 纯函数，便于单元测试。 */
    fun newerRelease(manifest: String, app: AppBuildInfo): ReleaseInfo? {
        val all = json.decodeFromString<Map<String, ReleaseInfo>>(manifest)
        return all[app.updateKey]?.takeIf { it.build > app.build }
    }
}
