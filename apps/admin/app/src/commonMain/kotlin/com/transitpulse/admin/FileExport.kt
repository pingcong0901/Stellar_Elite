package com.transitpulse.admin

import androidx.compose.runtime.Composable

/** 导出结果：保存位置（展示给用户），或已打开系统分享。 */
sealed interface ExportResult {
    data class Saved(val location: String) : ExportResult
    data object Shared : ExportResult
    data class Failed(val message: String?) : ExportResult
}

/**
 * 把导出的文件（Excel .xlsx 或 CSV）存到本机：
 * 桌面版存到“下载”文件夹；Android 10+ 存到“下载/TransitPulse”，更早的系统打开分享；
 * iOS / iPadOS 存到 App 的文稿目录，可在“文件”App → 我的 iPad → 途脉后台 中找到。
 */
fun interface FileExporter {
    fun export(fileName: String, bytes: ByteArray, mime: String): ExportResult
}

@Composable
expect fun rememberFileExporter(): FileExporter
