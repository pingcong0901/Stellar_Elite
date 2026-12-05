package com.transitpulse.admin

import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberFileExporter(): FileExporter {
    val context = LocalContext.current
    return remember(context) {
        FileExporter { fileName, bytes, mime ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // Android 10+：写入公共“下载”目录，不需要存储权限
                    val folder = Environment.DIRECTORY_DOWNLOADS + "/TransitPulse"
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("无法创建文件")
                    resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("无法写入文件")
                    ExportResult.Saved("$folder/$fileName")
                } else {
                    // Android 8–9：存到本 App 的“下载”目录（不需要存储权限，可用文件管理器在 Android/data 下找到）
                    val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                    val file = java.io.File(dir, fileName)
                    file.writeBytes(bytes)
                    ExportResult.Saved(file.absolutePath)
                }
            }.getOrElse { ExportResult.Failed(it.message) }
        }
    }
}
