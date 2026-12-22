package com.transitpulse.designsystem

import com.transitpulse.designsystem.chat.toByteArray
import com.transitpulse.designsystem.chat.toNSData
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile

@OptIn(ExperimentalForeignApi::class)
actual object LocalBackupStore {
    private fun dir(): String {
        val docs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).firstOrNull() as? String ?: ""
        val d = "$docs/ChatBackup"
        NSFileManager.defaultManager.createDirectoryAtPath(d, withIntermediateDirectories = true, attributes = null, error = null)
        return d
    }
    actual fun write(name: String, bytes: ByteArray): String? {
        val path = "${dir()}/$name"
        return if (bytes.toNSData().writeToFile(path, atomically = true)) path else null
    }
    actual fun read(name: String): ByteArray? = NSData.dataWithContentsOfFile("${dir()}/$name")?.toByteArray()
    actual fun delete(name: String) { NSFileManager.defaultManager.removeItemAtPath("${dir()}/$name", error = null) }
}
