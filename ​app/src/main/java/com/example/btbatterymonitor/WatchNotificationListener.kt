package com.example.btbatterymonitor

import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.regex.Pattern

class WatchNotificationListener : NotificationListenerService() {

    private val wearablePackages = listOf(
        "com.samsung.android.app.watchmanager",
        "com.samsung.wearable.watch6plugin",
        "com.samsung.android.geargplugin",
        "com.samsung.accessory.budsunitemgr", // Plugin Galaxy Buds2
        "com.samsung.android.app.buds"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn ?: return

        val pkg = sbn.packageName.lowercase()
        val isWearable = wearablePackages.any { pkg.contains(it) } ||
                pkg.contains("watch") ||
                pkg.contains("wearable") ||
                pkg.contains("buds")

        if (!isWearable) return

        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString() ?: ""
        val text = extras.getCharSequence("android.text")?.toString() ?: ""
        val bigText = extras.getCharSequence("android.bigText")?.toString() ?: ""
        val combined = "$title $text $bigText".lowercase()

        // Estrae la prima percentuale trovata nella notifica (es. "85%" o "85 %")
        val matcher = Pattern.compile("(\\d{1,3})\\s*%").matcher(combined)
        if (matcher.find()) {
            val level = matcher.group(1)?.toIntOrNull() ?: return
            if (level in 0..100) {
                val isBuds = pkg.contains("buds") || combined.contains("buds")
                saveDeviceBattery(level, isBuds)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun saveDeviceBattery(level: Int, isBuds: Boolean) {
        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val targetDevice = try {
            btManager.adapter?.bondedDevices?.firstOrNull { device ->
                val name = device.name?.lowercase() ?: ""
                if (isBuds) {
                    name.contains("buds")
                } else {
                    name.contains("watch") || name.contains("galaxy watch")
                }
            }
        } catch (e: SecurityException) {
            null
        } ?: return

        val storage = BatteryStorage(this)
        storage.saveBatteryLevel(targetDevice.address, level)

        // Controlla la soglia di alert
        val threshold = storage.getAlertThreshold(targetDevice.address)
        if (level <= threshold) {
            NotificationHelper.sendLowBatteryAlert(
                context = this,
                deviceName = targetDevice.name ?: if (isBuds) "Galaxy Buds 2" else "Galaxy Watch 6",
                level = level,
                address = targetDevice.address
            )
        }

        // Aggiorna subito eventuali widget sulla Home
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(
            ComponentName(this, BtBatteryWidgetProvider::class.java)
        )
        if (ids.isNotEmpty()) {
            for (id in ids) {
                BtBatteryWidgetProvider.updateWidget(this, manager, id)
            }
        }
    }
}
