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
                                    val devName = target.name ?: "Galaxy Buds"
                                    updatedViews.setTextViewText(R.id.widget_device_name, devName)
                                    val info = result.info
                                    if (info != null) {
                                        val addr = target.address
                                        val lastL = widgetPrefs.getInt("last_buds_l_$addr", -1)
                                        val lastR = widgetPrefs.getInt("last_buds_r_$addr", -1)
                                        val lastC = widgetPrefs.getInt("last_buds_c_$addr", -1)

                                        val finalL = if (info.left in 1..100) info.left else lastL
                                        val finalR = if (info.right in 1..100) info.right else lastR
                                        val finalC = if (info.case in 1..100) info.case else lastC

                                        val editor = widgetPrefs.edit()
                                        if (finalL in 1..100) editor.putInt("last_buds_l_$addr", finalL)
                                        if (finalR in 1..100) editor.putInt("last_buds_r_$addr", finalR)
                                        if (finalC in 1..100) editor.putInt("last_buds_c_$addr", finalC)

                                        val parts = buildList {
                                            if (finalL in 1..100) add("L ${finalL}%")
                                            if (finalR in 1..100) add("R ${finalR}%")
                                            if (finalC in 1..100) add("C ${finalC}%")
                                        }
                                        if (parts.isNotEmpty()) {
                                            val text = parts.joinToString(" · ")
                                            editor.putString("last_buds_text_$addr", text)
                                            updatedViews.setTextViewText(R.id.widget_battery_level, text)
                                        }
                                        editor.apply()

                                        // Controllo soglia alert per L, R e Case
                                        val threshold = storage.getAlertThreshold(addr)
                                        if (info.left in 1..threshold) {
                                            NotificationHelper.sendLowBatteryAlert(
                                                context = context,
                                                deviceName = "$devName (L)",
                                                level = info.left,
                                                address = "${addr}_L"
                                            )
                                        }
                                        if (info.right in 1..threshold) {
                                            NotificationHelper.sendLowBatteryAlert(
                                                context = context,
                                                deviceName = "$devName (R)",
                                                level = info.right,
                                                address = "${addr}_R"
                                            )
                                        }
                                        if (info.case in 1..threshold) {
                                            NotificationHelper.sendLowBatteryAlert(
                                                context = context,
                                                deviceName = "$devName (Case)",
                                                level = info.case,
                                                address = "${addr}_C"
                                            )
                                        }
                                    }
                                    updatedViews.setTextViewText(R.id.widget_status, result.status)
                                    appWidgetManager.partiallyUpdateAppWidget(appWidgetId, updatedViews)
                                }
                            } else if (live !in 0..100) {
                                BleBatteryReader.readBattery(context, target) { bleLevel ->
                                    if (bleLevel in 0..100) {
                                        storage.saveBatteryLevel(target.address, bleLevel)
                                        val threshold = storage.getAlertThreshold(target.address)
                                        if (bleLevel <= threshold) {
                                            NotificationHelper.sendLowBatteryAlert(
                                                context = context,
                                                deviceName = target.name ?: "Dispositivo BT",
                                                level = bleLevel,
                                                address = target.address
                                            )
                                        }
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
