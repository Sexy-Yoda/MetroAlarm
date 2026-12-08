package com.example.metroalarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val alarmAt = TripStore.alarmAt(context)
        if (alarmAt > System.currentTimeMillis()) AlarmScheduler.schedule(context, alarmAt)
        else TripStore.clearAlarm(context)
    }
}