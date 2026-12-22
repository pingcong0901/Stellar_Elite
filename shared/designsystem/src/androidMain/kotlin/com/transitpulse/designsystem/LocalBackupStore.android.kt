package com.transitpulse.designsystem

import java.io.File

actual object LocalBackupStore {
    private fun dir() = File(AppContext.value.filesDir, "chat_backup").apply { mkdirs() }
    actual fun write(name: String, bytes: ByteArray): String? = runCatching {
        val f = File(dir(), name)
        val tmp = File(dir(), "$name.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) { f.writeBytes(bytes); tmp.delete() }
        f.absolutePath
    }.getOrNull()
    actual fun read(name: String): ByteArray? = runCatching { File(dir(), name).takeIf { it.exists() }?.readBytes() }.getOrNull()
    actual fun delete(name: String) { runCatching { File(dir(), name).delete() } }
}
