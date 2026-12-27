package com.example.btbatterymonitor

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class BatteryRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val manager = AppWidgetManager.getInstance(applicationContext)
        val ids = manager.getAppWidgetIds(
            ComponentName(applicationContext, BtBatteryWidgetProvider::class.java)
        )
        for (id in ids) {
            BtBatteryWidgetProvider.updateWidget(applicationContext, manager, id)
        }
        return Result.success()
    }
}
