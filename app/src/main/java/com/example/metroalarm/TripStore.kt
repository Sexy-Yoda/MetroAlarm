package com.example.metroalarm

import android.content.Context

object TripStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("trip", Context.MODE_PRIVATE)

    fun save(ctx: Context, alarmAt: Long, arrivalAt: Long) {
        val e = prefs(ctx).edit().putLong("alarm", alarmAt)
        if (arrivalAt >= 0) e.putLong("arrival", arrivalAt)
        e.apply()
    }

    fun saveTrip(ctx: Context, startAt: Long, line: Int, from: Int, to: Int, defSeg: Float) {
        prefs(ctx).edit()
            .putLong("start", startAt).putInt("line", line)
            .putInt("from", from).putInt("to", to)
            .putInt("anchor", from).putLong("anchorT", startAt).putBoolean("conf", false)
            .putFloat("defSeg", defSeg)
            .putBoolean("boardPending", false)
            .putInt("doorState", 0).putInt("doorIdx", 0).putLong("doorT", 0L)
            .putInt("alerted", -1)
            .apply()
    }

    fun saveLegs(ctx: Context, legs: String, legIdx: Int) {
        prefs(ctx).edit().putString("legs", legs).putInt("legIdx", legIdx).apply()
    }

    fun saveLeg(
        ctx: Context, legIdx: Int, line: Int, from: Int, to: Int,
        anchorIdx: Int, anchorT: Long, confirmed: Boolean
    ) {
        prefs(ctx).edit()
            .putInt("legIdx", legIdx).putInt("line", line)
            .putInt("from", from).putInt("to", to)
            .putInt("anchor", anchorIdx).putLong("anchorT", anchorT)
            .putBoolean("conf", confirmed).apply()
    }

    fun saveAnchor(ctx: Context, idx: Int, time: Long, confirmed: Boolean) {
        prefs(ctx).edit().putInt("anchor", idx).putLong("anchorT", time).putBoolean("conf", confirmed).apply()
    }

    fun saveBoard(ctx: Context, pending: Boolean) {
        prefs(ctx).edit().putBoolean("boardPending", pending).apply()
    }

    fun saveDoor(ctx: Context, state: Int, idx: Int, time: Long) {
        prefs(ctx).edit().putInt("doorState", state).putInt("doorIdx", idx).putLong("doorT", time).apply()
    }

    fun setAlerted(ctx: Context, legIdx: Int) {
        prefs(ctx).edit().putInt("alerted", legIdx).apply()
    }

    fun alarmAt(ctx: Context): Long = prefs(ctx).getLong("alarm", 0L)
    fun arrivalAt(ctx: Context): Long = prefs(ctx).getLong("arrival", 0L)
    fun startAt(ctx: Context): Long = prefs(ctx).getLong("start", 0L)
    fun tripLine(ctx: Context): Int = prefs(ctx).getInt("line", -1)
    fun tripFrom(ctx: Context): Int = prefs(ctx).getInt("from", 0)
    fun tripTo(ctx: Context): Int = prefs(ctx).getInt("to", 0)
    fun anchorIdx(ctx: Context): Int = prefs(ctx).getInt("anchor", 0)
    fun anchorTime(ctx: Context): Long = prefs(ctx).getLong("anchorT", 0L)
    fun anchorConfirmed(ctx: Context): Boolean = prefs(ctx).getBoolean("conf", false)
    fun defSeg(ctx: Context): Float = prefs(ctx).getFloat("defSeg", 2f)
    fun legs(ctx: Context): String = prefs(ctx).getString("legs", "") ?: ""
    fun legIdx(ctx: Context): Int = prefs(ctx).getInt("legIdx", 0)
    fun boardPending(ctx: Context): Boolean = prefs(ctx).getBoolean("boardPending", false)
    fun doorState(ctx: Context): Int = prefs(ctx).getInt("doorState", 0)
    fun doorIdx(ctx: Context): Int = prefs(ctx).getInt("doorIdx", 0)
    fun doorTime(ctx: Context): Long = prefs(ctx).getLong("doorT", 0L)
    fun alerted(ctx: Context): Int = prefs(ctx).getInt("alerted", -1)

    fun clearAlarm(ctx: Context) { prefs(ctx).edit().remove("alarm").apply() }
    fun clear(ctx: Context) { prefs(ctx).edit().clear().apply() }
}
