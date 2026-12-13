package com.transitpulse.designsystem

import androidx.compose.runtime.Composable

@Composable
actual fun PlatformAlert(title: String, message: String?, actions: List<AlertAction>, onDismiss: () -> Unit) =
    MaterialAlert(title, message, actions, onDismiss)

@Composable
actual fun PlatformActionSheet(title: String?, actions: List<AlertAction>, onDismiss: () -> Unit) =
    MaterialAlert(title.orEmpty(), null, actions, onDismiss)
