package dev.treefone.hud

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class TreeFoneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        if (AppPrefs(this).bgNotify) {
            NoticeWorker.schedule(this)
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return

            val noticesChannel = NotificationChannel(
                CHANNEL_NOTICES,
                getString(R.string.notif_channel_notices),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notif_channel_notices_desc)
                enableVibration(true)
            }

            val serviceChannel = NotificationChannel(
                CHANNEL_SERVICE,
                getString(R.string.notif_channel_service),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_service_desc)
                setShowBadge(false)
            }

            manager.createNotificationChannel(noticesChannel)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    companion object {
        const val CHANNEL_NOTICES = "treefone_notices"
        const val CHANNEL_SERVICE = "treefone_overlay_service"
    }
}
