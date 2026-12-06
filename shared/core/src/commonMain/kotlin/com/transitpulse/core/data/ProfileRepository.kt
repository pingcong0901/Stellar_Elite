package com.transitpulse.core.data

import com.transitpulse.core.model.Profile
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Clock

/**
 * 个人详情：头像、昵称、微信号、手机号、邮箱（昵称属于个人，不属于企业资料）。
 * 资料由 RPC update_my_profile 校验保存；头像存私有 bucket avatars（登录用户可读，只能写自己的文件夹）。
 */
class ProfileRepository(private val supabase: SupabaseClient) {

    val email: String? get() = supabase.auth.currentUserOrNull()?.email

    /** 改邮箱待确认的新地址（Supabase 会发确认邮件到新邮箱）。 */
    val pendingEmail: String? get() = supabase.auth.currentUserOrNull()?.newEmail

    suspend fun update(fullName: String? = null, wechat: String? = null, phone: String? = null, clearWechat: Boolean = false): Profile =
        supabase.postgrest.rpc("update_my_profile", buildJsonObject {
            put("p", buildJsonObject {
                fullName?.let { put("full_name", it) }
                if (clearWechat) put("wechat", "") else wechat?.let { put("wechat", it) }
                phone?.let { put("phone", it) }
            })
        }).decodeAs()

    /** 上传新头像（JPEG，调用方先压缩）并设为当前头像；旧图由数据库放进删除队列。 */
    suspend fun uploadAvatar(jpeg: ByteArray): Profile {
        val uid = supabase.auth.currentUserOrNull()?.id ?: error("not_authenticated")
        require(jpeg.size <= MAX_AVATAR_BYTES) { "avatar_too_large" }
        val path = "$uid/${Clock.System.now().toEpochMilliseconds()}.jpg"
        supabase.storage.from(BUCKET).upload(path, jpeg) { upsert = false; contentType = ContentType.Image.JPEG }
        cache[path] = jpeg
        return supabase.postgrest.rpc("update_my_profile", buildJsonObject {
            put("p", buildJsonObject { put("avatar_url", path) })
        }).decodeAs()
    }

    suspend fun removeAvatar(): Profile =
        supabase.postgrest.rpc("update_my_profile", buildJsonObject {
            put("p", buildJsonObject { put("avatar_url", "") })
        }).decodeAs()

    /** 改登录邮箱：发确认邮件到新邮箱，点链接后生效。 */
    suspend fun changeEmail(newEmail: String) {
        supabase.auth.updateUser(redirectUrl = AuthRepository.EMAIL_CONFIRM_URL) { email = newEmail.trim() }
    }

    private val cache = HashMap<String, ByteArray>()

    fun cachedAvatar(path: String): ByteArray? = cache[path]

    /** 下载头像（内存缓存）。 */
    suspend fun avatar(path: String): ByteArray =
        cache[path] ?: supabase.storage.from(BUCKET).downloadAuthenticated(path).also { cache[path] = it }

    companion object {
        const val BUCKET = "avatars"
        const val MAX_AVATAR_BYTES = 5 * 1024 * 1024
    }
}
