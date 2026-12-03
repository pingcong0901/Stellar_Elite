package com.stellarelite.core.di

import com.stellarelite.core.data.AuthRepository
import com.stellarelite.core.data.DriverRepository
import com.stellarelite.core.data.OrderRepository
import com.stellarelite.core.data.ReferenceRepository
import com.stellarelite.core.data.SupabaseConfig
import com.stellarelite.core.data.createStellarSupabaseClient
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
}
