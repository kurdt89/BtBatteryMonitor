package com.example.btbatterymonitor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID

data class BudsBatteryInfo(
    val left: Int,
    val right: Int,
    val case: Int
)

data class RfcommResult(
    val info: BudsBatteryInfo?,
    val status: String
)

object GalaxyBudsRfcommReader {

    private val BUDS_UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
    private const val SOM = 0xFD.toByte()
    private const val EOM = 0xDD.toByte()
    private const val MSG_STATUS_UPDATED = 0x60.toByte()
    private const val MSG_EXTENDED_STATUS = 0x61.toByte()

    @SuppressLint("MissingPermission")
    fun readBattery(
        device: BluetoothDevice,
        onResult: (RfcommResult) -> Unit
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        var finished = false

        fun deliver(result: RfcommResult) {
            if (finished) return
            finished = true
            mainHandler.post { onResult(result) }
        }

        Thread {
            var socket: BluetoothSocket? = null
            val accumulator = ByteArrayOutputStream()

            try {
                socket = device.createRfcommSocketToServiceRecord(BUDS_UUID)
                socket.connect()

                val input: InputStream = socket.inputStream
                val buffer = ByteArray(1024)
                val deadline = System.currentTimeMillis() + 6000L

                while (System.currentTimeMillis() < deadline && !finished) {
                    if (input.available() > 0) {
                        val read = input.read(buffer)
                        if (read > 0) {
                            accumulator.write(buffer, 0, read)
                            val allBytes = accumulator.toByteArray()
                            val parsed = parseFrame(allBytes, allBytes.size)
                            if (parsed != null) {
                                deliver(RfcommResult(parsed, "Connesso (RFCOMM)"))
                                break
                            }
                        }
                    } else {
                        Thread.sleep(100)
                    }
                }

                if (!finished) {
                    val allBytes = accumulator.toByteArray()
                    val diag = if (allBytes.isEmpty()) {
                        "RF: timeout (0B)"
                    } else {
                        val hex = allBytes.take(16).joinToString("") { String.format("%02X", it) }
                        "RF: ${allBytes.size}B $hex"
                    }
                    deliver(RfcommResult(null, diag))
                }
            } catch (e: Exception) {
                deliver(RfcommResult(null, "RF err: ${e.javaClass.simpleName}"))
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
            }
        }.start()
    }

    private fun parseFrame(data: ByteArray, length: Int): BudsBatteryInfo? {
        var i = 0
        while (i < length - 12) {
            if (data[i] == SOM) {
                val msgId = data[i + 3]
                if (msgId == MSG_EXTENDED_STATUS || msgId == MSG_STATUS_UPDATED) {
                    // Struttura rilevata su Buds2 Pro:
                    // [i]   = FD (SOM)
                    // [i+1] = 33 (len low)
                    // [i+2] = 00 (len high)
                    // [i+3] = 61 (MSG_EXTENDED_STATUS)
                    // [i+4] = 0E (revision)
                    // [i+5] = 04 (earType / flags)
                    // [i+6] = batteryL (0x64 = 100%)
                    // [i+7] = batteryR (0x64 = 100%)
                    // [i+8..i+10] = status / placement / batteryCase
                    val left = (data[i + 6].toInt() and 0xFF).let { if (it in 0..100) it else -1 }
                    val right = (data[i + 7].toInt() and 0xFF).let { if (it in 0..100) it else -1 }
                    val caseByte = (data[i + 10].toInt() and 0xFF).let { if (it in 0..100) it else -1 }

                    if (left in 0..100 || right in 0..100 || caseByte in 0..100) {
                        return BudsBatteryInfo(left, right, caseByte)
                    }
                }
            }
            i++
        }
        return null
    }
}
