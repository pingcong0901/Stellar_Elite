package com.stellarelite.core.data

import com.stellarelite.core.model.Profile
import com.stellarelite.core.model.UserRole
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class AuthRepository(private val supabase: SupabaseClient) {

    /** 是否已登录。 */
    val isSignedIn: Flow<Boolean> =
        supabase.auth.sessionStatus.map { it is SessionStatus.Authenticated }

    val currentUserId: String? get() = supabase.auth.currentUserOrNull()?.id

    suspend fun signIn(email: String, password: String) {
        supabase.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    /**
     * 注册。[role] 只能是 PASSENGER 或 DRIVER；数据库触发器会忽略任何 admin 请求，
     * 后台管理员账号只能由已有管理员在后台授予。
     */
    suspend fun signUp(email: String, password: String, fullName: String, role: UserRole) {
        require(role != UserRole.ADMIN) { "不能自助注册管理员" }
        supabase.auth.signUpWith(Email) {
            this.email = email
            this.password = password
            data = buildJsonObject {
                put("full_name", fullName)
                put("role", role.name.lowercase())
            }
        }
    }

    suspend fun signOut() = supabase.auth.signOut()

    suspend fun currentProfile(): Profile? {
        val uid = currentUserId ?: return null
        return supabase.from(Db.PROFILES)
            .select { filter { eq("id", uid) } }
            .decodeSingleOrNull<Profile>()
    }
}
