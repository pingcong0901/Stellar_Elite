package com.transitpulse.designsystem

import platform.UIKit.UIDevice

actual fun platformDeviceName(): String =
    "${UIDevice.currentDevice.model} · ${UIDevice.currentDevice.systemName} ${UIDevice.currentDevice.systemVersion}"
