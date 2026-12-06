package com.transitpulse.core.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 推送令牌登记：登录后（且用户允许通知时）登记本机令牌，退出登录前注销。
 * 推送由数据库触发器 + Edge Function `push-dispatch` 发送，客户端不接触任何推送密钥。
 */
class PushRepository(private val supabase: SupabaseClient) {
    /** 本机最近一次登记成功的令牌。 */
    var currentToken: String? = null
        private set

    /**
     * @param platform "android" / "ios"
     * @param app "driver" / "admin" / "passenger"
     * @param environment iOS 正式版 / TestFlight 为 "production"，Xcode 调试为 "sandbox"；Android 固定 "production"
     */
    suspend fun register(token: String, platform: String, app: String, environment: String, language: String?) {
        supabase.postgrest.rpc("register_push_device", buildJsonObject {
            put("p_token", token); put("p_platform", platform); put("p_app", app)
            put("p_environment", environment); put("p_language", language)
        })
        currentToken = token
    }

    suspend fun unregisterCurrent() {
        val token = currentToken ?: return
        supabase.postgrest.rpc("unregister_push_device", buildJsonObject { put("p_token", token) })
        currentToken = null
    }
}
