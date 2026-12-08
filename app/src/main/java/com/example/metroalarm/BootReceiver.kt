package com.example.metroalarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restores the trip alarm after a reboot, an app update, or a change to the
 * exact-alarm permission (Android cancels alarms in those cases).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> restore(context)
        }
    }

    private fun restore(ctx: Context) {
        val now = System.currentTimeMillis()
        val arrival = TripStore.arrivalAt(ctx)
        val tripActive = TripStore.startAt(ctx) > 0 && arrival > 0
        val waitingToBoard = TripStore.boardPending(ctx)
        val alarmAt = TripStore.alarmAt(ctx)

        if (alarmAt > now) {
            AlarmScheduler.scheduleBestEffort(ctx, alarmAt)
        } else if (alarmAt > 0 && tripActive && !waitingToBoard &&
            TripStore.alerted(ctx) != TripStore.legIdx(ctx) && arrival > now
        ) {
            // The alert time passed while the phone was off, but the rider has not reached
            // the exit yet, so alert straight away instead of dropping it.
            AlarmScheduler.scheduleBestEffort(ctx, now + 5_000L)
        } else {
            TripStore.clearAlarm(ctx)
        }

        if (tripActive && !waitingToBoard) {
            TripNotifier.scheduleMissedCheck(ctx, arrival)
            TripNotifier.refreshFromStore(ctx)
        }
    }
}
