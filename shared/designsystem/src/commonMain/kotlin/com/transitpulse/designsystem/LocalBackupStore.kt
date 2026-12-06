package com.transitpulse.designsystem

/**
 * 本机备份文件（像 WhatsApp 的本机聊天备份）：存在 App 私有目录，不上传到任何服务器。
 * Android = 应用内部存储 files/chat_backup；iOS = 文稿目录 ChatBackup（随系统 iCloud / 电脑备份）；桌面 = ~/.transitpulse/backup。
 */
expect object LocalBackupStore {
    /** 写入（覆盖），返回保存位置；失败返回 null。 */
    fun write(name: String, bytes: ByteArray): String?
    fun read(name: String): ByteArray?
    fun delete(name: String)
}
