package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

actual val hasNativeTabBar: Boolean = false
actual val nativeTabBarHeight: Int = 0
actual val nativeTabBarExtendsToBottom: Boolean = false

@Composable
actual fun NativeTabBar(tabs: List<TabItem>, selected: String, onSelect: (String) -> Unit, modifier: Modifier) = Unit
