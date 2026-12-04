package com.transitpulse.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding

/** 存到 App 的“文稿”目录（Info.plist 已开启 UIFileSharingEnabled，可在“文件”App 中看到）。 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberFileExporter(): FileExporter = remember {
    FileExporter { fileName, content ->
        runCatching {
            val dir = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).firstOrNull() as? String
                ?: error("无法找到文稿目录")
            val path = "$dir/$fileName"
            val data = NSString.create(string = content).dataUsingEncoding(NSUTF8StringEncoding) ?: error("编码失败")
            if (!NSFileManager.defaultManager.createFileAtPath(path, data, null)) error("无法写入文件")
            ExportResult.Saved("文件 / Files › 途脉后台 › $fileName")
        }.getOrElse { ExportResult.Failed(it.message) }
    }
}
