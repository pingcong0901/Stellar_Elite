package com.transitpulse.core

import com.transitpulse.core.data.AuthRepository
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.SupabaseConfig
import com.transitpulse.core.i18n.ZhStrings
import com.transitpulse.core.model.AppLanguage
import com.transitpulse.core.model.BookingInput
import com.transitpulse.core.model.CompanyApplication
import com.transitpulse.core.model.CompanyStatus
import com.transitpulse.core.model.DriverVerificationStatus
import com.transitpulse.core.model.FleetStatus
import com.transitpulse.core.model.OrderStatus
import com.transitpulse.core.model.PaymentStatus
import com.transitpulse.core.model.ReportRow
import com.transitpulse.core.model.ServiceType
import com.transitpulse.core.model.TripRecordInput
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
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/**
 * 连真实 Supabase 项目的端到端联调测试，默认跳过。
 *
 * 运行方式（需要一个平台管理员账号）：
 * ```
 * STELLAR_LIVE_TEST=1 STELLAR_ADMIN_EMAIL=... STELLAR_ADMIN_PASSWORD=... \
 *   ./gradlew :shared:core:jvmTest --tests '*LiveFlowTest*'
 * ```
 * 会注册一家测试公司与一名测试司机（邮箱以 qa. 开头、域名 stellarelite.test），
 * 跑完 入驻 → 平台审核 → 加车 → 司机加入并审核 → 录单 → 派车 → 行程 → 行程记录 → 收款 → 报表。
 * 跑完后由平台管理员删除测试公司（测试账号需在 Supabase 后台手动删除）。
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
    fun fleetFlowAgainstRealSupabase() = runBlocking {
        if (!enabled) return@runBlocking
        val adminEmail = System.getenv("STELLAR_ADMIN_EMAIL") ?: error("缺少 STELLAR_ADMIN_EMAIL")
        val adminPassword = System.getenv("STELLAR_ADMIN_PASSWORD") ?: error("缺少 STELLAR_ADMIN_PASSWORD")
        val tag = Random.nextInt(100_000, 999_999)
        val password = "Qa-$tag-pass"

        val platformClient = client()
        val companyClient = client()
        val driverClient = client()
        AuthRepository(platformClient).signIn(adminEmail, adminPassword)
        val platformCompanies = CompanyRepository(platformClient)

        // ---- 公司自助入驻 → 平台审核 ----
        val companyAuth = AuthRepository(companyClient)
        companyAuth.signUpCompany(
            "qa.company.$tag@stellarelite.test", password, "测试老板$tag", "+60123450000", AppLanguage.ZH,
            CompanyApplication("测试旅运$tag", "QA Tours $tag", "", "LP-$tag", "REG-$tag", "Kuala Lumpur"),
        )
        val applicant = companyAuth.currentProfile()!!
        assertEquals(UserRole.ADMIN, applicant.role)
        val companyRepo = CompanyRepository(companyClient)
        val pending = companyRepo.visibleCompanies().single()
        assertEquals(CompanyStatus.PENDING, pending.status)
        val fleet = FleetRepository(companyClient)
        expectFailure("待审核公司录单") { fleet.saveBooking(null, null, booking()) }
        platformCompanies.reviewApplication(pending.id, approve = true, reason = null)
        val company = companyRepo.visibleCompanies().single()
        assertEquals(CompanyStatus.ACTIVE, company.status)

        try {
            // ---- 车辆 ----
            val van = fleet.saveVehicle(
                FleetRepository.VehicleForm(
                    companyId = company.id, plateNumber = "QA $tag", brand = "Toyota", model = "Alphard", color = "Black",
                    vehicleClass = VehicleClass.BUSINESS_VAN, fleetStatus = FleetStatus.ACTIVE, driverId = null,
                    seats = 7, year = 2024, roadTaxExpiry = null, insuranceExpiry = null, permitNo = null, permitExpiry = null,
                    inspectionExpiry = null, odometerKm = 1000, note = null,
                ),
            )

            // ---- 司机用邀请码加入 → 公司审核 ----
            val driverAuth = AuthRepository(driverClient)
            driverAuth.signUp("qa.driver.$tag@stellarelite.test", password, "测试司机$tag", "+6591230000", UserRole.DRIVER, AppLanguage.EN, companyCode = company.joinCode)
            val driverId = driverAuth.currentProfile()!!.id
            DriverRepository(companyClient).setVerification(driverId, DriverVerificationStatus.APPROVED)

            // ---- 录单 → 派车 ----
            val order = fleet.saveBooking(null, null, booking())
            assertEquals(OrderStatus.PENDING, order.status)
            val driverOrders = OrderRepository(driverClient)
            assertTrue(driverOrders.myOrders().none { it.id == order.id }, "未指派时司机看不到")
            fleet.assign(order.id, driverId, van.id)
            assertTrue(driverOrders.myOrders().any { it.id == order.id }, "指派后司机能看到")

            // ---- 行程 + 行程记录 ----
            var current = OrderStatus.ASSIGNED
            while (true) {
                val next = OrderStatus.driverNextStep(current) ?: break
                if (next == OrderStatus.COMPLETED) {
                    FleetRepository(driverClient).saveTripRecord(order.id, TripRecordInput(odometerStart = 1000, odometerEnd = 1080, tollFee = 10.0))
                }
                current = driverOrders.advanceStatus(order.id, next).status
                println("状态 → ${ZhStrings.status(current)}")
            }
            expectFailure("司机改收款") { FleetRepository(driverClient).setPayment(order.id, PaymentStatus.PAID, null, null, null) }
            fleet.setPayment(order.id, PaymentStatus.PAID, null, "转账", null)

            // ---- 报表 ----
            val now = Clock.System.now()
            val total = fleet.report(company.id, now - 7.days, now + 7.days).single { it.dimension == ReportRow.TOTAL }
            assertEquals(1, total.completed)
            assertEquals(380.0, total.revenue)
            assertEquals(380.0, total.collected)
            assertEquals(80, total.distanceKm)
            println("联调通过：tag=$tag")
        } finally {
            platformCompanies.deleteCompany(company.id)
        }
    }

    private fun booking() = BookingInput(
        serviceType = ServiceType.AIRPORT_PICKUP, customerName = "联调客户", pax = 4, flightNo = "MH1",
        pickupAddress = "KLIA T1", dropoffAddress = "KLCC", scheduledAt = Clock.System.now() + 2.hours,
        vehicleClass = VehicleClass.BUSINESS_VAN, cityCode = "KUL", agreedPrice = 380.0,
    )
}
