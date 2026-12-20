package com.example.btbatterymonitor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID

object BleBatteryReader {

    private val BATTERY_SERVICE_UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    private val BATTERY_LEVEL_CHAR_UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

    @SuppressLint("MissingPermission")
    fun readBattery(
        context: Context,
        device: BluetoothDevice,
        onResult: (Int) -> Unit
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        var gattRef: BluetoothGatt? = null
        var finished = false

        fun finish(level: Int) {
            if (finished) return
            finished = true
            try {
                gattRef?.disconnect()
                gattRef?.close()
            } catch (_: Exception) {
            }
            mainHandler.post { onResult(level) }
        }

        // Timeout di sicurezza di 8 secondi nel caso il dispositivo non esponga il servizio GATT
        mainHandler.postDelayed({ finish(-1) }, 8000L)

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    finish(-1)
                    return
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    finish(-1)
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    finish(-1)
                    return
                }
                val batteryService = gatt.getService(BATTERY_SERVICE_UUID)
                val batteryChar = batteryService?.getCharacteristic(BATTERY_LEVEL_CHAR_UUID)
                if (batteryChar == null) {
                    finish(-1)
                    return
                }
                val started = gatt.readCharacteristic(batteryChar)
                if (!started) {
                    finish(-1)
                }
            }

            // Callback per Android 13+ (API 33+)
            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS &&
                    characteristic.uuid == BATTERY_LEVEL_CHAR_UUID &&
                    value.isNotEmpty()
                ) {
                    val level = value[0].toInt() and 0xFF
                    finish(if (level in 0..100) level else -1)
                } else {
                    finish(-1)
                }
            }

            // Callback per Android 12 e precedenti
            @Deprecated("Deprecated in Java")
            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    if (status == BluetoothGatt.GATT_SUCCESS &&
                        characteristic.uuid == BATTERY_LEVEL_CHAR_UUID
                    ) {
                        val level = characteristic.getIntValue(
                            BluetoothGattCharacteristic.FORMAT_UINT8,
                            0
                        )
                        finish(if (level != null && level in 0..100) level else -1)
                    } else {
                        finish(-1)
                    }
                }
            }
        }

        try {
            gattRef = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(context, false, callback)
            }
        } catch (_: SecurityException) {
            finish(-1)
        }
    }
}
