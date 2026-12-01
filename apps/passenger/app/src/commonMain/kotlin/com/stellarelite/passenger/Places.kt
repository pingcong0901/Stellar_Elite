package com.stellarelite.passenger

/**
 * 临时的常用地点列表，用于在接入地图 SDK（如高德）之前跑通下单流程。
 * 接入地图后由地点搜索 / 地图选点替换。
 */
data class Place(val name: String, val lat: Double, val lng: Double)

val PresetPlaces = listOf(
    Place("上海浦东国际机场 T2", 31.1443, 121.8083),
    Place("上海虹桥站", 31.1947, 121.3203),
    Place("外滩华尔道夫酒店", 31.2397, 121.4900),
    Place("陆家嘴金融中心", 31.2397, 121.4998),
    Place("静安嘉里中心", 31.2246, 121.4469),
    Place("上海国际会议中心", 31.2410, 121.4960),
)
