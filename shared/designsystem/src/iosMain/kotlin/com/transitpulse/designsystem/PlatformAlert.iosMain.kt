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
import platform.UIKit.UIAlertControllerStyleActionSheet
import kotlinx.cinterop.useContents
import platform.UIKit.popoverPresentationController
import com.transitpulse.core.i18n.fleet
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

/** iOS：原生底部选项表（UIAlertController action sheet；iPad 上以浮窗显示在屏幕中央）。 */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@Composable
actual fun PlatformActionSheet(title: String?, actions: List<AlertAction>, onDismiss: () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    val uiStyle = interfaceStyle()
    val cancelLabel = strings.fleet.cancel
    DisposableEffect(title, actions.map { it.label }) {
        val sheet = UIAlertController.alertControllerWithTitle(title, null, UIAlertControllerStyleActionSheet)
        var handled = false
        actions.forEach { a ->
            val style = when (a.style) {
                AlertAction.Style.CANCEL -> UIAlertActionStyleCancel
                AlertAction.Style.DESTRUCTIVE -> UIAlertActionStyleDestructive
                AlertAction.Style.DEFAULT -> UIAlertActionStyleDefault
            }
            sheet.addAction(UIAlertAction.actionWithTitle(a.label, style) { _ -> handled = true; dismiss(); a.onClick() })
        }
        // 必须有取消项（点空白处关闭）
        if (actions.none { it.style == AlertAction.Style.CANCEL })
            sheet.addAction(UIAlertAction.actionWithTitle(cancelLabel, UIAlertActionStyleCancel) { _ -> handled = true; dismiss() })
        sheet.overrideUserInterfaceStyle = uiStyle
        val top = topViewController()
        // iPad：选项表必须指定浮窗位置，否则会闪退
        sheet.popoverPresentationController?.let { pop ->
            top?.view?.let { v ->
                pop.sourceView = v
                pop.sourceRect = v.bounds.useContents { platform.CoreGraphics.CGRectMake(size.width / 2, size.height / 2, 0.0, 0.0) }
                pop.permittedArrowDirections = 0uL
            }
        }
        top?.presentViewController(sheet, animated = true, completion = null)
        onDispose { if (!handled) sheet.dismissViewControllerAnimated(true, completion = null) }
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
