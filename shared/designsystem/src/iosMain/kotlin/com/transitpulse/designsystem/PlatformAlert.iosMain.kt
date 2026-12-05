package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleCancel
import platform.UIKit.UIAlertActionStyleDefault
import platform.UIKit.UIAlertActionStyleDestructive
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

/** iOS：原生 UIAlertController。 */
@Composable
actual fun PlatformAlert(title: String, message: String?, actions: List<AlertAction>, onDismiss: () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    val uiStyle = interfaceStyle()
    DisposableEffect(title, message, actions.map { it.label }) {
        val alert = UIAlertController.alertControllerWithTitle(title, message, UIAlertControllerStyleAlert)
        var handled = false
        actions.forEach { a ->
            val style = when (a.style) {
                AlertAction.Style.CANCEL -> UIAlertActionStyleCancel
                AlertAction.Style.DESTRUCTIVE -> UIAlertActionStyleDestructive
                AlertAction.Style.DEFAULT -> UIAlertActionStyleDefault
            }
            alert.addAction(UIAlertAction.actionWithTitle(a.label, style) { _ -> handled = true; dismiss(); a.onClick() })
        }
        // 弹窗必须有一个按钮；没有时补一个“好”
        if (actions.isEmpty()) alert.addAction(UIAlertAction.actionWithTitle("OK", UIAlertActionStyleCancel) { _ -> handled = true; dismiss() })
        alert.overrideUserInterfaceStyle = uiStyle
        topViewController()?.presentViewController(alert, animated = true, completion = null)
        onDispose { if (!handled) alert.dismissViewControllerAnimated(true, completion = null) }
    }
}

internal fun topViewController(): UIViewController? {
    val window = UIApplication.sharedApplication.connectedScenes
        .mapNotNull { (it as? UIWindowScene)?.windows }
        .flatMap { list -> list.mapNotNull { it as? UIWindow } }
        .firstOrNull { it.isKeyWindow() }
        ?: UIApplication.sharedApplication.keyWindow
    var vc = window?.rootViewController
    while (vc?.presentedViewController != null) vc = vc.presentedViewController
    return vc
}
