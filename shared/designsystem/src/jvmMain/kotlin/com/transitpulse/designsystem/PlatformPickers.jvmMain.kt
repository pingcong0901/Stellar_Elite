package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

@Composable
actual fun PlatformDatePicker(title: String, initial: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) =
    MaterialDatePicker(initial, onPick, onDismiss)

@Composable
actual fun PlatformTimePicker(title: String, initial: LocalTime?, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) =
    MaterialTimePicker(title, initial, onPick, onDismiss)

@Composable
actual fun PlatformSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean, backdrop: androidx.compose.ui.graphics.Color) =
    MaterialSwitch(checked, onCheckedChange, enabled)
