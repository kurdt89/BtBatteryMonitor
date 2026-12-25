package com.example.btbatterymonitor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.Handler
import android.os.Looper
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
            var totalBytes = 0
            val sample = StringBuilder()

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
                            totalBytes += read
                            if (sample.length < 24) {
                                for (idx in 0 until read) {
                                    if (sample.length >= 24) break
                                    sample.append(String.format("%02X", buffer[idx]))
                                }
                            }
                            val parsed = parseFrame(buffer, read)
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
                    val diag = if (totalBytes == 0) {
                        "RF: timeout (0B)"
                    } else {
                        "RF: ${totalBytes}B ${sample}"
                    }
                    deliver(RfcommResult(null, diag))
                }
            } catch (e: Exception) {
                val errName = e.javaClass.simpleName
                deliver(RfcommResult(null, "RF err: $errName"))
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
        while (i < length - 8) {
            if (data[i] == SOM) {
                val msgId = data[i + 2]
                if (msgId == MSG_EXTENDED_STATUS || msgId == MSG_STATUS_UPDATED) {
                    val endIdx = (i + 3 until length).firstOrNull { data[it] == EOM } ?: -1
                    if (endIdx > i + 8) {
                        val payloadStart = i + 3
                        val left = (data[payloadStart + 1].toInt() and 0xFF).let { if (it in 0..100) it else -1 }
                        val right = (data[payloadStart + 2].toInt() and 0xFF).let { if (it in 0..100) it else -1 }
                        val case = (data[payloadStart + 3].toInt() and 0xFF).let { if (it in 0..100) it else -1 }

                        if (left in 0..100 || right in 0..100 || case in 0..100) {
                            return BudsBatteryInfo(left, right, case)
                        }
                    }
                }
            }
            i++
        }
        return null
    }
}
