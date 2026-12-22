package com.transitpulse.designsystem

import androidx.compose.runtime.Composable
import io.github.vinceglb.filekit.PlatformFile

/** 桌面端没有相机：用“相册 / 文件”上传扫描件或照片。 */
@Composable
actual fun rememberCameraCapture(onResult: (PlatformFile?) -> Unit): (() -> Unit)? = null
