@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.transitpulse.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIAction
import platform.UIKit.UIBarButtonItem
import platform.UIKit.UIBarButtonItemStyle
import platform.UIKit.UIBarButtonItemBadge
import platform.Foundation.setValue
import platform.UIKit.UIBlurEffect
import platform.UIKit.UIBlurEffectStyle
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventPrimaryActionTriggered
import platform.UIKit.UIDevice
import platform.UIKit.UIImage
import platform.UIKit.UINavigationBar
import platform.UIKit.UINavigationBarAppearance
import platform.UIKit.UINavigationBarDelegateProtocol
import platform.UIKit.UINavigationItem
import platform.UIKit.UINavigationItemBackButtonDisplayModeMinimal
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIControl
import platform.UIKit.UIView
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlinx.cinterop.useContents
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.UIAccessibilityTraitHeader
import platform.UIKit.UIFont
import platform.UIKit.UIFontWeightSemibold
import platform.UIKit.UILabel
import platform.UIKit.NSLineBreakByTruncatingTail
import platform.UIKit.accessibilityLabel
import platform.UIKit.labelColor
import platform.UIKit.accessibilityTraits
import platform.UIKit.isAccessibilityElement
import platform.darwin.NSObject

private val navIosMajor: Int = UIDevice.currentDevice.systemVersion.substringBefore('.').toIntOrNull() ?: 0

actual val hasNativeNavBar: Boolean = true

private fun Color.toUiColor() = UIColor(red = red.toDouble(), green = green.toDouble(), blue = blue.toDouble(), alpha = alpha.toDouble())

/** 返回键：系统返回按钮点下去时会询问委托，交给 Compose 处理，不让系统自己弹出条目。 */
private class NavBarDelegate : NSObject(), UINavigationBarDelegateProtocol {
    var onBack: () -> Unit = {}
    override fun navigationBar(navigationBar: UINavigationBar, shouldPopItem: UINavigationItem): Boolean {
        onBack()
        return false
    }
}

/** 委托是弱引用，必须由 Compose 持有；同时记住当前条目，内容不变时不重建。 */
private class NavBarHolder {
    val delegate = NavBarDelegate()
    val backItem = UINavigationItem(title = "").apply {
        backButtonDisplayMode = UINavigationItemBackButtonDisplayModeMinimal
    }
    val item = UINavigationItem(title = "")
    /** 标题自己画在标题栏正中：系统标题在右侧按钮多时会被挤到左边，界面规范要求标题永远居中。 */
    val titleLabel = UILabel().apply {
        font = UIFont.systemFontOfSize(17.0, weight = UIFontWeightSemibold)
        textColor = UIColor.labelColor
        textAlignment = NSTextAlignmentCenter
        lineBreakMode = NSLineBreakByTruncatingTail
        isAccessibilityElement = true
        accessibilityTraits = UIAccessibilityTraitHeader
        translatesAutoresizingMaskIntoConstraints = false
    }
    var leadingLimit: NSLayoutConstraint? = null
    var trailingLimit: NSLayoutConstraint? = null
    var hasBack: Boolean? = null
    var signature: List<BarItem> = emptyList()
}

@OptIn(ExperimentalForeignApi::class)
/**
 * 标题可用的左右边界：量出标题栏里返回键与右侧按钮（都是 UIControl）的实际位置。
 * 标题优先居中；按钮太多放不下时宁可略偏，也不压到按钮上（长标题末尾省略）。
 */
private fun applyTitleLimits(bar: UINavigationBar, holder: NavBarHolder) {
    bar.layoutIfNeeded()
    val width = bar.bounds.useContents { size.width }
    if (width <= 0.0) return
    var left = 16.0
    var right = width - 16.0
    fun scan(v: UIView) {
        if (v === holder.titleLabel) return
        if (v is UIControl && !v.hidden && v.alpha > 0.01) {
            v.convertRect(v.bounds, toView = bar).useContents {
                val minX = origin.x; val maxX = origin.x + size.width
                if (size.width > 0.0 && size.width < width / 2) {
                    if (maxX <= width / 2) left = maxOf(left, maxX) else if (minX >= width / 2) right = minOf(right, minX)
                }
            }
        }
        v.subviews.forEach { scan(it as UIView) }
    }
    scan(bar)
    holder.leadingLimit?.constant = left + 8.0
    holder.trailingLimit?.constant = -(width - right + 8.0)
}

private fun barButton(item: BarItem, tint: UIColor, error: UIColor): UIBarButtonItem = when (item) {
    is BarItem.Icon -> if (item.badge > 0 && navIosMajor >= 26) {
        // iOS 26：系统标题栏按钮自带角标（UIBarButtonItem.badge，Kotlin 绑定没有 setter，用 KVC 设置）
        UIBarButtonItem(image = UIImage.systemImageNamed(item.symbol), style = UIBarButtonItemStyle.UIBarButtonItemStylePlain, target = null, action = null).apply {
            primaryAction = UIAction.actionWithTitle("", image = UIImage.systemImageNamed(item.symbol), identifier = null) { _ -> item.onClick() }
            accessibilityLabel = item.label
            runCatching { setValue(UIBarButtonItemBadge.badgeWithCount(item.badge.coerceAtMost(99).toULong()), forKey = "badge") }
        }
    } else if (item.badge > 0) {
        // 带角标（通知铃铛）：原生 UIButton + 原生角标 UILabel 作为自定义视图
        val button = UIButton.buttonWithType(UIButtonTypeSystem).apply {
            configuration = plainConfiguration(item.symbol)
            tintColor = tint
            accessibilityLabel = item.label
            setFrame(CGRectMake(0.0, 0.0, 40.0, 40.0))
            addAction(UIAction.actionWithHandler { _ -> item.onClick() }, forControlEvents = UIControlEventPrimaryActionTriggered)
        }
        setBadge(button, item.badge)
        UIBarButtonItem(customView = button)
    } else {
        UIBarButtonItem(image = UIImage.systemImageNamed(item.symbol), style = UIBarButtonItemStyle.UIBarButtonItemStylePlain, target = null, action = null).apply {
            primaryAction = UIAction.actionWithTitle("", image = UIImage.systemImageNamed(item.symbol), identifier = null) { _ -> item.onClick() }
            accessibilityLabel = item.label
        }
    }
    is BarItem.Menu -> UIBarButtonItem(image = UIImage.systemImageNamed(item.symbol), style = UIBarButtonItemStyle.UIBarButtonItemStylePlain, target = null, action = null).apply {
        menu = menuOf(item.actions)
        accessibilityLabel = item.label
    }
    is BarItem.Label -> UIBarButtonItem(title = item.label, style = UIBarButtonItemStyle.UIBarButtonItemStylePlain, target = null, action = null).apply {
        primaryAction = UIAction.actionWithTitle(item.label, image = null, identifier = null) { _ -> item.onClick() }
        enabled = item.enabled
        if (item.destructive) tintColor = error
    }
}

@OptIn(ExperimentalForeignApi::class, ExperimentalComposeUiApi::class)
@Composable
internal actual fun NativeNavBar(title: String, onBack: (() -> Unit)?, collector: BarCollector, modifier: Modifier) {
    val holder = remember { NavBarHolder() }
    val back by rememberUpdatedState(onBack)
    holder.delegate.onBack = { back?.invoke() }
    val style = interfaceStyle()
    val tint = MaterialTheme.colorScheme.primary.toUiColor()
    val error = MaterialTheme.colorScheme.error.toUiColor()
    // 在组合里读取登记的按钮：按钮变化时重新组合，update 随之执行
    val items = collector.ordered
    UIKitView(
        factory = {
            UINavigationBar().apply {
                delegate = holder.delegate
                translucent = true
                prefersLargeTitles = false
                // 系统毛玻璃背景（iOS 26 起按钮自动是液态玻璃）
                val look = UINavigationBarAppearance().apply {
                    configureWithDefaultBackground()
                    backgroundEffect = UIBlurEffect.effectWithStyle(
                        if (navIosMajor >= 26) UIBlurEffectStyle.UIBlurEffectStyleSystemThinMaterial
                        else UIBlurEffectStyle.UIBlurEffectStyleSystemChromeMaterial,
                    )
                }
                standardAppearance = look
                scrollEdgeAppearance = look
                compactAppearance = look
                addSubview(holder.titleLabel)
                // 居中是“高优先级”而不是必须：放不下时让位给左右边界（不压按钮）
                val center = holder.titleLabel.centerXAnchor.constraintEqualToAnchor(centerXAnchor).apply { priority = 750f }
                holder.leadingLimit = holder.titleLabel.leadingAnchor.constraintGreaterThanOrEqualToAnchor(leadingAnchor, constant = 60.0)
                holder.trailingLimit = holder.titleLabel.trailingAnchor.constraintLessThanOrEqualToAnchor(trailingAnchor, constant = -60.0)
                NSLayoutConstraint.activateConstraints(listOf(
                    center,
                    holder.titleLabel.centerYAnchor.constraintEqualToAnchor(centerYAnchor),
                    holder.leadingLimit!!, holder.trailingLimit!!,
                ))
            }
        },
        update = { bar ->
            // 跟随 App 内选择的浅色 / 深色
            bar.overrideUserInterfaceStyle = style
            bar.tintColor = tint
            holder.titleLabel.text = title
            holder.titleLabel.accessibilityLabel = title
            val hasBack = onBack != null
            if (holder.hasBack != hasBack) {
                // 有返回：先放一个空标题的上一级条目，系统就会画出原生返回键（只显示箭头）
                bar.setItems(if (hasBack) listOf(holder.backItem, holder.item) else listOf(holder.item), animated = false)
                holder.hasBack = hasBack
            }
            if (items != holder.signature) {
                // UIKit 的右侧按钮从右往左排
                holder.item.rightBarButtonItems = items.reversed().map { barButton(it, tint, error) }
                holder.signature = items
            }
            bar.bringSubviewToFront(holder.titleLabel)
            // 等系统把按钮排好后再量边界（同步量时按钮还没布局）
            dispatch_async(dispatch_get_main_queue()) { applyTitleLimits(bar, holder) }
        },
        modifier = modifier,
        // 放在 Compose 内容之上，系统毛玻璃才能透出下面滚动的内容
        properties = UIKitInteropProperties(
            interactionMode = UIKitInteropInteractionMode.NonCooperative,
            isNativeAccessibilityEnabled = true,
            placedAsOverlay = true,
        ),
    )
}
