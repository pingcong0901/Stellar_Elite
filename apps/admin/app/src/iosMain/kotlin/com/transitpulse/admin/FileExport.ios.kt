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
import platform.Foundation.NSURL
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController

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
            presentShareSheet(path)
            ExportResult.Saved("文件 / Files › 途脉后台 › " + path.substringAfterLast('/'))
        }.getOrElse { ExportResult.Failed(it.message) }
    }
}

/** 打开系统分享面板（隔空投送、邮件、存储到“文件”等）；iPad 上从屏幕中央弹出。 */
@OptIn(ExperimentalForeignApi::class)
private fun presentShareSheet(path: String) {
    val url = NSURL.fileURLWithPath(path)
    val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
    val top = topController() ?: return
    sheet.popoverPresentationController?.let { pop ->
        pop.sourceView = top.view
        pop.sourceRect = top.view.bounds.useContents { CGRectMake(size.width / 2, size.height / 2, 1.0, 1.0) }
        pop.permittedArrowDirections = 0u
    }
    top.presentViewController(sheet, animated = true, completion = null)
}

private fun topController(): UIViewController? {
    val window = UIApplication.sharedApplication.connectedScenes
        .mapNotNull { (it as? UIWindowScene)?.windows }
        .flatMap { list -> list.mapNotNull { it as? UIWindow } }
        .firstOrNull { it.isKeyWindow() }
    var vc = window?.rootViewController
    while (vc?.presentedViewController != null) vc = vc.presentedViewController
    return vc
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
