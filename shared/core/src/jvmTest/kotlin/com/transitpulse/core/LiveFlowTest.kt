package com.transitpulse.core

import com.transitpulse.core.data.AuthRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.SupabaseConfig
import com.transitpulse.core.i18n.ZhStrings
import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.model.CreateOrderRequest
import com.transitpulse.core.model.Currency
import com.transitpulse.core.model.formatMoney
import com.transitpulse.core.model.DriverOnlineStatus
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.UserRole
import com.transitpulse.core.model.VehicleClass
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * 连真实 Supabase 项目的端到端联调测试，默认跳过。
 *
 * 运行方式（需要一个已有的管理员账号）：
 * ```
 * STELLAR_LIVE_TEST=1 STELLAR_ADMIN_EMAIL=... STELLAR_ADMIN_PASSWORD=... \
 *   ./gradlew :shared:core:jvmTest --tests '*LiveFlowTest*'
 * ```
 * 会注册一名测试乘客和一名测试司机（邮箱以 qa. 开头、域名 stellarelite.test），
 * 跑完下单 → 审核 → 接单 → 行程 → 完单，以及取消流程。
 */
class LiveFlowTest {

    private val enabled = System.getenv("STELLAR_LIVE_TEST") == "1"

    /** 每个角色一个独立客户端，且不把会话写入本地存储，避免互相覆盖。 */
    private fun client(): SupabaseClient {
        val config = SupabaseConfig.Default
        return createSupabaseClient(config.url, config.anonKey) {
            install(Auth) {
                autoLoadFromStorage = false
                autoSaveToStorage = false
                alwaysAutoRefresh = false
            }
            install(Postgrest)
            install(Realtime)
        }
    }

    private suspend inline fun expectFailure(label: String, block: () -> Unit) {
        val ok = runCatching { block() }.isSuccess
        if (ok) fail("应当失败但成功了：$label")
    }

    @Test
    fun fullRideFlowAgainstRealSupabase() = runBlocking {
        if (!enabled) return@runBlocking
        val adminEmail = System.getenv("STELLAR_ADMIN_EMAIL") ?: error("缺少 STELLAR_ADMIN_EMAIL")
        val adminPassword = System.getenv("STELLAR_ADMIN_PASSWORD") ?: error("缺少 STELLAR_ADMIN_PASSWORD")
        val tag = Random.nextInt(100_000, 999_999)
        val password = "Qa-$tag-pass"

        val passengerClient = client()
        val driverClient = client()
        val adminClient = client()

        // ---- 注册与登录 ----
        AuthRepository(adminClient).signIn(adminEmail, adminPassword)
        // 演示公司（迁移自动创建）；司机注册时用它的邀请码加入
        val demo = CompanyRepository(adminClient).visibleCompanies().first { it.code == "DEMO" }
        val passengerAuth = AuthRepository(passengerClient)
        passengerAuth.signUp("qa.passenger.$tag@stellarelite.test", password, "测试乘客$tag", "+60123450000", UserRole.PASSENGER, AppLanguage.ZH)
        val driverAuth = AuthRepository(driverClient)
        driverAuth.signUp("qa.driver.$tag@stellarelite.test", password, "测试司机$tag", "+6591230000", UserRole.DRIVER, AppLanguage.EN, companyCode = demo.joinCode)
        assertEquals(demo.id, driverAuth.currentProfile()?.companyId, "司机注册时用邀请码加入公司")
        assertTrue(CompanyRepository(passengerClient).publicCompanies().any { it.id == demo.id && it.serviceActive }, "乘客能看到演示公司")

        assertEquals(UserRole.PASSENGER, passengerAuth.currentProfile()?.role)
        assertEquals(UserRole.DRIVER, driverAuth.currentProfile()?.role)
        assertEquals(UserRole.ADMIN, AuthRepository(adminClient).currentProfile()?.role)

        val passengerOrders = OrderRepository(passengerClient)
        val driverOrders = OrderRepository(driverClient)
        val adminOrders = OrderRepository(adminClient)
        val driverRepo = DriverRepository(driverClient)
        val adminDrivers = DriverRepository(adminClient)

        // ---- 乘客下单 ----
        val order = passengerOrders.createOrder(
            CreateOrderRequest(
                companyId = demo.id,
                cityCode = "KUL",
                vehicleClass = VehicleClass.PREMIUM,
                pickupAddress = "KLIA", pickupLat = 2.7456, pickupLng = 101.7099,
                dropoffAddress = "KLCC", dropoffLat = 3.1579, dropoffLng = 101.7123,
                passengerNote = "联调测试 $tag",
            ),
        )
        assertEquals(OrderStatus.PENDING, order.status)
        assertTrue((order.estimatedFare ?: 0.0) > 0, "应有预估价")
        assertEquals(Currency.MYR, order.currency)
        assertEquals(demo.id, order.companyId)
        println("下单成功：${order.orderNo} 预估 ${formatMoney(order.estimatedFare ?: 0.0, order.currency)}")

        // ---- 司机：未审核不能上线 ----
        val vehicle = driverRepo.addVehicle("QA $tag", "Mercedes-Benz", "E 300", "Black", VehicleClass.PREMIUM)
        expectFailure("未审核司机上线") { driverRepo.setOnlineStatus(DriverOnlineStatus.ONLINE) }
        expectFailure("司机自己调用审核") { driverRepo.setVerification(vehicle.driverId, DriverVerificationStatus.APPROVED) }

        // ---- 后台审核 ----
        val pending = adminDrivers.listDriversForAdmin(DriverVerificationStatus.PENDING)
        val row = pending.firstOrNull { it.id == vehicle.driverId }
        assertNotNull(row, "后台待审核列表应包含新司机")
        assertEquals("测试司机$tag", row.profile?.fullName)
        adminDrivers.setVerification(vehicle.driverId, DriverVerificationStatus.APPROVED)

        // ---- 司机上线、抢单 ----
        driverRepo.setOnlineStatus(DriverOnlineStatus.ONLINE)
        assertTrue(driverOrders.pendingOrders().any { it.id == order.id }, "抢单池应能看到该订单")
        val accepted = driverOrders.acceptOrder(order.id, vehicle.id)
        assertEquals(OrderStatus.ASSIGNED, accepted.status)
        assertEquals(DriverOnlineStatus.BUSY, driverRepo.myDriverProfile()?.onlineStatus)
        expectFailure("跳步直接完成") { driverOrders.advanceStatus(order.id, OrderStatus.COMPLETED) }

        // ---- 行程推进 ----
        var current = accepted.status
        while (true) {
            val next = OrderStatus.driverNextStep(current) ?: break
            if (next == OrderStatus.COMPLETED) {
                expectFailure("上车后乘客取消") { passengerOrders.cancelOrder(order.id, "测试") }
            }
            current = driverOrders.advanceStatus(order.id, next).status
            println("状态 → ${ZhStrings.status(current)}")
        }
        val done = passengerOrders.getOrder(order.id)
        assertEquals(OrderStatus.COMPLETED, done?.status)
        assertEquals(done?.estimatedFare, done?.finalFare)
        assertEquals(DriverOnlineStatus.ONLINE, driverRepo.myDriverProfile()?.onlineStatus)

        // ---- 取消流程 + 后台可见 ----
        val order2 = passengerOrders.createOrder(
            CreateOrderRequest(demo.id, "KUL", VehicleClass.PREMIUM, "KL Sentral", 3.1340, 101.6865, "Pavilion KL", 3.1490, 101.7133),
        )
        driverOrders.acceptOrder(order2.id, vehicle.id)
        assertEquals(OrderStatus.CANCELLED, passengerOrders.cancelOrder(order2.id, "行程有变").status)
        assertEquals(DriverOnlineStatus.ONLINE, driverRepo.myDriverProfile()?.onlineStatus)
        assertTrue(adminOrders.listOrdersForAdmin().any { it.id == order2.id }, "后台应能看到全部订单")

        // 收尾：司机下线
        driverRepo.setOnlineStatus(DriverOnlineStatus.OFFLINE)
        println("联调通过：tag=$tag")
    }
}
