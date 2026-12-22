package com.transitpulse.designsystem

actual fun platformDeviceName(): String =
    listOfNotNull(System.getProperty("os.name"), System.getProperty("os.version")).joinToString(" ").ifBlank { "Desktop" }
