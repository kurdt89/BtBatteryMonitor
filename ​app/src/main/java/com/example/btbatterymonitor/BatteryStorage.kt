package com.example.btbatterymonitor

import android.content.Context
import android.content.SharedPreferences

data class BtDeviceInfo(
    val name: String,
    val address: String,
    val batteryLevel: Int,      // -1 se sconosciuto
    val isConnected: Boolean,
    val alertThreshold: Int     // Default 20%
)

class BatteryStorage(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("bt_battery_prefs", Context.MODE_PRIVATE)

    fun saveBatteryLevel(address: String, level: Int) {
        if (level in 0..100) {
            prefs.edit()
                .putInt("bat_$address", level)
                .putLong("time_$address", System.currentTimeMillis())
                .apply()
        }
    }

    fun getLastBatteryLevel(address: String): Int {
        return prefs.getInt("bat_$address", -1)
    }

    fun setAlertThreshold(address: String, threshold: Int) {
        prefs.edit().putInt("thresh_$address", threshold).apply()
    }

    fun getAlertThreshold(address: String): Int {
        return prefs.getInt("thresh_$address", 20)
    }
}

