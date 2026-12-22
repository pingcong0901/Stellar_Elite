package com.transitpulse.core.data

import com.transitpulse.core.config.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage

/** Supabase 连接配置。anon key 是公开密钥，安全性由数据库 RLS 保证；service_role key 绝不能放进任何一端。 */
data class SupabaseConfig(val url: String, val anonKey: String) {
    val isConfigured: Boolean get() = url.isNotBlank() && anonKey.isNotBlank()

    companion object {
        /** 构建时从 local.properties 注入的默认配置。 */
        val Default = SupabaseConfig(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY)
    }
}

fun createStellarSupabaseClient(config: SupabaseConfig): SupabaseClient {
    require(config.isConfigured) {
        "Supabase 未配置：请在根目录 local.properties 中填写 supabase.url 与 supabase.anonKey（参考 local.properties.example）"
    }
    return createSupabaseClient(supabaseUrl = config.url, supabaseKey = config.anonKey) {
        install(Auth)
        install(Postgrest)
        install(Realtime)
        install(Storage)
        install(Functions)
    }
}

/** 数据库表名与 RPC 名，集中管理避免散落的字符串。 */
internal object Db {
    const val PROFILES = "profiles"
    const val DRIVERS = "drivers"
    const val VEHICLES = "vehicles"
    const val ORDERS = "orders"
    const val CITIES = "cities"
    const val EXCHANGE_RATES = "exchange_rates"
    const val COMPANIES = "companies"
    const val FARE_RULES = "fare_rules"
    const val VEHICLE_MAINTENANCE = "vehicle_maintenance"
    const val DRIVER_SHIFTS = "driver_shifts"
    const val COMPANY_EXPENSES = "company_expenses"
    const val DEPARTMENTS = "departments"
    const val BRANCHES = "branches"
    const val MANAGER_ACCESS = "manager_access"
    const val COMPANY_API_KEYS = "company_api_keys"
    const val LEGAL_DOCUMENTS = "legal_documents"
    const val COMPANY_DOCUMENTS = "company_documents"

    const val RPC_CREATE_ORDER = "create_order"
    const val RPC_ADVANCE_ORDER = "advance_order_status"
    const val RPC_CANCEL_ORDER = "cancel_order"
    const val RPC_SET_DRIVER_VERIFICATION = "set_driver_verification"
    const val RPC_PUBLIC_COMPANIES = "public_companies"
    const val RPC_JOIN_COMPANY = "join_company"
    const val RPC_EXTEND_SUBSCRIPTION = "extend_company_subscription"
    const val RPC_ASSIGN_COMPANY_ADMIN = "assign_company_admin"
    const val RPC_REMOVE_COMPANY_ADMIN = "remove_company_admin"
    const val RPC_RESUBMIT_APPLICATION = "resubmit_company_application"
    const val RPC_REVIEW_APPLICATION = "review_company_application"
    const val RPC_SAVE_BOOKING = "save_booking"
    const val RPC_ASSIGN_BOOKING = "assign_booking"
    const val RPC_UNASSIGN_BOOKING = "unassign_booking"
    const val RPC_SET_BOOKING_PAYMENT = "set_booking_payment"
    const val RPC_SAVE_TRIP_RECORD = "save_trip_record"
    const val RPC_COMPANY_REPORT = "company_report"
    const val RPC_PENDING_LEGAL = "pending_legal_documents"
    const val RPC_ACCEPT_LEGAL = "accept_legal_documents"
    const val RPC_SET_SUBSCRIPTION_CANCEL = "set_subscription_cancellation"
    const val RPC_UPDATE_COMPANY_CONTACT = "update_company_contact"
    const val RPC_MY_COMPANY_CONTACT = "my_company_contact"
    const val RPC_AUDIT_ENTRIES = "audit_entries"
    const val RPC_CREATE_MANAGER_INVITE = "create_manager_invite"
    const val RPC_MANAGER_INVITES = "manager_invites"
    const val RPC_REVOKE_MANAGER_INVITE = "revoke_manager_invite"
    const val RPC_COMPANY_STAFF = "company_staff"
    const val RPC_REMOVE_MANAGER = "remove_manager"
    const val KYC_PROFILES = "kyc_profiles"
    const val VERIFICATION_DOCUMENTS = "verification_documents"
    const val RPC_MY_VERIFICATION_STATUS = "my_verification_status"
    const val RPC_SUBMIT_KYC = "submit_kyc"
    const val RPC_COMPANY_MEMBER_KYC = "company_member_kyc"
    const val RPC_REVIEW_KYC = "review_kyc"
    const val RPC_SUBMIT_COMPANY_PROFILE = "submit_company_profile"
    const val RPC_REVIEW_COMPANY_PROFILE = "review_company_profile"
    const val RPC_SUBMIT_VEHICLE = "submit_vehicle_verification"
    const val RPC_REVIEW_VEHICLE = "review_vehicle"
    const val RPC_REGISTER_DOCUMENT = "register_verification_document"

    // 套餐、讯息、位置
    const val SUBSCRIPTION_REQUESTS = "subscription_requests"
    const val NOTIFICATIONS = "notifications"
    const val RPC_COMPANY_ENTITLEMENTS = "company_entitlements"
    const val RPC_REQUEST_SUBSCRIPTION = "request_subscription_change"
    const val RPC_CANCEL_SUBSCRIPTION_REQUEST = "cancel_subscription_request"
    const val RPC_APPLY_SUBSCRIPTION = "apply_subscription"
    const val RPC_REJECT_SUBSCRIPTION_REQUEST = "reject_subscription_request"
    const val RPC_MY_ALERTS = "my_alerts"
    const val RPC_UNREAD_COUNT = "unread_notification_count"
    const val RPC_MARK_READ = "mark_notifications_read"
    const val RPC_REPORT_LOCATION = "report_location"
    const val RPC_DRIVER_LOCATIONS = "company_driver_locations"
}

/**
 * 枚举在数据库中的取值（即 @SerialName，例如 OrderStatus.DRIVER_ARRIVING → "driver_arriving"）。
 * Postgrest 过滤条件会对参数调用 toString()，直接传枚举会变成 "DRIVER_ARRIVING" 导致报错，必须用这个。
 */
internal inline fun <reified T : Enum<T>> T.dbValue(): String =
    kotlinx.serialization.json.Json.encodeToJsonElement(kotlinx.serialization.serializer<T>(), this)
        .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
