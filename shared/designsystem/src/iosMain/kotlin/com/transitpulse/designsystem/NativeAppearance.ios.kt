package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

/** iOS：窗口外观（overrideUserInterfaceStyle）跟随 App 设置；跟随系统时恢复为未指定。第一帧画完后再改。 */
@Composable
internal actual fun SyncNativeAppearance(forceDark: Boolean?) {
    LaunchedEffect(forceDark) {
        withFrameNanos { }
        val style = when (forceDark) {
            true -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
            false -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
            null -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
        }
        runCatching {
            UIApplication.sharedApplication.connectedScenes.forEach { scene ->
                (scene as? UIWindowScene)?.windows?.forEach { w ->
                    (w as? UIWindow)?.takeIf { it.overrideUserInterfaceStyle != style }?.overrideUserInterfaceStyle = style
                }
            }
        }
    }
}
