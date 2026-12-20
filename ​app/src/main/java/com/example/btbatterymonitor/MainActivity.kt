package com.example.btbatterymonitor

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NotificationHelper.createChannel(this)

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    BatteryMonitorScreen()
                }
            }
        }
    }
}

@Composable
fun BatteryMonitorScreen() {
    val context = LocalContext.current
    val storage = remember { BatteryStorage(context) }

    var hasPermissions by remember { mutableStateOf(checkPermissions(context)) }
    var devices by remember { mutableStateOf<List<BtDeviceInfo>>(emptyList()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasPermissions = perms.values.all { it }
        if (hasPermissions) {
            devices = loadPairedDevices(context, storage)
        }
    }

    LaunchedEffect(hasPermissions) {
        if (hasPermissions) {
            devices = loadPairedDevices(context, storage)
        }
    }

    Scaffold(
        topBar = {
            @OptIn(ExperimentalMaterial3Api::class)
            TopAppBar(
                title = { Text("Batteria Bluetooth") },
                actions = {
                    if (hasPermissions) {
                        TextButton(onClick = { devices = loadPairedDevices(context, storage) }) {
                            Text("Aggiorna")
                        }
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
            if (!hasPermissions) {
                Button(
                    onClick = {
                        val needed = mutableListOf<String>()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            needed.add(Manifest.permission.BLUETOOTH_CONNECT)
                            needed.add(Manifest.permission.BLUETOOTH_SCAN)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            needed.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        permissionLauncher.launch(needed.toTypedArray())
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Concedi permessi Bluetooth e Notifiche")
                }
            } else if (devices.isEmpty()) {
                Text("Nessun dispositivo Bluetooth associato trovato.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(devices, key = { it.address }) { device ->
                        DeviceCard(
                            device = device,
                            onThresholdChange = { newThreshold ->
                                storage.setAlertThreshold(device.address, newThreshold)
                                devices = devices.map {
                                    if (it.address == device.address) it.copy(alertThreshold = newThreshold) else it
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DeviceCard(device: BtDeviceInfo, onThresholdChange: (Int) -> Unit) {
    var sliderValue by remember(device.alertThreshold) { mutableFloatStateOf(device.alertThreshold.toFloat()) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(device.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (device.isConnected) "Connesso" else "Disconnesso (ultimo livello noto)",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (device.isConnected) Color(0xFF2E7D32) else Color.Gray
                    )
                }

                val batteryText = if (device.batteryLevel >= 0) "${device.batteryLevel}%" else "N/D"
                Text(
                    text = batteryText,
                    style = MaterialTheme.typography.headlineSmall,
                    color = when {
                        device.batteryLevel in 0..device.alertThreshold -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Alert sotto il: ${sliderValue.toInt()}%",
                style = MaterialTheme.typography.bodySmall
            )
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { onThresholdChange(sliderValue.toInt()) },
                valueRange = 5f..80f
            )
        }
    }
}

private fun checkPermissions(context: Context): Boolean {
    val btOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else true

    val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else true

    return btOk && notifOk
}

@SuppressLint("MissingPermission")
private fun loadPairedDevices(context: Context, storage: BatteryStorage): List<BtDeviceInfo> {
    val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    val adapter: BluetoothAdapter? = btManager.adapter
    val bonded = adapter?.bondedDevices ?: return emptyList()

    return bonded.map { device ->
        val isConnected = isDeviceConnected(device)
        val liveBattery = if (isConnected) getBatteryLevelReflection(device) else -1

        val finalBattery = if (liveBattery in 0..100) {
            storage.saveBatteryLevel(device.address, liveBattery)
            liveBattery
        } else {
            storage.getLastBatteryLevel(device.address)
        }

        BtDeviceInfo(
            name = device.name ?: "Dispositivo sconosciuto",
            address = device.address,
            batteryLevel = finalBattery,
            isConnected = isConnected,
            alertThreshold = storage.getAlertThreshold(device.address)
        )
    }
}

private fun isDeviceConnected(device: BluetoothDevice): Boolean {
    return try {
        val method = device.javaClass.getMethod("isConnected")
        method.invoke(device) as Boolean
    } catch (e: Exception) {
        false
    }
}

private fun getBatteryLevelReflection(device: BluetoothDevice): Int {
    return try {
        val method = device.javaClass.getMethod("getBatteryLevel")
        method.invoke(device) as Int
    } catch (e: Exception) {
        -1
    }
}

