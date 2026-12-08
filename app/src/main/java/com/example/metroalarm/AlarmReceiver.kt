package com.example.metroalarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (TripStore.startAt(context) > 0) TripStore.setAlerted(context, TripStore.legIdx(context))
        TripStore.clearAlarm(context)
        try {
            ContextCompat.startForegroundService(context, Intent(context, AlarmService::class.java))
        } catch (e: Exception) {
            Log.e("MetroAlarm", "Could not start alarm service", e)
        }
    }
}
