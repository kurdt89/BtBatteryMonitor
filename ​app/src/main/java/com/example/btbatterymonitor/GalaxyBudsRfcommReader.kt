package com.example.btbatterymonitor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.Handler
import android.os.Looper
import java.io.InputStream
import java.util.UUID

data class BudsBatteryInfo(
    val left: Int,   // 0..100 (o -1 se non disponibile / nella custodia)
    val right: Int,  // 0..100 (o -1 se non disponibile / nella custodia)
    val case: Int    // 0..100 (o -1 se la custodia è chiusa o non riporta il dato)
)

object GalaxyBudsRfcommReader {

    // UUID del servizio SPP/RFCOMM proprietario dei Galaxy Buds
    private val BUDS_UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")

    // Framing del protocollo Samsung Buds (SOF = 0xFD, EOM = 0xDD)
    private const val SOM = 0xFD.toByte()
    private const val EOM = 0xDD.toByte()
    private const val MSG_STATUS_UPDATED = 0x60.toByte()   // Stato periodico / iniziale
    private const val MSG_EXTENDED_STATUS = 0x61.toByte()  // Stato esteso con L, R e Case

    @SuppressLint("MissingPermission")
    fun readBattery(
        device: BluetoothDevice,
        onResult: (BudsBatteryInfo?) -> Unit
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        var finished = false

        fun deliver(info: BudsBatteryInfo?) {
            if (finished) return
            finished = true
            mainHandler.post { onResult(info) }
        }

        Thread {
            var socket: BluetoothSocket? = null
            try {
                // Connessione RFCOMM sul canale SPP standard
                socket = device.createRfcommSocketToServiceRecord(BUDS_UUID)
                socket.connect()

                val input: InputStream = socket.inputStream
                val buffer = ByteArray(1024)
                val deadline = System.currentTimeMillis() + 6000L // Timeout 6 secondi

                while (System.currentTimeMillis() < deadline && !finished) {
                    if (input.available() > 0) {
                        val read = input.read(buffer)
                        if (read > 0) {
                            val parsed = parseFrame(buffer, read)
                            if (parsed != null) {
                                deliver(parsed)
                                break
                            }
                        }
                    } else {
                        Thread.sleep(100)
                    }
                }
                deliver(null)
            } catch (_: Exception) {
                deliver(null)
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
            }
        }.start()
    }

    /**
     * Cerca un pacchetto valido con header SOM (0xFD), ID messaggio (0x60 o 0x61)
     * e trailer EOM (0xDD), estraendo i byte relativi a L%, R% e Case%.
     */
    private fun parseFrame(data: ByteArray, length: Int): BudsBatteryInfo? {
        var i = 0
        while (i < length - 8) {
            if (data[i] == SOM) {
                val msgId = data[i + 2]
                if (msgId == MSG_EXTENDED_STATUS || msgId == MSG_STATUS_UPDATED) {
                    // Cerca il byte finale EOM (0xDD)
                    val endIdx = (i + 3 until length).firstOrNull { data[it] == EOM } ?: -1
                    if (endIdx > i + 8) {
                        // Nel payload extended status (0x61) dei Galaxy Buds 2 / Buds 2 Pro
                        // i byte di batteria L, R e Case si trovano tipicamente nelle posizioni
                        // iniziali subito dopo la revisione del protocollo.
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
