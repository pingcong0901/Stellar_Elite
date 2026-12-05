package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import io.github.vinceglb.filekit.PlatformFile

/**
 * 相机拍照（证件）。手机端返回打开相机的函数；桌面端没有相机入口，返回 null。
 * 用户取消或拒绝相机权限时 [onResult] 收到 null。
 */
@Composable
expect fun rememberCameraCapture(onResult: (PlatformFile?) -> Unit): (() -> Unit)?
