package com.example.btbatterymonitor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat

object NotificationHelper {

    // Nota: su Android 8+ se l'app è già installata cambia l'ID del canale
    // perché il sistema memorizza suono/vibrazione alla creazione del canale.
    private const val CHANNEL_ID = "bt_battery_low_alerts_sound"

    fun sendLowBatteryAlert(
        context: Context,
        deviceName: String,
        level: Int,
        address: String
    ) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val audioAttributes = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .build()

            val channel = NotificationChannel(
                CHANNEL_ID,
                "Avvisi Batteria Bassa",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifiche con suono quando la batteria scende sotto la soglia"
                enableVibration(true)
                setSound(soundUri, audioAttributes)
            }
            manager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_low_battery)
            .setContentTitle("Batteria bassa: $deviceName")
            .setContentText("Livello attuale: $level%")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(soundUri)
            .setDefaults(NotificationCompat.DEFAULT_VIBRATE)
            .setAutoCancel(true)
            .build()

        manager.notify(address.hashCode(), notification)
    }
}
