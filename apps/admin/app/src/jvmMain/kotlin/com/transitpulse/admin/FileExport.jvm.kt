package com.transitpulse.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.io.File

@Composable
actual fun rememberFileExporter(): FileExporter = remember {
    FileExporter { fileName, content ->
        runCatching {
            val home = File(System.getProperty("user.home"))
            val dir = listOf(File(home, "Downloads"), File(home, "下载")).firstOrNull { it.isDirectory } ?: home
            val file = uniqueFile(dir, fileName)
            file.writeText(content, Charsets.UTF_8)
            ExportResult.Saved(file.absolutePath)
        }.getOrElse { ExportResult.Failed(it.message) }
    }
}

private fun uniqueFile(dir: File, name: String): File {
    var file = File(dir, name)
    var n = 1
    while (file.exists()) {
        file = File(dir, name.substringBeforeLast('.') + " ($n)." + name.substringAfterLast('.'))
        n++
    }
    return file
}
