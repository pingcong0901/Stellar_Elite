package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// 桌面版没有系统推送：App 开着时由实时连接收讯息。
private val none = MutableStateFlow<String?>(null)

@Composable
actual fun rememberPushToken(): StateFlow<String?> = none

actual val pushPlatform: String? = null
actual val pushEnvironment: String = "production"
