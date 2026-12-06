package com.transitpulse.core.di

import com.transitpulse.core.data.AuthRepository
import com.transitpulse.core.data.ChatRepository
import com.transitpulse.core.data.CompanyRepository
import com.transitpulse.core.data.ComplianceRepository
import com.transitpulse.core.data.StaffRepository
import com.transitpulse.core.data.VerificationRepository
import com.transitpulse.core.data.SubscriptionRepository
import com.transitpulse.core.data.MessageRepository
import com.transitpulse.core.data.LocationRepository
import com.transitpulse.core.data.AdvancedRepository
import com.transitpulse.core.data.OperationsRepository
import com.transitpulse.core.data.DriverRepository
import com.transitpulse.core.data.FleetRepository
import com.transitpulse.core.data.OrderRepository
import com.transitpulse.core.data.ReferenceRepository
import com.transitpulse.core.data.SupabaseConfig
import com.transitpulse.core.data.createStellarSupabaseClient
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools

/** 各端入口（Android Application / iOS MainViewController / main()）调用一次；重复调用安全。 */
fun initStellarKoin(config: SupabaseConfig = SupabaseConfig.Default, vararg extraModules: Module) {
    if (KoinPlatformTools.defaultContext().getOrNull() != null) return
    startKoin { modules(listOf(coreModule(config)) + extraModules) }
}

/** 三端共用的依赖注入模块。各端启动时调用 startKoin { modules(coreModule()) }。 */
fun coreModule(config: SupabaseConfig = SupabaseConfig.Default): Module = module {
    single { createStellarSupabaseClient(config) }
    single { AuthRepository(get()) }
    single { OrderRepository(get()) }
    single { DriverRepository(get()) }
    single { ReferenceRepository(get()) }
    single { CompanyRepository(get()) }
    single { FleetRepository(get()) }
    single { ComplianceRepository(get()) }
    single { com.transitpulse.core.data.PrivacyRepository(get()) }
    single { com.transitpulse.core.data.PushRepository(get()) }
    single { StaffRepository(get()) }
    single { VerificationRepository(get()) }
    single { SubscriptionRepository(get()) }
    single { MessageRepository(get()) }
    single { LocationRepository(get()) }
    single { OperationsRepository(get()) }
    single { AdvancedRepository(get()) }
    single { ChatRepository(get()) }
    single { com.transitpulse.core.data.ProfileRepository(get()) }
}
