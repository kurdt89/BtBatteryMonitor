package com.example.btbatterymonitor

import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

class BluetoothBatteryReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

        val storage = BatteryStorage(context)

        if (action == "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED" && device != null) {
            val level = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
            if (level in 0..100) {
                storage.saveBatteryLevel(device.address, level)
                val threshold = storage.getAlertThreshold(device.address)
                if (level <= threshold) {
                    NotificationHelper.sendLowBatteryAlert(
                        context = context,
                        deviceName = device.name ?: "Dispositivo BT",
                        level = level,
                        address = device.address
                    )
                }
            }
        }

        if (action == BluetoothDevice.ACTION_ACL_CONNECTED ||
            action == BluetoothDevice.ACTION_ACL_DISCONNECTED ||
            action == "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        ) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, BtBatteryWidgetProvider::class.java)
            )
            for (id in ids) {
                BtBatteryWidgetProvider.updateWidget(context, manager, id)
            }
        }
    }
}
