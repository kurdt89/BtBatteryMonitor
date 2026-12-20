package com.example.btbatterymonitor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class BluetoothBatteryReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_BATTERY_LEVEL_CHANGED =
            "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BATTERY_LEVEL =
            "android.bluetooth.device.extra.BATTERY_LEVEL"
    }

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

        device ?: return
        val storage = BatteryStorage(context)

        if (action == ACTION_BATTERY_LEVEL_CHANGED) {
            val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
            if (level in 0..100) {
                storage.saveBatteryLevel(device.address, level)

                val threshold = storage.getAlertThreshold(device.address)
                if (level <= threshold) {
                    NotificationHelper.sendLowBatteryAlert(
                        context = context,
                        deviceName = device.name ?: "Dispositivo Bluetooth",
                        level = level,
                        address = device.address
                    )
                }
            }
        }
    }
}

