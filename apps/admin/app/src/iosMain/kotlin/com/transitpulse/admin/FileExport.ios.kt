package com.transitpulse.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create

/** 存到 App 的“文稿”目录（Info.plist 已开启 UIFileSharingEnabled，可在“文件”App 中看到）。 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberFileExporter(): FileExporter = remember {
    FileExporter { fileName, bytes, _ ->
        runCatching {
            val dir = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).firstOrNull() as? String
                ?: error("无法找到文稿目录")
            val path = uniquePath(dir, fileName)
            val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
            if (!NSFileManager.defaultManager.createFileAtPath(path, data, null)) error("无法写入文件")
            ExportResult.Saved("文件 / Files › 途脉后台 › " + path.substringAfterLast('/'))
        }.getOrElse { ExportResult.Failed(it.message) }
    }
}

private fun uniquePath(dir: String, name: String): String {
    var path = "$dir/$name"
    var n = 1
    while (NSFileManager.defaultManager.fileExistsAtPath(path)) {
        path = "$dir/" + name.substringBeforeLast('.') + " ($n)." + name.substringAfterLast('.')
        n++
    }
    return path
}
