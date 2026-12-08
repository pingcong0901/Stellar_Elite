package com.transitpulse.designsystem

import androidx.compose.runtime.remember
import kotlinx.cinterop.useContents
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.timeZoneWithName
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIAction
import platform.UIKit.UIBarButtonItem
import platform.UIKit.UIBarButtonSystemItem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventValueChanged
import platform.UIKit.UIDatePicker
import platform.UIKit.UIDatePickerMode
import platform.UIKit.UIDatePickerStyle
import platform.UIKit.UINavigationController
import platform.UIKit.UISheetPresentationControllerDetent
import platform.UIKit.UISwitch
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController
import platform.UIKit.systemBackgroundColor
import platform.UIKit.navigationItem
import platform.UIKit.modalInPresentation
import platform.UIKit.sheetPresentationController
import kotlin.time.Instant
import com.transitpulse.core.model.today

private val utc get() = NSTimeZone.timeZoneWithName("UTC")!!

@Composable
internal fun interfaceStyle(): UIUserInterfaceStyle =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) UIUserInterfaceStyle.UIUserInterfaceStyleDark
    else UIUserInterfaceStyle.UIUserInterfaceStyleLight

/** iOS：底部弹出原生日历（UIDatePicker inline）。 */
@Composable
actual fun PlatformDatePicker(title: String, initial: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val start = initial ?: today()
    NativePickerSheet(title, UIDatePickerMode.UIDatePickerModeDate, UIDatePickerStyle.UIDatePickerStyleInline, start.utcMillis(), large = true,
        onPick = { ms -> onPick(ms.utcDate()) }, onDismiss = onDismiss)
}

/** iOS：底部弹出原生滚轮时间选择。 */
@Composable
actual fun PlatformTimePicker(title: String, initial: LocalTime?, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val t = initial ?: LocalTime(8, 0)
    val ms = LocalDateTime(LocalDate(2000, 1, 1), t).toInstant(TimeZone.UTC).toEpochMilliseconds()
    NativePickerSheet(title, UIDatePickerMode.UIDatePickerModeTime, UIDatePickerStyle.UIDatePickerStyleWheels, ms, large = false,
        onPick = { v ->
            val dt = Instant.fromEpochMilliseconds(v).toLocalDateTime(TimeZone.UTC)
            onPick(LocalTime(dt.hour, dt.minute))
        }, onDismiss = onDismiss)
}

@OptIn(ExperimentalForeignApi::class)
@Composable
private fun NativePickerSheet(
    title: String, mode: UIDatePickerMode, style: UIDatePickerStyle, initialMillis: Long, large: Boolean,
    onPick: (Long) -> Unit, onDismiss: () -> Unit,
) {
    val pick by rememberUpdatedState(onPick)
    val dismiss by rememberUpdatedState(onDismiss)
    val uiStyle = interfaceStyle()
    DisposableEffect(title, initialMillis) {
        val picker = UIDatePicker()
        picker.datePickerMode = mode
        picker.preferredDatePickerStyle = style
        picker.timeZone = utc
        picker.date = NSDate.dateWithTimeIntervalSince1970(initialMillis / 1000.0)
        picker.translatesAutoresizingMaskIntoConstraints = false

        val vc = UIViewController()
        vc.view.backgroundColor = UIColor.systemBackgroundColor
        vc.view.addSubview(picker)
        val guide = vc.view.safeAreaLayoutGuide
        NSLayoutConstraint.activateConstraints(listOf(
            picker.topAnchor.constraintEqualToAnchor(guide.topAnchor, 8.0),
            picker.leadingAnchor.constraintEqualToAnchor(guide.leadingAnchor, 16.0),
            picker.trailingAnchor.constraintEqualToAnchor(guide.trailingAnchor, -16.0),
        ))
        vc.title = title

        var handled = false
        val nav = UINavigationController(rootViewController = vc)
        fun close(apply: Boolean) {
            if (handled) return
            handled = true
            if (apply) pick((picker.date.timeIntervalSince1970 * 1000).toLong())
            nav.dismissViewControllerAnimated(true, completion = null)
            dismiss()
        }
        vc.navigationItem.leftBarButtonItem = UIBarButtonItem(
            barButtonSystemItem = UIBarButtonSystemItem.UIBarButtonSystemItemCancel,
            primaryAction = UIAction.actionWithHandler { _ -> close(false) },
        )
        vc.navigationItem.rightBarButtonItem = UIBarButtonItem(
            barButtonSystemItem = UIBarButtonSystemItem.UIBarButtonSystemItemDone,
            primaryAction = UIAction.actionWithHandler { _ -> close(true) },
        )
        // 只能用“取消 / 完成”关闭，避免下滑关闭后状态不同步
        nav.modalInPresentation = true
        nav.overrideUserInterfaceStyle = uiStyle
        nav.sheetPresentationController?.let { sheet ->
            sheet.detents = if (large) listOf(UISheetPresentationControllerDetent.largeDetent())
                            else listOf(UISheetPresentationControllerDetent.mediumDetent())
            sheet.prefersGrabberVisible = false
        }
        topViewController()?.presentViewController(nav, animated = true, completion = null)
        onDispose {
            if (!handled) { handled = true; nav.dismissViewControllerAnimated(true, completion = null) }
        }
    }
}

/** iOS：原生 UISwitch。 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean, backdrop: androidx.compose.ui.graphics.Color) {
    val switchSize = remember {
        UISwitch().apply { sizeToFit() }.bounds.useContents { size.width.toFloat() to size.height.toFloat() }
    }
    val current by rememberUpdatedState(checked)
    val change by rememberUpdatedState(onCheckedChange)
    val scope = rememberCoroutineScope()
    UIKitView(
        factory = {
            UISwitch().apply {
                addAction(UIAction.actionWithHandler { _ ->
                    change(on)
                    // 若外部没有接受这次切换（例如被拦截弹窗挡下），稍后恢复成实际状态
                    scope.launch { delay(1500); if (on != current) setOn(current, animated = true) }
                }, forControlEvents = UIControlEventValueChanged)
            }
        },
        // 按系统开关的实际尺寸排版（iOS 26 的开关比旧版宽，写死 51×31 会被裁掉一截）
        modifier = Modifier.size(switchSize.first.dp, switchSize.second.dp),
        update = { sw ->
            if (sw.on != checked) sw.setOn(checked, animated = true)
            sw.enabled = enabled
            // 在彩色卡片上时用卡片实际颜色填满外框，避免透明处露出画布下层的黑色
            if (backdrop.isSpecified) sw.backgroundColor = UIColor(red = backdrop.red.toDouble(), green = backdrop.green.toDouble(), blue = backdrop.blue.toDouble(), alpha = 1.0)
        },
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true),
    )
}
