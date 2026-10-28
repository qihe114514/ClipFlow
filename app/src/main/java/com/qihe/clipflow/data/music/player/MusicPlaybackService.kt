package com.qihe.clipflow.data.music.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * 媒体通知服务。
 *
 * 用 Media3 的 [MediaSessionService] 而不是手写 Notification：
 * 它负责 MediaStyle 通知、锁屏控制、蓝牙耳机与车机按键，并自动处理前台服务生命周期。
 *
 * 会话挂的是 [MusicPlayer.sessionPlayer]（一个把上一首/下一首改道到播放队列的代理），
 * 所以通知栏、锁屏、耳机线控与 App 内按钮共用同一套队列语义。
 */
class MusicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = MusicPlayerHolder.get(applicationContext)
        mediaSession = MediaSession.Builder(this, player.sessionPlayer)
            .setSessionActivity(openAppIntent(this))
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 用户从最近任务里划掉 App：没有在播就顺手停掉，避免通知栏留下僵尸会话。
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            runCatching {
                context.applicationContext.startService(
                    Intent(context, MusicPlaybackService::class.java)
                )
            }
        }

        private fun openAppIntent(context: Context): PendingIntent {
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: Intent()
            return PendingIntent.getActivity(
                context,
                0,
                launch,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
