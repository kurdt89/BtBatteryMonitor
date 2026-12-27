package com.example.btbatterymonitor

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

data class BtDeviceUi(
    val name: String,
    val address: String,
    val connected: Boolean,
    val batteryLevel: Int,
    val alertThreshold: Int
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val workRequest = PeriodicWorkRequestBuilder<BatteryRefreshWorker>(
            15,
            TimeUnit.MINUTES
        ).build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "bt_battery_periodic_refresh",
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )

        setContent {
            MaterialTheme {
                BtBatteryApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BtBatteryApp() {
    val context = LocalContext.current
    val storage = remember { BatteryStorage(context) }

    var devices by remember { mutableStateOf(emptyList<BtDeviceUi>()) }
    var statusText by remember { mutableStateOf("Premi Aggiorna per leggere i dispositivi") }

    @SuppressLint("MissingPermission")
    fun loadDevices() {
        try {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            val bonded = btManager.adapter?.bondedDevices ?: emptySet()
            devices = bonded.map { device ->
                val connected = isConnected(device)
                val live = if (connected) getBatteryLevel(device) else -1
                val level = if (live in 0..100) {
                    storage.saveBatteryLevel(device.address, live)
                    live
                } else {
                    storage.getLastBatteryLevel(device.address)
                }
                BtDeviceUi(
                    name = device.name ?: "Dispositivo BT",
                    address = device.address,
                    connected = connected,
                    batteryLevel = level,
                    alertThreshold = storage.getAlertThreshold(device.address)
                )
            }
            statusText = "${devices.size} dispositivi associati"
        } catch (_: SecurityException) {
            statusText = "Permessi Bluetooth mancanti"
        }
    }

    val permsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        loadDevices()
    }

    LaunchedEffect(Unit) {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            permsLauncher.launch(needed.toTypedArray())
        } else {
            loadDevices()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("BT Battery Monitor") },
                actions = {
                    TextButton(onClick = { loadDevices() }) {
                        Text("Aggiorna")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Text(statusText, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(devices, key = { it.address }) { dev ->
                    var threshold by remember(dev.address) { mutableFloatStateOf(dev.alertThreshold.toFloat()) }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(dev.name, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = if (dev.connected) "Connesso" else "Disconnesso",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Text(
                                    text = if (dev.batteryLevel >= 0) "${dev.batteryLevel}%" else "N/D",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Soglia alert batteria bassa: ${threshold.toInt()}%",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Slider(
                                value = threshold,
                                onValueChange = { threshold = it },
                                valueRange = 5f..50f,
                                onValueChangeFinished = {
                                    storage.saveAlertThreshold(dev.address, threshold.toInt())
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun isConnected(device: BluetoothDevice): Boolean {
    return try {
        device.javaClass.getMethod("isConnected").invoke(device) as Boolean
    } catch (_: Exception) {
        false
    }
}

private fun getBatteryLevel(device: BluetoothDevice): Int {
    return try {
        device.javaClass.getMethod("getBatteryLevel").invoke(device) as Int
    } catch (_: Exception) {
        -1
    }
}
