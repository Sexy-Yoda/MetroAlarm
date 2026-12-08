package com.example.metroalarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat

class AlarmService : Service() {
    companion object {
        const val ACTION_STOP = "com.example.metroalarm.STOP"
        const val ACTION_SNOOZE = "com.example.metroalarm.SNOOZE"
        private const val CHANNEL = "metro_alarm"
    }

    private var wl: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())

    private fun pref(key: String, def: Int): Int =
        getSharedPreferences("settings", Context.MODE_PRIVATE).getInt(key, def)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopAll(); return START_NOT_STICKY }
            ACTION_SNOOZE -> {
                val minutes = pref("snooze", 1).coerceIn(1, 10)
                AlarmScheduler.schedule(this, System.currentTimeMillis() + minutes * 60_000L)
                stopAll(); return START_NOT_STICKY
            }
        }
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "Arrival alert", NotificationManager.IMPORTANCE_HIGH)
            ch.setSound(null, null)
            ch.enableVibration(false)
            ch.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            nm.createNotificationChannel(ch)
        }
        val full = PendingIntent.getActivity(
            this, 1, Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPi = PendingIntent.getService(
            this, 2, Intent(this, AlarmService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Get ready")
            .setContentText("Your station is coming up")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(full, true)
            .addAction(0, "Dismiss", stopPi)
            .build()
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "metroalarm:wl").apply { acquire(2 * 60_000L) }
        vibrate()
        handler.postDelayed({ stopAll() }, 2 * 60_000L)
        return START_NOT_STICKY
    }

    private fun vibrator(): Vibrator =
        if (Build.VERSION.SDK_INT >= 31)
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)

    private fun vibrate() {
        val v = vibrator()
        val timings = longArrayOf(0, 400, 300, 400, 300, 800, 1500)
        val amps = when (pref("vib", 1)) {
            0 -> intArrayOf(0, 60, 0, 90, 0, 130, 0)
            2 -> intArrayOf(0, 200, 0, 255, 0, 255, 0)
            else -> intArrayOf(0, 80, 0, 140, 0, 255, 0)
        }
        val effect = if (v.hasAmplitudeControl())
            VibrationEffect.createWaveform(timings, amps, 0)
        else VibrationEffect.createWaveform(timings, 0)
        v.vibrate(effect)
    }

    private fun stopAll() {
        handler.removeCallbacksAndMessages(null)
        vibrator().cancel()
        wl?.let { if (it.isHeld) it.release() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        vibrator().cancel()
        wl?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}