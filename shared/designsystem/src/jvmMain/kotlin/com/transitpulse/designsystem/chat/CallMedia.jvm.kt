package com.transitpulse.designsystem.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

// 桌面版：腾讯云 TRTC 没有 JVM SDK，暂不支持通话的声音和画面（界面会提示用手机通话）。

@Composable
actual fun rememberCallMedia(): CallMedia = remember { UnsupportedCallMedia() }

@Composable
actual fun CallLocalVideo(media: CallMedia, modifier: Modifier) { Box(modifier) }

@Composable
actual fun CallRemoteVideo(media: CallMedia, modifier: Modifier) { Box(modifier) }
