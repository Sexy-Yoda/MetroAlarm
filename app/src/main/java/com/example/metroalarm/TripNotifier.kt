package com.example.metroalarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

const val MISSED_GRACE_MS = 120_000L

class TripNotifDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.getSharedPreferences("tripnotif", Context.MODE_PRIVATE)
            .edit().putBoolean("dismissed", true).apply()
    }
}

class MissedStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TripNotifier.diag(context, "missed-check alarm received")
        if (TripStore.startAt(context) <= 0 || TripStore.arrivalAt(context) <= 0) {
            TripNotifier.diag(context, "alarm received but no active trip, notification removed")
            TripNotifier.cancel(context)
            return
        }
        TripNotifier.refreshFromStore(context)
    }
}

class TripActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            TripNotifier.ACTION_END -> TripNotifier.endFromNotification(context)
            TripNotifier.ACTION_EXTEND -> TripNotifier.extend(context, 3)
            TripNotifier.ACTION_NOBOARD -> TripNotifier.endFromNotification(context)
        }
    }
}

object TripNotifier {
    const val ACTION_END = "com.example.metroalarm.TRIP_END"
    const val ACTION_EXTEND = "com.example.metroalarm.TRIP_EXTEND"
    const val ACTION_NOBOARD = "com.example.metroalarm.TRIP_NOBOARD"

    private const val CH_TRIP = "trip_progress"
    private const val CH_MISSED = "trip_missed"
    private const val CH_BOARD = "trip_board"
    private const val ID = 2
    private const val BOARD_ID = 3
    private const val DIAG_REPEAT_MS = 60_000L

    @Volatile private var lastKey: String? = null
    @Volatile private var channelsReady = false
    @Volatile private var lastDiagMsg = ""
    @Volatile private var lastDiagAt = 0L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("tripnotif", Context.MODE_PRIVATE)

    private fun appLang(ctx: Context): AppLang =
        langOf(ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("lang", 0))

    fun diag(ctx: Context, msg: String) {
        val now = System.currentTimeMillis()
        if (msg == lastDiagMsg && now - lastDiagAt < DIAG_REPEAT_MS) return
        lastDiagMsg = msg
        lastDiagAt = now
        val t = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(now))
        prefs(ctx).edit().putString("diag", "$t $msg").apply()
    }

    fun lastDiag(ctx: Context): String = prefs(ctx).getString("diag", "nothing yet") ?: "nothing yet"

    fun reset(ctx: Context) {
        lastKey = null
        prefs(ctx).edit().putBoolean("dismissed", false).putLong("missedFor", 0L).apply()
    }

    fun undismiss(ctx: Context) {
        lastKey = null
        prefs(ctx).edit().putBoolean("dismissed", false).apply()
    }

    private fun missedPi(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 12, Intent(ctx, MissedStopReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    fun scheduleMissedCheck(ctx: Context, arrivalAt: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = missedPi(ctx)
        val at = arrivalAt + MISSED_GRACE_MS
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        try {
            if (AlarmScheduler.canScheduleExact(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                diag(ctx, "missed-check scheduled (exact) for ${fmt.format(Date(at))}")
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                diag(ctx, "missed-check scheduled (NOT exact, permission missing) for ${fmt.format(Date(at))}")
            }
        } catch (e: SecurityException) {
            diag(ctx, "missed-check could not be scheduled: ${e.message}")
        }
    }

    fun cancel(ctx: Context) {
        lastKey = null
        NotificationManagerCompat.from(ctx).cancel(ID)
        NotificationManagerCompat.from(ctx).cancel(BOARD_ID)
        ctx.getSystemService(AlarmManager::class.java).cancel(missedPi(ctx))
        prefs(ctx).edit().putLong("missedFor", 0L).apply()
    }

    fun cancelBoardPrompt(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancel(BOARD_ID)
    }

    private fun lineColor(route: Int): Int = when (Metro.lineNumbers[route]) {
        1 -> 0xFF2F4FA3.toInt()
        2 -> 0xFFE53935.toInt()
        else -> 0xFF8E3FC0.toInt()
    }

    private fun ensureChannels(ctx: Context) {
        if (channelsReady) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val lang = appLang(ctx)
        if (nm.getNotificationChannel(CH_TRIP) == null) {
            val ch = NotificationChannel(
                CH_TRIP, tr(lang, "Trip progress", "تقدم الرحلة"), NotificationManager.IMPORTANCE_LOW
            )
            ch.description = tr(lang, "Shows your current trip and the next stop", "يعرض رحلتك الحالية والمحطة التالية")
            ch.setSound(null, null)
            ch.enableVibration(false)
            nm.createNotificationChannel(ch)
        }
        if (nm.getNotificationChannel(CH_MISSED) == null) {
            val ch = NotificationChannel(
                CH_MISSED, tr(lang, "Missed stop", "محطة فائتة"), NotificationManager.IMPORTANCE_HIGH
            )
            ch.description = tr(lang, "Warns you when your estimated arrival has passed", "ينبهك عند تجاوز وقت الوصول المتوقع")
            ch.setSound(null, null)
            ch.enableVibration(true)
            ch.vibrationPattern = longArrayOf(0, 300, 200, 300, 200, 600)
            nm.createNotificationChannel(ch)
        }
        if (nm.getNotificationChannel(CH_BOARD) == null) {
            val ch = NotificationChannel(
                CH_BOARD, tr(lang, "Boarding check", "التأكد من الركوب"), NotificationManager.IMPORTANCE_DEFAULT
            )
            ch.description = tr(lang, "Asks whether you boarded the train", "يسأل إن كنت قد ركبت القطار")
            ch.setSound(null, null)
            ch.enableVibration(false)
            nm.createNotificationChannel(ch)
        }
        channelsReady = true
    }

    fun refreshFromStore(ctx: Context) {
        val arrival = TripStore.arrivalAt(ctx)
        val route = TripStore.tripLine(ctx)
        if (TripStore.startAt(ctx) <= 0 || arrival <= 0 || route !in Metro.lines.indices) {
            diag(ctx, "no valid saved trip (arrival=$arrival, line=$route), notification removed")
            cancel(ctx)
            return
        }
        if (TripStore.boardPending(ctx)) {
            diag(ctx, "waiting for boarding confirmation, trip notification not posted")
            return
        }

        var legs = Planner.decode(TripStore.legs(ctx))
        var legIdx = TripStore.legIdx(ctx)
        if (legs.isEmpty()) {
            legs = listOf(Leg(route, TripStore.tripFrom(ctx), TripStore.tripTo(ctx)))
            legIdx = 0
        }
        legIdx = legIdx.coerceIn(0, legs.lastIndex)

        val st = Metro.lines[route].stations
        val dir = if (TripStore.tripTo(ctx) >= TripStore.tripFrom(ctx)) 1 else -1
        // Same position model as the app screen (includes manual platform-board times), so the
        // notification and the map never disagree.
        val pos = Timetable.posAt(
            ctx, st, TripStore.anchorIdx(ctx).coerceIn(0, st.lastIndex), TripStore.anchorTime(ctx), dir,
            System.currentTimeMillis(), TripStore.defSeg(ctx).toDouble(), Timetable.all(ctx)
        )
        update(ctx, legs, legIdx, pos, arrival, appLang(ctx))
    }

    fun extend(ctx: Context, minutes: Int) {
        val arrival = TripStore.arrivalAt(ctx)
        if (arrival <= 0) return
        val now = System.currentTimeMillis()
        val newArrival = max(arrival, now) + minutes * 60_000L
        val delta = newArrival - arrival
        TripStore.saveAnchor(
            ctx, TripStore.anchorIdx(ctx), TripStore.anchorTime(ctx) + delta, TripStore.anchorConfirmed(ctx)
        )
        val route = TripStore.tripLine(ctx)
        var alertT = now + 5_000
        if (route in Metro.lines.indices) {
            val st = Metro.lines[route].stations
            alertT = Timetable.alertAt(
                ctx, st, TripStore.anchorIdx(ctx).coerceIn(0, st.lastIndex), TripStore.anchorTime(ctx),
                TripStore.tripTo(ctx), TripStore.defSeg(ctx).toDouble(), Timetable.all(ctx)
            )
        }
        val already = TripStore.alerted(ctx) == TripStore.legIdx(ctx)
        if (already && alertT <= now) {
            TripStore.save(ctx, TripStore.alarmAt(ctx), newArrival)
        } else {
            if (already) TripStore.setAlerted(ctx, -1)
            val alarmAt = maxOf(alertT, now + 5_000)
            AlarmScheduler.schedule(ctx, alarmAt, newArrival)
            TripStore.save(ctx, alarmAt, newArrival)
        }
        scheduleMissedCheck(ctx, newArrival)
        reset(ctx)
        refreshFromStore(ctx)
    }

    fun endFromNotification(ctx: Context) {
        AlarmScheduler.cancel(ctx)
        TripStore.save(ctx, 0L, 0L)
        TripStore.saveTrip(ctx, 0L, -1, 0, 0, TripStore.defSeg(ctx))
        TripStore.saveLegs(ctx, "", 0)
        cancel(ctx)
    }

    private fun actionPi(ctx: Context, code: Int, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code, Intent(ctx, TripActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    @SuppressLint("MissingPermission")
    fun postBoardPrompt(ctx: Context, lang: AppLang, startName: String) {
        try {
            val nm = NotificationManagerCompat.from(ctx)
            if (!nm.areNotificationsEnabled()) return
            ensureChannels(ctx)
            val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            val open = PendingIntent.getActivity(
                ctx, 31, Intent(ctx, MainActivity::class.java).addFlags(flags),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val yes = PendingIntent.getActivity(
                ctx, 30, Intent(ctx, MainActivity::class.java).putExtra("boardAnswer", "yes").addFlags(flags),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val n = NotificationCompat.Builder(ctx, CH_BOARD)
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle(tr(lang, "Did you board the train?", "هل ركبت القطار؟"))
                .setContentText(
                    tr(
                        lang,
                        "Waiting at $startName. Your trip starts when you confirm.",
                        "في انتظارك في $startName. تبدأ رحلتك عند التأكيد."
                    )
                )
                .setContentIntent(open)
                .setAutoCancel(false)
                .addAction(0, tr(lang, "Yes, I'm on board", "نعم، أنا على متن القطار"), yes)
                .addAction(0, tr(lang, "I won't board", "لن أركب"), actionPi(ctx, 32, ACTION_NOBOARD))
                .build()
            nm.notify(BOARD_ID, n)
        } catch (t: Throwable) {
            diag(ctx, "ERROR posting board prompt: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    fun update(ctx: Context, legs: List<Leg>, legIdx: Int, pos: Float, arrivalAt: Long, lang: AppLang) {
        try {
            updateInternal(ctx, legs, legIdx, pos, arrivalAt, lang)
        } catch (t: Throwable) {
            diag(ctx, "ERROR while posting: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun updateInternal(ctx: Context, legs: List<Leg>, legIdx: Int, pos: Float, arrivalAt: Long, lang: AppLang) {
        if (legs.isEmpty() || legIdx !in legs.indices) return
        if (TripStore.startAt(ctx) <= 0 || TripStore.arrivalAt(ctx) <= 0) {
            diag(ctx, "no saved trip, notification removed")
            cancel(ctx)
            return
        }
        if (TripStore.boardPending(ctx)) return
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val missed = now >= arrivalAt + MISSED_GRACE_MS - 5_000
        val firstMissedAlert = missed && p.getLong("missedFor", 0L) != arrivalAt
        if (p.getBoolean("dismissed", false) && !firstMissedAlert) {
            diag(ctx, "skipped: you dismissed the notification earlier")
            return
        }

        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) {
            diag(ctx, "skipped: notifications are turned off for this app")
            return
        }

        val leg = legs[legIdx]
        val st = Metro.lines[leg.route].stations
        val exitName = Names.display(st[leg.to], lang)
        val isLast = legIdx == legs.lastIndex
        val finalLeg = legs.last()
        val finalName = Names.display(Metro.lines[finalLeg.route].stations[finalLeg.to], lang)

        val dir = if (leg.to >= leg.from) 1 else -1
        val posC = if (dir > 0) minOf(pos, leg.to.toFloat()) else maxOf(pos, leg.to.toFloat())
        val curName = Names.display(st[posC.roundToInt().coerceIn(0, st.lastIndex)], lang)

        val stops = abs(leg.to - leg.from).coerceAtLeast(1)
        val done = abs(posC - leg.from).coerceIn(0f, stops.toFloat())
        val progress = if (missed) stops * 100 else (done * 100).toInt().coerceIn(0, stops * 100)
        val left = ceil(abs(leg.to - posC).toDouble()).toInt().coerceAtLeast(0)
        val leftText = stopsLeft(lang, left)

        val nextIdx = leg.to + dir
        val nextName = if (nextIdx in st.indices) Names.display(st[nextIdx], lang) else null

        val title: String
        val text: String
        if (missed) {
            title = if (isLast) tr(lang, "You may have missed $exitName", "ربما فاتتك محطة $exitName")
            else tr(lang, "You may have missed your change at $exitName", "ربما فاتك التبديل في $exitName")
            text = if (nextName != null)
                tr(
                    lang,
                    "Estimated arrival has passed. Next stop: $nextName. Tap to check where you are.",
                    "تجاوز وقت الوصول المتوقع. المحطة التالية: $nextName. اضغط للتأكد من موقعك."
                )
            else tr(
                lang,
                "Estimated arrival has passed. Tap to check where you are.",
                "تجاوز وقت الوصول المتوقع. اضغط للتأكد من موقعك."
            )
        } else {
            title = if (isLast) tr(lang, "Get off at $exitName", "انزل في $exitName")
            else tr(lang, "Change at $exitName", "بدّل في $exitName")
            text = if (isLast) {
                "${routeText(lang, leg.route)} - $leftText"
            } else {
                val next = legs[legIdx + 1]
                val nextExit = Names.display(Metro.lines[next.route].stations[next.to], lang)
                tr(
                    lang,
                    "$leftText - then ${routeText(lang, next.route)} toward $nextExit",
                    "$leftText - ثم ${routeText(lang, next.route)} باتجاه $nextExit"
                )
            }
        }

        val key = "$missed|${leg.route}|$title|$text|$finalName|$progress|$arrivalAt|$curName"
        if (!firstMissedAlert && key == lastKey) return

        ensureChannels(ctx)

        val open = PendingIntent.getActivity(
            ctx, 10,
            Intent(ctx, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            ),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val deleted = PendingIntent.getBroadcast(
            ctx, 11, Intent(ctx, TripNotifDismissReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val b = NotificationCompat.Builder(ctx, if (missed) CH_MISSED else CH_TRIP)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(tr(lang, "Now: $curName · To $finalName", "الآن: $curName · إلى $finalName"))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(!firstMissedAlert)
            .setContentIntent(open)
            .setDeleteIntent(deleted)

        if (missed) {
            b.setOngoing(false)
            b.setAutoCancel(false)
            b.setShowWhen(false)
            b.setPriority(NotificationCompat.PRIORITY_HIGH)
            b.addAction(0, tr(lang, "Still on train (+3 min)", "ما زلت في القطار (+3 د)"), actionPi(ctx, 21, ACTION_EXTEND))
            b.addAction(0, tr(lang, "I got off", "نزلت"), actionPi(ctx, 20, ACTION_END))
        } else {
            b.setOngoing(true)
            b.setRequestPromotedOngoing(true)
            b.setShowWhen(true)
                .setWhen(arrivalAt)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
            b.addAction(0, tr(lang, "End trip", "إنهاء الرحلة"), actionPi(ctx, 20, ACTION_END))
        }

        if (Build.VERSION.SDK_INT >= 36) {
            val color = if (missed) 0xFFE53935.toInt() else lineColor(leg.route)
            val segments = (1..stops).map {
                NotificationCompat.ProgressStyle.Segment(100).setColor(color)
            }
            b.setStyle(
                NotificationCompat.ProgressStyle()
                    .setProgressSegments(segments)
                    .setProgress(progress)
            )
        } else {
            b.setProgress(stops * 100, progress, false)
        }

        nm.notify(ID, b.build())
        lastKey = key
        if (firstMissedAlert) p.edit().putLong("missedFor", arrivalAt).apply()
        diag(ctx, if (missed) "posted MISSED notification" else "posted normal notification")
    }
}
