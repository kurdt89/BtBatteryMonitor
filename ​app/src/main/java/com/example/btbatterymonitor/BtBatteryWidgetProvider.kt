package com.example.btbatterymonitor

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class BtBatteryWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences("bt_widget_prefs", Context.MODE_PRIVATE)
        val editor = prefs.edit()
        for (appWidgetId in appWidgetIds) {
            editor.remove("widget_addr_$appWidgetId")
        }
        editor.apply()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "com.example.btbatterymonitor.ACTION_REFRESH_WIDGET") {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, BtBatteryWidgetProvider::class.java)
            )
            onUpdate(context, manager, ids)
        }
    }

    companion object {
        @SuppressLint("MissingPermission")
        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_bt_battery)
            val storage = BatteryStorage(context)
            val widgetPrefs = context.getSharedPreferences("bt_widget_prefs", Context.MODE_PRIVATE)
            val savedAddress = widgetPrefs.getString("widget_addr_$appWidgetId", null)

            var displayName = "Configura widget"
            var displayBattery = "N/D"
            var statusText = "Tocca per aggiornare"

            try {
                val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
                val bonded = btManager.adapter?.bondedDevices
                if (!bonded.isNullOrEmpty()) {
                    val target = if (savedAddress != null) {
                        bonded.firstOrNull { it.address == savedAddress }
                    } else {
                        bonded.firstOrNull { isConnected(it) } ?: bonded.first()
                    }

                    if (target != null) {
                        displayName = target.name ?: "Dispositivo BT"
                        val connected = isConnected(target)
                        val isBuds = target.name?.lowercase()?.contains("buds") == true
                        val savedRfcommText = widgetPrefs.getString("last_buds_text_${target.address}", null)

                        val live = if (connected) getBatteryLevel(target) else -1
                        val level = if (live in 0..100) {
                            storage.saveBatteryLevel(target.address, live)
                            live
                        } else {
                            storage.getLastBatteryLevel(target.address)
                        }

                        // Se ci sono dati RFCOMM salvati (L · R · C), usali anche quando le cuffie sono disconnesse
                        displayBattery = if (isBuds && !savedRfcommText.isNullOrBlank()) {
                            savedRfcommText
                        } else if (level >= 0) {
                            "$level%"
                        } else {
                            "N/D"
                        }
                        statusText = if (connected) "Connesso" else "Ultimo livello noto"

                        if (connected) {
                            if (isBuds) {
                                GalaxyBudsRfcommReader.readBattery(target) { result ->
                                    val updatedViews = RemoteViews(context.packageName, R.layout.widget_bt_battery)
                                    updatedViews.setTextViewText(R.id.widget_device_name, target.name ?: "Galaxy Buds")
                                    val info = result.info
                                    if (info != null) {
                                        val parts = buildList {
                                            if (info.left in 0..100) add("L ${info.left}%")
                                            if (info.right in 0..100) add("R ${info.right}%")
                                            if (info.case in 0..100) add("C ${info.case}%")
                                        }
                                        if (parts.isNotEmpty()) {
                                            val text = parts.joinToString(" · ")
                                            // Salva il testo L · R · C così rimane visibile anche da disconnesso
                                            widgetPrefs.edit().putString("last_buds_text_${target.address}", text).apply()
                                            updatedViews.setTextViewText(R.id.widget_battery_level, text)
                                        }
                                    }
                                    updatedViews.setTextViewText(R.id.widget_status, result.status)
                                    appWidgetManager.partiallyUpdateAppWidget(appWidgetId, updatedViews)
                                }
                            } else if (live !in 0..100) {
                                BleBatteryReader.readBattery(context, target) { bleLevel ->
                                    if (bleLevel in 0..100) {
                                        storage.saveBatteryLevel(target.address, bleLevel)
                                        val updatedViews = RemoteViews(context.packageName, R.layout.widget_bt_battery)
                                        updatedViews.setTextViewText(R.id.widget_device_name, target.name ?: "Dispositivo BT")
                                        updatedViews.setTextViewText(R.id.widget_battery_level, "$bleLevel%")
                                        updatedViews.setTextViewText(R.id.widget_status, "Connesso (BLE)")
                                        appWidgetManager.partiallyUpdateAppWidget(appWidgetId, updatedViews)
                                    }
                                }
                            }
                        }
                    } else {
                        displayName = "Non trovato"
                        statusText = "Dispositivo rimosso"
                    }
                }
            } catch (e: SecurityException) {
                statusText = "Apri l'app per i permessi"
            }

            views.setTextViewText(R.id.widget_device_name, displayName)
            views.setTextViewText(R.id.widget_battery_level, displayBattery)
            views.setTextViewText(R.id.widget_status, statusText)

            val refreshIntent = Intent(context, BtBatteryWidgetProvider::class.java).apply {
                action = "com.example.btbatterymonitor.ACTION_REFRESH_WIDGET"
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                appWidgetId,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun isConnected(device: android.bluetooth.BluetoothDevice): Boolean {
            return try {
                device.javaClass.getMethod("isConnected").invoke(device) as Boolean
            } catch (e: Exception) {
                false
            }
        }

        private fun getBatteryLevel(device: android.bluetooth.BluetoothDevice): Int {
            return try {
                device.javaClass.getMethod("getBatteryLevel").invoke(device) as Int
            } catch (e: Exception) {
                -1
            }
        }
    }
}
