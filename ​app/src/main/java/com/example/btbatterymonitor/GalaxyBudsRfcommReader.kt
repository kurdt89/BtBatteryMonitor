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
                                deliver(parsed)
                                break
                            }
                        }
                    } else {
                        Thread.sleep(100)
                    }
                }

                if (!finished) {
                    deliver(RfcommResult(null, "Connesso"))
                }
            } catch (_: Exception) {
                deliver(RfcommResult(null, "Connesso"))
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
            }
        }.start()
    }

    private fun parseFrame(data: ByteArray, length: Int): RfcommResult? {
        var i = 0
        while (i < length - 12) {
            if (data[i] == SOM) {
                val msgId = data[i + 3]
                if (msgId == MSG_EXTENDED_STATUS || msgId == MSG_STATUS_UPDATED) {
                    val left = (data[i + 6].toInt() and 0xFF).let { if (it in 1..100) it else -1 }
                    val right = (data[i + 7].toInt() and 0xFF).let { if (it in 1..100) it else -1 }
                    // Ignora 0 perché il firmware lo invia quando la custodia è chiusa / in sleep
                    val caseByte = (data[i + 11].toInt() and 0xFF).let { if (it in 1..100) it else -1 }

                    if (left in 1..100 || right in 1..100 || caseByte in 1..100) {
                        return RfcommResult(
                            info = BudsBatteryInfo(left, right, caseByte),
                            status = "Connesso (RFCOMM)"
                        )
                    }
                }
            }
            i++
        }
        return null
    }
}

