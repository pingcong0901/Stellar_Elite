package com.transitpulse.designsystem

import java.io.File

actual object LocalBackupStore {
    private fun dir() = File(System.getProperty("user.home"), ".transitpulse/backup").apply { mkdirs() }
    actual fun write(name: String, bytes: ByteArray): String? = runCatching {
        File(dir(), name).apply { writeBytes(bytes) }.absolutePath
    }.getOrNull()
    actual fun read(name: String): ByteArray? = runCatching { File(dir(), name).takeIf { it.exists() }?.readBytes() }.getOrNull()
    actual fun delete(name: String) { runCatching { File(dir(), name).delete() } }
}
