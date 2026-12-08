package com.transitpulse.designsystem

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import com.transitpulse.core.i18n.verification
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

// =====================================================================
// 日期 / 时间选择与开关：iOS 用系统原生（UIDatePicker、UISwitch），其他平台用 Material。
// =====================================================================

/** 选日期（弹出）；选好调用 [onPick]，取消或选好后都会调用 [onDismiss]。 */
@Composable
expect fun PlatformDatePicker(title: String, initial: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit)

/** 选时间（24 小时制）。 */
@Composable
expect fun PlatformTimePicker(title: String, initial: LocalTime?, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit)

/**
 * 开关。[backdrop]：开关所在处的底色（放在彩色卡片上时传入卡片实际颜色）。
 * iOS 原生开关在 Compose 画布下层，透明处会露出黑色方块，用这个颜色填满开关外框。
 */
@Composable
expect fun PlatformSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    backdrop: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
)

internal fun LocalDate.utcMillis() = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
internal fun Long.utcDate() = Instant.fromEpochMilliseconds(this).toLocalDateTime(TimeZone.UTC).date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MaterialDatePicker(initial: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val v = strings.verification
    val state = rememberDatePickerState(initialSelectedDateMillis = initial?.utcMillis())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { state.selectedDateMillis?.utcDate()?.let(onPick); onDismiss() }) { Text(v.confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(v.cancel) } },
    ) { DatePicker(state = state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MaterialTimePicker(title: String, initial: LocalTime?, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val v = strings.verification
    val state = rememberTimePickerState(initialHour = initial?.hour ?: 8, initialMinute = initial?.minute ?: 0, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onPick(LocalTime(state.hour, state.minute)); onDismiss() }) { Text(v.confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(v.cancel) } },
    )
}

@Composable
internal fun MaterialSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean) =
    Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
