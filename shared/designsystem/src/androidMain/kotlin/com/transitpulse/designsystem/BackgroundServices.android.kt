package com.transitpulse.designsystem

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Android 前台服务（通知栏常驻提示）：
 * - [DutyLocationService]：司机上班期间 App 切到后台也继续定位、共享位置；下班或退出 App 即停止；
 * - [CallService]：通话进行中切到后台，麦克风 / 镜头不被系统停用。
 * 服务本身只负责“保活”与常驻提示，定位与音视频仍由界面层的代码完成。
 */
private const val EXTRA_TITLE = "title"
private const val EXTRA_TEXT = "text"
private const val EXTRA_CHANNEL = "channel"
private const val EXTRA_VIDEO = "video"

private fun Service.buildNotification(intent: Intent?, channelId: String, icon: Int): Notification {
    val channelName = intent?.getStringExtra(EXTRA_CHANNEL) ?: channelId
    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    manager.createNotificationChannel(NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_LOW))
    val launch = packageManager.getLaunchIntentForPackage(packageName)?.apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP }
    val pending = launch?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
    return Notification.Builder(this, channelId)
        .setSmallIcon(icon)
        .setContentTitle(intent?.getStringExtra(EXTRA_TITLE).orEmpty())
        .setContentText(intent?.getStringExtra(EXTRA_TEXT).orEmpty())
        .setOngoing(true)
        .setContentIntent(pending)
        .build()
}

class DutyLocationService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = buildNotification(intent, "duty_location", android.R.drawable.ic_menu_mylocation)
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1001, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(1001, n)
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }
}

class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = buildNotification(intent, "call", android.R.drawable.sym_action_call)
        val video = intent?.getBooleanExtra(EXTRA_VIDEO, false) == true
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                if (video && checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                    type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                startForeground(1002, n, type)
            } else startForeground(1002, n)
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }
}

object BackgroundServices {
    fun startDuty(context: Context, title: String, text: String, channel: String) {
        val i = Intent(context, DutyLocationService::class.java)
            .putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text).putExtra(EXTRA_CHANNEL, channel)
        runCatching { context.startForegroundService(i) }
    }
    fun stopDuty(context: Context) { runCatching { context.stopService(Intent(context, DutyLocationService::class.java)) } }

    fun startCall(context: Context, video: Boolean, title: String, text: String, channel: String) {
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val i = Intent(context, CallService::class.java)
            .putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text).putExtra(EXTRA_CHANNEL, channel).putExtra(EXTRA_VIDEO, video)
        runCatching { context.startForegroundService(i) }
    }
    fun stopCall(context: Context) { runCatching { context.stopService(Intent(context, CallService::class.java)) } }
}
