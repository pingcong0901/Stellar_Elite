package com.stellarelite.admin

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.stellarelite.core.di.initStellarKoin

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    initStellarKoin()
    ComposeViewport { AdminApp() }
}
