package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

/** iOS：窗口外观与底色跟随 App 主题，原生控件透明处不再露出黑色。 */
@Composable
internal actual fun SyncNativeAppearance(dark: Boolean, background: Color) {
    SideEffect {
        val style = if (dark) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight
        val color = UIColor(red = background.red.toDouble(), green = background.green.toDouble(), blue = background.blue.toDouble(), alpha = 1.0)
        UIApplication.sharedApplication.connectedScenes.forEach { scene ->
            (scene as? UIWindowScene)?.windows?.forEach { w ->
                val window = w as? UIWindow ?: return@forEach
                window.overrideUserInterfaceStyle = style
                window.backgroundColor = color
                window.rootViewController?.view?.backgroundColor = color
            }
        }
    }
}
