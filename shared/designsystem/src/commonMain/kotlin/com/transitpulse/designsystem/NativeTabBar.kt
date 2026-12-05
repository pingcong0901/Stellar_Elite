package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** iOS 使用系统原生 UITabBar（iOS 26 起为“液态玻璃”样式）；Android / 桌面用 Material 底部导航。 */
expect val hasNativeTabBar: Boolean

/** 原生底部栏的高度（不含底部安全区），单位 dp。 */
expect val nativeTabBarHeight: Int

/** 原生底部栏；[tabs] 的 [TabItem.symbol] 为 SF Symbols 名称。仅在 [hasNativeTabBar] 为 true 时调用。 */
@Composable
expect fun NativeTabBar(tabs: List<TabItem>, selected: String, onSelect: (String) -> Unit, modifier: Modifier)
