package com.stellarelite.core.data

import com.stellarelite.core.model.City
import com.stellarelite.core.model.ExchangeRate
import com.stellarelite.core.model.ExchangeRates
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order as SortOrder

/** 运营城市与汇率等基础数据（所有登录用户可读，只有管理员可改）。 */
class ReferenceRepository(private val supabase: SupabaseClient) {

    suspend fun activeCities(): List<City> =
        supabase.from(Db.CITIES).select {
            filter { eq("is_active", true) }
            order("sort_order", SortOrder.ASCENDING)
        }.decodeList()

    suspend fun exchangeRates(): ExchangeRates =
        ExchangeRates.of(supabase.from(Db.EXCHANGE_RATES).select().decodeList<ExchangeRate>())
}
