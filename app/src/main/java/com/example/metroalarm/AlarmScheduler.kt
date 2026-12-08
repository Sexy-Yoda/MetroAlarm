package com.example.metroalarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object AlarmScheduler {
    private fun am(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

    fun canScheduleExact(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 31) am(ctx).canScheduleExactAlarms() else true

    private fun firePi(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 100, Intent(ctx, AlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun schedule(ctx: Context, alarmAt: Long, arrivalAt: Long = -1L): Boolean {
        if (!canScheduleExact(ctx)) return false
        val show = PendingIntent.getActivity(
            ctx, 101, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return try {
            am(ctx).setAlarmClock(AlarmManager.AlarmClockInfo(alarmAt, show), firePi(ctx))
            TripStore.save(ctx, alarmAt, arrivalAt)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    /**
     * Tries an exact alarm first. If exact alarms are not allowed, falls back to an inexact
     * alarm that still wakes the phone, so the alert is late rather than lost.
     * Returns true only if the alarm is exact.
     */
    fun scheduleBestEffort(ctx: Context, alarmAt: Long, arrivalAt: Long = -1L): Boolean {
        if (schedule(ctx, alarmAt, arrivalAt)) return true
        try {
            am(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarmAt, firePi(ctx))
            TripStore.save(ctx, alarmAt, arrivalAt)
        } catch (e: SecurityException) {
            // Nothing more we can do; the caller already knows the alarm is not exact.
        }
        return false
    }

    fun cancel(ctx: Context) {
        am(ctx).cancel(firePi(ctx))
        // stopService is safe from the background (startService is not on Android 8+).
        // AlarmService.onDestroy cancels the vibration and releases the wake lock.
        ctx.stopService(Intent(ctx, AlarmService::class.java))
        TripStore.clear(ctx)
    }
}
