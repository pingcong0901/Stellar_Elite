package com.transitpulse.core.data

import com.transitpulse.core.model.ManagerInvite
import com.transitpulse.core.model.StaffMember
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 企业员工（后台账号）：老板邀请管理者、查看与移除管理者。
 * 只有老板能调用成功，权限由数据库保证（见迁移 20261209000000_company_roles.sql）。
 */
class StaffRepository(private val supabase: SupabaseClient) {

    suspend fun staff(): List<StaffMember> = supabase.postgrest.rpc(Db.RPC_COMPANY_STAFF).decodeList()

    suspend fun invites(): List<ManagerInvite> = supabase.postgrest.rpc(Db.RPC_MANAGER_INVITES).decodeList()

    suspend fun createInvite(): ManagerInvite =
        supabase.postgrest.rpc(Db.RPC_CREATE_MANAGER_INVITE).decodeList<ManagerInvite>().first()

    suspend fun revokeInvite(code: String) {
        supabase.postgrest.rpc(Db.RPC_REVOKE_MANAGER_INVITE, CodeParams(code))
    }

    suspend fun removeManager(userId: String) {
        supabase.postgrest.rpc(Db.RPC_REMOVE_MANAGER, UserParams(userId))
    }

    @Serializable private data class CodeParams(@SerialName("p_code") val code: String)
    @Serializable private data class UserParams(@SerialName("p_user") val user: String)
}
