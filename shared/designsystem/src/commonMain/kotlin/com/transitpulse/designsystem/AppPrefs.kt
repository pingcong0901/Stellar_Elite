package com.transitpulse.designsystem

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 文字大小：小 / 中（默认）/ 大，在系统字体大小的基础上再缩放。 */
enum class TextSizePref(val scale: Float) { SMALL(0.88f), MEDIUM(1f), LARGE(1.15f) }

/** 聊天自动备份频率。 */
enum class BackupFrequency(val days: Int) { DAILY(1), WEEKLY(7), MONTHLY(30) }

/**
 * 本机设置（每台设备各自保存，不上传）：文字大小、同步开关、聊天备份。
 * 同步默认关闭：用户在设置里打开后才自动刷新（减轻服务器压力）；关闭时只在打开页面或下拉时刷新。
 */
object AppPrefs {
    private const val K_TEXT = "pref_text_size"
    private const val K_SYNC_MESSAGES = "pref_sync_messages"
    private const val K_SYNC_DATA = "pref_sync_data"
    private const val K_BACKUP = "pref_chat_backup"
    private const val K_BACKUP_FREQ = "pref_chat_backup_frequency"

    var textSize by mutableStateOf(runCatching { TextSizePref.valueOf(LocalFlags.getString(K_TEXT) ?: "") }.getOrDefault(TextSizePref.MEDIUM))
        private set
    /** 同步讯息：聊天实时接收、会话列表与未读角标自动刷新。 */
    var syncMessages by mutableStateOf(LocalFlags.get(K_SYNC_MESSAGES))
        private set
    /** 同步数据：首页、订单、定位、司机任务自动刷新。 */
    var syncData by mutableStateOf(LocalFlags.get(K_SYNC_DATA))
        private set
    var chatBackup by mutableStateOf(LocalFlags.get(K_BACKUP))
        private set
    var backupFrequency by mutableStateOf(runCatching { BackupFrequency.valueOf(LocalFlags.getString(K_BACKUP_FREQ) ?: "") }.getOrDefault(BackupFrequency.WEEKLY))
        private set

    fun updateTextSize(v: TextSizePref) { textSize = v; LocalFlags.setString(K_TEXT, v.name) }
    fun updateSyncMessages(v: Boolean) { syncMessages = v; LocalFlags.set(K_SYNC_MESSAGES, v) }
    fun updateSyncData(v: Boolean) { syncData = v; LocalFlags.set(K_SYNC_DATA, v) }
    fun updateChatBackup(v: Boolean) { chatBackup = v; LocalFlags.set(K_BACKUP, v) }
    fun updateBackupFrequency(v: BackupFrequency) { backupFrequency = v; LocalFlags.setString(K_BACKUP_FREQ, v.name) }
}

/**
 * 页面数据加载：进入页面时加载一次；打开“同步数据”（或 [messages] 时“同步讯息”）后每 [intervalMs] 自动刷新。
 */
@Composable
fun AutoRefresh(intervalMs: Long, vararg keys: Any?, messages: Boolean = false, block: suspend () -> Unit) {
    val enabled = if (messages) AppPrefs.syncMessages else AppPrefs.syncData
    val current by rememberUpdatedState(block)
    LaunchedEffect(enabled, *keys) {
        current()
        if (!enabled) return@LaunchedEffect
        while (true) {
            delay(intervalMs)
            current()
        }
    }
}

/** 下拉刷新（同步关闭时用户手动刷新的入口）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableBox(onRefresh: suspend () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; runCatching { onRefresh() }; refreshing = false } },
        modifier = modifier,
    ) { content() }
}
