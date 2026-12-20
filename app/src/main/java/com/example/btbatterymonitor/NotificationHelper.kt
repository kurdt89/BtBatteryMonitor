package com.example.btbatterymonitor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat

object NotificationHelper {
    private const val CHANNEL_ID = "bt_battery_alerts"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Alert Batteria Bluetooth",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifiche quando la batteria di un dispositivo è scarica"
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    fun sendLowBatteryAlert(context: Context, deviceName: String, level: Int, address: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Batteria scarica: $deviceName")
            .setContentText("Il livello della batteria è sceso al $level%.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        // Usa l'hash dell'indirizzo per avere una notifica distinta per ogni dispositivo
        manager.notify(address.hashCode(), notification)
    }
}

