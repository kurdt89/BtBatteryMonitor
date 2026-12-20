package com.example.btbatterymonitor

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class WidgetConfigActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    @SuppressLint("MissingPermission")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Imposta il risultato su CANCELED nel caso l'utente chiuda la schermata senza scegliere
        setResult(Activity.RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val pairedDevices = try {
            btManager.adapter?.bondedDevices?.map {
                Pair(it.name ?: "Dispositivo sconosciuto", it.address)
            } ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        }

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Scegli il dispositivo per il widget",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        if (pairedDevices.isEmpty()) {
                            Text("Nessun dispositivo trovato o permessi Bluetooth mancanti. Apri prima l'app principale.")
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(pairedDevices) { (name, address) ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectDeviceAndFinish(address)
                                            }
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Text(text = name, style = MaterialTheme.typography.titleMedium)
                                            Text(text = address, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun selectDeviceAndFinish(address: String) {
        // Salva l'indirizzo MAC associato a questo specifico ID widget
        val prefs = getSharedPreferences("bt_widget_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("widget_addr_$appWidgetId", address).apply()

        // Aggiorna subito il widget
        val appWidgetManager = AppWidgetManager.getInstance(this)
        BtBatteryWidgetProvider.updateWidget(this, appWidgetManager, appWidgetId)

        // Restituisce il risultato positivo al launcher Android
        val resultValue = Intent().apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        setResult(Activity.RESULT_OK, resultValue)
        finish()
    }
}
