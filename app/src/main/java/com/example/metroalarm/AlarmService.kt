package com.example.metroalarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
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

    private fun appLang(): AppLang = langOf(pref("lang", 0))

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopAll(); return START_NOT_STICKY }
            ACTION_SNOOZE -> {
                val minutes = pref("snooze", 1).coerceIn(1, 10)
                // Falls back to an inexact alarm if exact alarms were revoked, so the snooze still rings.
                AlarmScheduler.scheduleBestEffort(this, System.currentTimeMillis() + minutes * 60_000L)
                stopAll(); return START_NOT_STICKY
            }
        }
        val lang = appLang()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(
                CHANNEL, tr(lang, "Arrival alert", "تنبيه الوصول"), NotificationManager.IMPORTANCE_HIGH
            )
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
        val snoozePi = PendingIntent.getService(
            this, 3, Intent(this, AlarmService::class.java).setAction(ACTION_SNOOZE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(tr(lang, "Get ready", "استعد"))
            .setContentText(tr(lang, "Your station is coming up", "محطتك تقترب"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(full)
            .addAction(0, tr(lang, "Dismiss", "إيقاف"), stopPi)
            .addAction(0, tr(lang, "Snooze", "غفوة"), snoozePi)
        // On Android 14+ the full-screen permission can be revoked. Without it the alert still
        // shows as a heads-up notification (tap opens the alarm screen) and the vibration still runs.
        if (Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()) {
            builder.setFullScreenIntent(full, true)
        }
        val n = builder.build()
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
        // Mark the vibration as an alarm so Do Not Disturb and OEM power rules are less likely to mute it.
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        @Suppress("DEPRECATION")
        v.vibrate(effect, attrs)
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