package com.transitpulse.callbridge

import com.transitpulse.designsystem.IosPushTokens

/** Swift 的 AppDelegate 收到 APNs 设备令牌（十六进制字符串）后调用：`PushBridge.shared.onToken(token: hex)`。 */
object PushBridge {
    fun onToken(token: String) { IosPushTokens.token.value = token }
}
