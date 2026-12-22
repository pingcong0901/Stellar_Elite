package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

actual val hasNativeNavBar: Boolean = false

@Composable
internal actual fun NativeNavBar(title: String, onBack: (() -> Unit)?, collector: BarCollector, modifier: Modifier) = Unit
