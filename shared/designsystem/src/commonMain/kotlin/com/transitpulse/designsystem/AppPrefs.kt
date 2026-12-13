package com.transitpulse.designsystem

import androidx.compose.foundation.layout.padding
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
 * 设置：文字大小、聊天备份保存在本机；同步讯息 / 同步数据是账号设置（保存在服务器 profiles，决定服务器保存期限）。
 * 开启“同步数据”时，文字大小与备份设置也保存到服务器（profiles.app_settings），换设备登录后自动恢复。
 */
object AppPrefs {
    private const val K_TEXT = "pref_text_size"
    private const val K_BACKUP = "pref_chat_backup"
    private const val K_BACKUP_FREQ = "pref_chat_backup_frequency"

    var textSize by mutableStateOf(runCatching { TextSizePref.valueOf(LocalFlags.getString(K_TEXT) ?: "") }.getOrDefault(TextSizePref.MEDIUM))
        private set
    /** 同步讯息（账号设置，镜像自 profiles.sync_messages）。 */
    var syncMessages by mutableStateOf(false)
        private set
    /** 同步数据（账号设置，镜像自 profiles.sync_data）。 */
    var syncData by mutableStateOf(false)
        private set
    var chatBackup by mutableStateOf(LocalFlags.get(K_BACKUP))
        private set
    var backupFrequency by mutableStateOf(runCatching { BackupFrequency.valueOf(LocalFlags.getString(K_BACKUP_FREQ) ?: "") }.getOrDefault(BackupFrequency.WEEKLY))
        private set

    fun updateTextSize(v: TextSizePref) { textSize = v; LocalFlags.setString(K_TEXT, v.name) }
    fun updateChatBackup(v: Boolean) { chatBackup = v; LocalFlags.set(K_BACKUP, v) }
    fun updateBackupFrequency(v: BackupFrequency) { backupFrequency = v; LocalFlags.setString(K_BACKUP_FREQ, v.name) }

    /** 登录 / 资料更新后：同步开关跟随账号；开了同步数据就套用服务器上的个人设置。 */
    fun applyProfile(p: com.transitpulse.core.model.Profile) {
        syncMessages = p.syncMessages
        syncData = p.syncData
        val s = p.appSettings ?: return
        if (!p.syncData) return
        (s["text_size"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { v -> runCatching { updateTextSize(TextSizePref.valueOf(v)) } }
        (s["chat_backup"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull()?.let { updateChatBackup(it) }
        (s["backup_frequency"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { v -> runCatching { updateBackupFrequency(BackupFrequency.valueOf(v)) } }
    }

    /** 要同步到服务器的个人设置。 */
    fun settingsJson(): kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.buildJsonObject {
        put("text_size", kotlinx.serialization.json.JsonPrimitive(textSize.name))
        put("chat_backup", kotlinx.serialization.json.JsonPrimitive(chatBackup))
        put("backup_frequency", kotlinx.serialization.json.JsonPrimitive(backupFrequency.name))
    }
}

/** 页面数据加载：进入页面时加载一次，之后每 [intervalMs] 自动刷新。 */
@Composable
fun AutoRefresh(intervalMs: Long, vararg keys: Any?, block: suspend () -> Unit) {
    val current by rememberUpdatedState(block)
    LaunchedEffect(*keys) {
        current()
        while (true) {
            delay(intervalMs)
            current()
        }
    }
}

/** 下拉刷新。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableBox(
    onRefresh: suspend () -> Unit,
    modifier: Modifier = Modifier,
    indicatorTop: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(0f),
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val state = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; runCatching { onRefresh() }; refreshing = false } },
        modifier = modifier,
        state = state,
        // 内容滚到浮动标题栏下面时，刷新圈要从标题栏下方出现，否则会被挡住
        indicator = {
            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = state, isRefreshing = refreshing,
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = indicatorTop),
            )
        },
    ) { content() }
}
