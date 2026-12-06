package com.transitpulse.designsystem

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.transitpulse.core.i18n.permissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Android 推送：Firebase Cloud Messaging。
 * 不用 google-services 插件：Firebase 配置（公开标识）由 App 的 manifestPlaceholders 写进清单 meta-data，这里手动初始化；
 * 没配置时不启用推送。App 在前台时不弹系统通知（界面里已有实时讯息与来电页）。
 */
internal object AndroidPush {
    val token = MutableStateFlow<String?>(null)

    private fun meta(context: Context, key: String): String? = runCatching {
        context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
            .metaData?.getString("transitpulse.firebase.$key")?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** 初始化 Firebase；没配置时返回 false。 */
    fun ensureInitialized(context: Context): Boolean {
        if (FirebaseApp.getApps(context).isNotEmpty()) return true
        val appId = meta(context, "app_id") ?: return false
        val apiKey = meta(context, "api_key") ?: return false
        val projectId = meta(context, "project_id") ?: return false
        val senderId = meta(context, "sender_id") ?: return false
        return runCatching {
            FirebaseApp.initializeApp(context, FirebaseOptions.Builder()
                .setApplicationId(appId).setApiKey(apiKey).setProjectId(projectId).setGcmSenderId(senderId).build())
            true
        }.getOrDefault(false)
    }

    /** 推送用的通知渠道（与 Edge Function push-dispatch 的 channel_id 对应）。 */
    fun createChannels(context: Context, messages: String, calls: String, general: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("messages", messages, NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel("calls", calls, NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build())
        })
        nm.createNotificationChannel(NotificationChannel("general", general, NotificationManager.IMPORTANCE_DEFAULT))
    }
}

/** 令牌更新时由系统回调；前台收到的推送不另外弹通知。 */
class PushMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) { AndroidPush.token.value = token }
    override fun onMessageReceived(message: RemoteMessage) = Unit
}

@Composable
actual fun rememberPushToken(): StateFlow<String?> {
    val context = LocalContext.current
    val p = strings.permissions
    LaunchedEffect(Unit) {
        if (!AndroidPush.ensureInitialized(context.applicationContext)) return@LaunchedEffect
        AndroidPush.createChannels(context, p.channelMessages, p.callChannel, p.channelGeneral)
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { AndroidPush.token.value = it }
        }
    }
    return AndroidPush.token
}

actual val pushPlatform: String? = "android"
actual val pushEnvironment: String = "production"
