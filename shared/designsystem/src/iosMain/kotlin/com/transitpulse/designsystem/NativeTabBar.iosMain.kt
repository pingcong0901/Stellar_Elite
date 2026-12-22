package com.transitpulse.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitInteropSafeAreaInsetsPolicy
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIBlurEffect
import platform.UIKit.UIBlurEffectStyle
import platform.UIKit.UIColor
import platform.UIKit.UITabBarAppearance
import platform.UIKit.UIDevice
import platform.UIKit.UIImage
import platform.UIKit.UITabBar
import platform.UIKit.UITabBarDelegateProtocol
import platform.UIKit.UITabBarItem
import platform.UIKit.UIUserInterfaceStyle
import platform.darwin.NSObject

private val iosMajor: Int = UIDevice.currentDevice.systemVersion.substringBefore('.').toIntOrNull() ?: 0

actual val hasNativeTabBar: Boolean = true

actual val nativeTabBarHeight: Int = 49

actual val nativeTabBarExtendsToBottom: Boolean = iosMajor >= 26

private class TabBarDelegate : NSObject(), UITabBarDelegateProtocol {
    var onSelect: (Int) -> Unit = {}
    override fun tabBar(tabBar: UITabBar, didSelectItem: UITabBarItem) = onSelect(didSelectItem.tag.toInt())
}

/** UITabBar 的委托是弱引用，必须由 Compose 持有；同时记住当前条目，标签不变时只更新角标与选中项。 */
private class TabBarHolder {
    val delegate = TabBarDelegate()
    var signature: List<String> = emptyList()
    var items: List<UITabBarItem> = emptyList()
}

private fun Color.toUi() = UIColor(red = red.toDouble(), green = green.toDouble(), blue = blue.toDouble(), alpha = alpha.toDouble())

@OptIn(ExperimentalForeignApi::class, ExperimentalComposeUiApi::class)
@Composable
actual fun NativeTabBar(tabs: List<TabItem>, selected: String, onSelect: (String) -> Unit, modifier: Modifier) {
    val currentTabs by rememberUpdatedState(tabs)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val holder = remember { TabBarHolder() }
    holder.delegate.onSelect = { index -> currentTabs.getOrNull(index)?.let { currentOnSelect(it.key) } }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tint = MaterialTheme.colorScheme.primary
    UIKitView(
        factory = {
            UITabBar().apply {
                delegate = holder.delegate
                translucent = true
                if (iosMajor < 26) {
                    // iOS 26 起系统自动绘制悬浮玻璃胶囊；更早的系统手动做成同样的胶囊：毛玻璃 + 圆角
                    val look = UITabBarAppearance().apply {
                        configureWithTransparentBackground()
                        backgroundEffect = UIBlurEffect.effectWithStyle(UIBlurEffectStyle.UIBlurEffectStyleSystemChromeMaterial)
                    }
                    standardAppearance = look
                    scrollEdgeAppearance = look
                    layer.cornerRadius = nativeTabBarHeight / 2.0
                    layer.masksToBounds = true
                }
            }
        },
        update = { bar ->
            // 跟随 App 内选择的浅色 / 深色，而不只是系统设置
            bar.overrideUserInterfaceStyle = if (dark) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight
            bar.tintColor = tint.toUi()
            val signature = tabs.map { it.key + "|" + it.label + "|" + it.symbol }
            if (signature != holder.signature) {
                holder.items = tabs.mapIndexed { i, t ->
                    UITabBarItem(title = t.label, image = UIImage.systemImageNamed(t.symbol), tag = i.toLong())
                }
                bar.setItems(holder.items, animated = false)
                holder.signature = signature
            }
            tabs.forEachIndexed { i, t ->
                holder.items.getOrNull(i)?.badgeValue = when {
                    t.badge <= 0 -> null
                    t.badge > 99 -> "99+"
                    else -> t.badge.toString()
                }
            }
            bar.selectedItem = holder.items.getOrNull(tabs.indexOfFirst { it.key == selected })
        },
        modifier = modifier,
        // 放在 Compose 内容之上，玻璃效果才能透出下面滚动的内容
        properties = UIKitInteropProperties(
            interactionMode = UIKitInteropInteractionMode.NonCooperative,
            isNativeAccessibilityEnabled = true,
            placedAsOverlay = true,
            // 把系统底部安全区交给 UITabBar，它才会像系统标准底部栏一样排版（图标 + 文字、胶囊尺寸与位置）
            safeAreaInsetsPolicy = UIKitInteropSafeAreaInsetsPolicy.Inherit,
        ),
    )
}
