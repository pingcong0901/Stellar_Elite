package com.stellarelite.passenger

import com.stellarelite.core.model.AppLanguage

/**
 * 临时的常用地点（按城市），用于在接入地图 SDK（Google Maps / Places）之前跑通下单流程。
 * 接入地图后由地点搜索 / 地图选点替换。
 */
data class Place(val cityCode: String, val nameZh: String, val nameEn: String, val lat: Double, val lng: Double) {
    fun name(lang: AppLanguage) = if (lang == AppLanguage.ZH) nameZh else nameEn
}

val PresetPlaces = listOf(
    Place("KUL", "吉隆坡国际机场 KLIA", "KLIA (Kuala Lumpur International Airport)", 2.7456, 101.7099),
    Place("KUL", "吉隆坡国际机场 KLIA2", "klia2", 2.7438, 101.6849),
    Place("KUL", "KLCC 双子塔", "KLCC / Petronas Twin Towers", 3.1579, 101.7123),
    Place("KUL", "武吉免登 Pavilion", "Pavilion Kuala Lumpur", 3.1490, 101.7133),
    Place("KUL", "吉隆坡中央车站 KL Sentral", "KL Sentral", 3.1340, 101.6865),
    Place("KUL", "云顶高原", "Genting Highlands", 3.4236, 101.7932),
    Place("SIN", "樟宜机场 T3", "Changi Airport T3", 1.3555, 103.9867),
    Place("SIN", "滨海湾金沙", "Marina Bay Sands", 1.2834, 103.8607),
    Place("SIN", "乌节路 ION", "ION Orchard", 1.3040, 103.8318),
    Place("SIN", "圣淘沙名胜世界", "Resorts World Sentosa", 1.2565, 103.8203),
    Place("SIN", "莱佛士酒店", "Raffles Hotel", 1.2949, 103.8545),
    Place("SIN", "新加坡博览中心", "Singapore EXPO", 1.3349, 103.9617),
)
