package com.transitpulse.designsystem

import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIAction
import platform.UIKit.UIButton
import platform.UIKit.UILabel
import platform.UIKit.UIFont
import platform.UIKit.UIFontWeightSemibold
import platform.UIKit.NSTextAlignmentCenter
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIButtonConfiguration
import platform.UIKit.UIButtonConfigurationCornerStyleCapsule
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventPrimaryActionTriggered
import platform.UIKit.UIControlEventValueChanged
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIDevice
import platform.UIKit.UIImage
import platform.UIKit.UIImageSymbolConfiguration
import platform.UIKit.UIImageSymbolWeightSemibold
import platform.UIKit.accessibilityLabel
import platform.UIKit.UIMenu
import platform.UIKit.UIMenuElementState
import platform.UIKit.UIMenuOptionsSingleSelection
import platform.UIKit.NSDirectionalRectEdgeTrailing
import platform.UIKit.UIMenuElementAttributesDestructive
import platform.UIKit.UISegmentedControl
import platform.UIKit.UISearchBar
import platform.UIKit.UISearchBarDelegateProtocol
import platform.UIKit.UISearchBarStyle
import platform.UIKit.UIReturnKeyType
import platform.darwin.NSObject

private val iosMajor: Int = UIDevice.currentDevice.systemVersion.substringBefore('.').toIntOrNull() ?: 0

private fun Color.toUi() = UIColor(red = red.toDouble(), green = green.toDouble(), blue = blue.toDouble(), alpha = alpha.toDouble())

/** iOS：原生 UISegmentedControl。 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier, onCard: Boolean) {
    if (onCard) { IosStyleSegmented(options, selected, onSelect, modifier); return }
    val select by rememberUpdatedState(onSelect)
    val current by rememberUpdatedState(selected)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val style = interfaceStyle()
    val key = options.joinToString("|")
    androidx.compose.runtime.key(key) {
        UIKitView(
            factory = {
                UISegmentedControl(items = options).apply {
                    addAction(UIAction.actionWithHandler { _ ->
                        select(selectedSegmentIndex.toInt())
                        // 外部没有接受（例如套餐不含、被拦截弹窗挡下）时恢复成实际选中项
                        scope.launch { kotlinx.coroutines.delay(400); if (selectedSegmentIndex.toInt() != current) selectedSegmentIndex = current.toLong() }
                    }, forControlEvents = UIControlEventValueChanged)
                }
            },
            update = { control ->
                control.overrideUserInterfaceStyle = style
                if (control.selectedSegmentIndex.toInt() != selected) control.selectedSegmentIndex = selected.toLong()
            },
            modifier = modifier.height(32.dp),
            properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true),
        )
    }
}

internal fun symbolImage(name: String, pointSize: Double) =
    UIImage.systemImageNamed(name, withConfiguration = UIImageSymbolConfiguration.configurationWithPointSize(pointSize, weight = UIImageSymbolWeightSemibold))

/** 圆形“+”按钮：iOS 26 起为系统透明液态玻璃（clear glass，图标用主题色），更早为系统灰色半透明圆钮。 */
private fun circleConfiguration(symbol: String, tint: UIColor): UIButtonConfiguration {
    val c = if (iosMajor >= 26) UIButtonConfiguration.clearGlassButtonConfiguration() else UIButtonConfiguration.grayButtonConfiguration()
    c.image = symbolImage(symbol, 22.0)
    c.cornerStyle = UIButtonConfigurationCornerStyleCapsule
    c.baseForegroundColor = tint
    return c
}

internal fun plainConfiguration(symbol: String): UIButtonConfiguration {
    val c = if (iosMajor >= 26) UIButtonConfiguration.glassButtonConfiguration() else UIButtonConfiguration.plainButtonConfiguration()
    c.image = symbolImage(symbol, 17.0)
    c.cornerStyle = UIButtonConfigurationCornerStyleCapsule
    return c
}

internal fun menuOf(actions: List<MenuAction>) = UIMenu.menuWithChildren(actions.map { a ->
    UIAction.actionWithTitle(a.label, image = a.symbol?.let { UIImage.systemImageNamed(it) }, identifier = null) { _ -> a.onClick() }.apply {
        if (a.destructive) attributes = UIMenuElementAttributesDestructive
    }
})

/** iOS：UIButton + 原生 UIMenu（点一下即弹出）。 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformMenuButton(symbol: String, icon: ImageVector, contentDescription: String, actions: List<MenuAction>, circle: Boolean, modifier: Modifier) {
    // 在原生标题栏里：变成 UIBarButtonItem（带 UIMenu）
    if (!circle && registerBarItem(BarItem.Menu(symbol, contentDescription, actions))) return
    val style = interfaceStyle()
    val tint = MaterialTheme.colorScheme.primary.toUi()
    val current by rememberUpdatedState(actions)
    UIKitView(
        factory = {
            UIButton.buttonWithType(UIButtonTypeSystem).apply {
                showsMenuAsPrimaryAction = true
                accessibilityLabel = contentDescription
            }
        },
        update = { b ->
            b.overrideUserInterfaceStyle = style
            b.configuration = if (circle) circleConfiguration(symbol, tint) else plainConfiguration(symbol)
            b.tintColor = tint
            b.menu = menuOf(current)
        },
        modifier = modifier.size(if (circle) 56.dp else 40.dp),
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true),
    )
}

/** iOS：原生圆形按钮。 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformCircleButton(symbol: String, icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier, onDark: Boolean) {
    // 放在彩色卡片上（订阅卡片会倾斜缩放）：原生视图在 Compose 画布下层，透明处会露出黑色方块，也不会跟着卡片倾斜，
    // 所以改用 Compose 画的半透明圆钮
    if (onDark) { MaterialCircleButton(icon, contentDescription, onClick, modifier, true); return }
    val style = interfaceStyle()
    val tint = if (onDark) UIColor.whiteColor else MaterialTheme.colorScheme.primary.toUi()
    val click by rememberUpdatedState(onClick)
    UIKitView(
        factory = {
            UIButton.buttonWithType(UIButtonTypeSystem).apply {
                accessibilityLabel = contentDescription
                addAction(UIAction.actionWithHandler { _ -> click() }, forControlEvents = UIControlEventPrimaryActionTriggered)
            }
        },
        update = { b ->
            b.overrideUserInterfaceStyle = style
            b.configuration = circleConfiguration(symbol, tint)
        },
        modifier = modifier.size(if (onDark) 48.dp else 56.dp),
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true),
    )
}

/** iOS：原生图标按钮（iOS 26 起为玻璃圆钮）。 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformIconButton(symbol: String, icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier, badge: Int) {
    // 在原生标题栏里：变成 UIBarButtonItem
    val barClick = stableClick(onClick)
    if (registerBarItem(BarItem.Icon(symbol, contentDescription, badge, barClick))) return
    val style = interfaceStyle()
    val tint = MaterialTheme.colorScheme.primary.toUi()
    val click by rememberUpdatedState(onClick)
    UIKitView(
        factory = {
            UIButton.buttonWithType(UIButtonTypeSystem).apply {
                accessibilityLabel = contentDescription
                addAction(UIAction.actionWithHandler { _ -> click() }, forControlEvents = UIControlEventPrimaryActionTriggered)
            }
        },
        update = { b ->
            b.overrideUserInterfaceStyle = style
            b.configuration = plainConfiguration(symbol)
            b.tintColor = tint
            setBadge(b, badge)
        },
        modifier = modifier.size(40.dp),
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true),
    )
}

private const val BADGE_TAG = 9_301L

/**
 * 按钮右上角的红色数字角标（原生 UILabel，放在按钮里面）。
 * Compose 画的角标在 iOS 上会被原生按钮盖住，所以角标也用原生视图。
 */
@OptIn(ExperimentalForeignApi::class)
internal fun setBadge(button: UIButton, count: Int) {
    var label = button.viewWithTag(BADGE_TAG) as? UILabel
    if (count <= 0) { label?.removeFromSuperview(); return }
    if (label == null) {
        label = UILabel().apply {
            tag = BADGE_TAG
            textColor = UIColor.whiteColor
            backgroundColor = UIColor(red = 1.0, green = 0.231, blue = 0.188, alpha = 1.0)  // 系统红
            font = UIFont.systemFontOfSize(11.0, weight = UIFontWeightSemibold)
            textAlignment = NSTextAlignmentCenter
            clipsToBounds = true
            layer.cornerRadius = 8.0
            userInteractionEnabled = false
        }
        button.addSubview(label)
    }
    label.text = badgeText(count)
    val width = maxOf(16.0, 8.0 + 7.0 * label.text!!.length)
    label.setFrame(CGRectMake(40.0 - width, 0.0, width, 16.0))
}

/** iOS：原生按钮（标题 + chevron.down）+ UIMenu 单选，当前项打勾。 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformTitleMenu(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val style = interfaceStyle()
    val tint = MaterialTheme.colorScheme.onSurface.toUi()
    val select by rememberUpdatedState(onSelect)
    UIKitView(
        factory = {
            UIButton.buttonWithType(UIButtonTypeSystem).apply { showsMenuAsPrimaryAction = true }
        },
        update = { b ->
            b.overrideUserInterfaceStyle = style
            val c = UIButtonConfiguration.plainButtonConfiguration()
            c.title = title
            c.image = symbolImage("chevron.down", 12.0)
            c.imagePlacement = NSDirectionalRectEdgeTrailing
            c.imagePadding = 4.0
            c.baseForegroundColor = tint
            b.configuration = c
            b.accessibilityLabel = title
            b.menu = UIMenu.menuWithTitle("", image = null, identifier = null, options = UIMenuOptionsSingleSelection,
                children = options.mapIndexed { i, label ->
                    UIAction.actionWithTitle(label, image = null, identifier = null) { _ -> select(i) }.apply {
                        if (i == selected) state = UIMenuElementState.UIMenuElementStateOn
                    }
                })
        },
        modifier = modifier.height(36.dp).widthIn(min = 120.dp, max = 280.dp),
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true),
    )
}

private class SearchBarDelegate : NSObject(), UISearchBarDelegateProtocol {
    var onChange: (String) -> Unit = {}
    override fun searchBar(searchBar: UISearchBar, textDidChange: String) = onChange(textDidChange)
    override fun searchBarSearchButtonClicked(searchBar: UISearchBar) { searchBar.resignFirstResponder() }
}

/** iOS：系统原生 UISearchBar（简洁样式，自带清除按钮与键盘“搜索”键）。 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier) {
    val style = interfaceStyle()
    val delegate = remember { SearchBarDelegate() }
    val change by rememberUpdatedState(onChange)
    delegate.onChange = { change(it) }
    UIKitView(
        factory = {
            UISearchBar().apply {
                searchBarStyle = UISearchBarStyle.UISearchBarStyleMinimal
                this.delegate = delegate
                returnKeyType = UIReturnKeyType.UIReturnKeySearch
            }
        },
        update = { bar ->
            bar.overrideUserInterfaceStyle = style
            bar.placeholder = placeholder
            if ((bar.text ?: "") != value) bar.text = value
        },
        modifier = modifier.fillMaxWidth().height(44.dp),
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true),
    )
}
