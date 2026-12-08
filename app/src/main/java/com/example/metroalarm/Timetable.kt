package com.example.metroalarm

import android.content.Context
import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class PathNode(
    val name: String,
    val leg: Int,
    val idx: Int,
    val line: Int,
    val changeToRoute: Int?
)

object TripPath {
    fun build(legs: List<Leg>): List<PathNode> {
        val out = ArrayList<PathNode>()
        legs.forEachIndexed { li, l ->
            if (l.route !in Metro.lines.indices) return@forEachIndexed
            val st = Metro.lines[l.route].stations
            if (l.from !in st.indices || l.to !in st.indices) return@forEachIndexed
            val dir = if (l.to >= l.from) 1 else -1
            if (l.from == l.to) return@forEachIndexed
            val next = legs.getOrNull(li + 1)
            var i = if (li == 0) l.from else l.from + dir
            while (true) {
                val isEnd = i == l.to
                out.add(
                    PathNode(
                        name = st[i], leg = li, idx = i,
                        line = Metro.lineNumbers[l.route],
                        changeToRoute = if (isEnd && next != null) next.route else null
                    )
                )
                if (isEnd) break
                i += dir
            }
        }
        return out
    }
}

object TimeFmt {
    fun time(ctx: Context, epoch: Long): String {
        val pattern = if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epoch))
    }

    fun timeSec(ctx: Context, epoch: Long): String {
        val pattern = if (DateFormat.is24HourFormat(ctx)) "HH:mm:ss" else "h:mm:ss a"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epoch))
    }
}

object Timetable {
    private const val PRE_ALERT_MS = 30_000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("timetable", Context.MODE_PRIVATE)
    private fun boardPrefs(ctx: Context) = ctx.getSharedPreferences("board", Context.MODE_PRIVATE)

    // Optional per-station arrival times (kept for the position model; the board feature does not use it)
    fun all(ctx: Context): Map<String, Long> {
        val raw = prefs(ctx).getString("times", "") ?: ""
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, Long>()
        raw.split(";").forEach { part ->
            val i = part.lastIndexOf('|')
            if (i > 0) {
                part.substring(i + 1).toLongOrNull()?.let { out[part.substring(0, i)] = it }
            }
        }
        return out
    }

    fun clear(ctx: Context) {
        prefs(ctx).edit().remove("times").apply()
        boardPrefs(ctx).edit().clear().apply()
    }

    fun count(ctx: Context): Int = boardPrefs(ctx).all.size

    // ----- Platform board: minutes shown on the board -> clock times from the phone's time -----

    fun parseMinutes(text: String): List<Int> =
        Regex("\\d+").findAll(text)
            .mapNotNull { it.value.toIntOrNull() }
            .filter { it in 0..180 }
            .distinct()
            .sorted()
            .take(5)
            .toList()

    fun boardSet(ctx: Context, station: String, epochs: List<Long>, chosen: Int) {
        val c = epochs.getOrNull(chosen) ?: 0L
        boardPrefs(ctx).edit().putString("b_$station", "$c;${epochs.joinToString(",")}").apply()
    }

    fun boardTrains(ctx: Context, station: String): List<Long> {
        val raw = boardPrefs(ctx).getString("b_$station", null) ?: return emptyList()
        val parts = raw.split(";")
        if (parts.size < 2) return emptyList()
        return parts[1].split(",").mapNotNull { it.toLongOrNull() }
    }

    fun chosenDeparture(ctx: Context, station: String): Long? {
        val raw = boardPrefs(ctx).getString("b_$station", null) ?: return null
        val c = raw.split(";").firstOrNull()?.toLongOrNull() ?: return null
        return if (c > 0) c else null
    }

    // ----- Position and arrival model -----

    private fun known(
        stations: List<String>, anchorIdx: Int, anchorT: Long, dir: Int,
        manual: Map<String, Long>, upto: Int?
    ): List<Pair<Int, Long>> {
        val pts = ArrayList<Pair<Int, Long>>()
        pts.add(anchorIdx to anchorT)
        var lastT = anchorT
        var k = anchorIdx + dir
        while (k in stations.indices) {
            if (upto != null && dir * (k - upto) > 0) break
            val t = manual[stations[k]]
            if (t != null && t > lastT) {
                pts.add(k to t)
                lastT = t
            }
            k += dir
        }
        return pts
    }

    fun posAt(
        ctx: Context, stations: List<String>, anchorIdx: Int, anchorT: Long, dir: Int,
        nowMs: Long, def: Double, manual: Map<String, Long>
    ): Float {
        val pts = known(stations, anchorIdx, anchorT, dir, manual, null)
        if (nowMs <= pts[0].second) return pts[0].first.toFloat()
        for (i in 0 until pts.size - 1) {
            val (i0, t0) = pts[i]
            val (i1, t1) = pts[i + 1]
            if (nowMs <= t1) {
                val f = (nowMs - t0).toDouble() / (t1 - t0).toDouble()
                return (i0 + (i1 - i0) * f).toFloat()
            }
        }
        val last = pts.last()
        val mins = ((nowMs - last.second) / 60000.0).coerceAtLeast(0.0)
        return Learning.posAt(ctx, stations, last.first, dir, mins, def)
    }

    fun etaTo(
        ctx: Context, stations: List<String>, anchorIdx: Int, anchorT: Long,
        destIdx: Int, def: Double, manual: Map<String, Long>
    ): Long {
        val dir = if (destIdx >= anchorIdx) 1 else -1
        val pts = known(stations, anchorIdx, anchorT, dir, manual, destIdx)
        val last = pts.last()
        return last.second + (Learning.sum(ctx, stations, last.first, destIdx, def) * 60_000).toLong()
    }

    // Position plus the index of the station where the train is waiting (-1 if moving)
    fun stateAt(
        ctx: Context, stations: List<String>, anchorIdx: Int, anchorT: Long, dir: Int,
        nowMs: Long, def: Double, manual: Map<String, Long>
    ): Pair<Float, Int> {
        val pts = known(stations, anchorIdx, anchorT, dir, manual, null)
        if (pts.size > 1) {
            return posAt(ctx, stations, anchorIdx, anchorT, dir, nowMs, def, manual) to -1
        }
        val mins = ((nowMs - anchorT) / 60000.0).coerceAtLeast(0.0)
        return Learning.stateAt(ctx, stations, anchorIdx, dir, mins, def)
    }

    // When to alert: just before the train reaches the station before the exit
    fun alertAt(
        ctx: Context, stations: List<String>, anchorIdx: Int, anchorT: Long,
        destIdx: Int, def: Double, manual: Map<String, Long>
    ): Long {
        val dir = if (destIdx >= anchorIdx) 1 else -1
        val pen = destIdx - dir
        return if (dir * (pen - anchorIdx) > 0) {
            etaTo(ctx, stations, anchorIdx, anchorT, pen, def, manual) - PRE_ALERT_MS
        } else {
            anchorT
        }
    }
}
