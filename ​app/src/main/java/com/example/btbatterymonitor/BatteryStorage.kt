package com.example.btbatterymonitor

import android.content.Context

class BatteryStorage(context: Context) {

    private val prefs = context.getSharedPreferences("bt_widget_prefs", Context.MODE_PRIVATE)

    fun saveBatteryLevel(address: String, level: Int) {
        prefs.edit().putInt("last_level_$address", level).apply()
    }

    fun getLastBatteryLevel(address: String): Int {
        return prefs.getInt("last_level_$address", -1)
    }

    fun saveAlertThreshold(address: String, threshold: Int) {
        prefs.edit().putInt("threshold_$address", threshold).apply()
    }

    fun getAlertThreshold(address: String): Int {
        return prefs.getInt("threshold_$address", 20)
    }
}
