package com.example.metroalarm

import android.content.Context
import kotlin.math.abs

object Learning {
    private const val DWELL_DEF_MIN = 0.2

    private fun sp(ctx: Context) = ctx.getSharedPreferences("learn", Context.MODE_PRIVATE)
    private fun key(st: List<String>, i: Int, j: Int) = "seg:${st[i]}>${st[j]}"

    fun segMin(ctx: Context, st: List<String>, i: Int, j: Int, def: Double): Double {
        val p = sp(ctx)
        val s = p.getFloat(key(st, i, j), -1f)
        if (s > 0f) return s.toDouble()
        val g = p.getFloat("avg", -1f)
        if (g > 0f && p.getInt("n", 0) >= 3) return g.toDouble()
        return def
    }

    fun dwell(ctx: Context, name: String): Double {
        val p = sp(ctx)
        val s = p.getFloat("dwell:$name", -1f)
        if (s > 0f) return s.toDouble()
        val g = p.getFloat("dwellAvg", -1f)
        if (g > 0f && p.getInt("dn", 0) >= 3) return g.toDouble()
        return DWELL_DEF_MIN
    }

    fun observeDwell(ctx: Context, name: String, minutes: Double): Boolean {
        if (minutes < 0.05 || minutes > 3.0) return false
        val p = sp(ctx)
        val old = p.getFloat("dwell:$name", -1f)
        val v = minutes.toFloat()
        val e = p.edit()
        e.putFloat("dwell:$name", if (old > 0f) old * 0.7f + v * 0.3f else v)
        val g = p.getFloat("dwellAvg", -1f)
        e.putFloat("dwellAvg", if (g > 0f) g * 0.85f + v * 0.15f else v)
        e.putInt("dn", p.getInt("dn", 0) + 1)
        e.apply()
        return true
    }

    private fun dwellSum(ctx: Context, st: List<String>, a: Int, b: Int, includeFirst: Boolean): Double {
        if (a == b) return 0.0
        val d = if (b > a) 1 else -1
        var i = if (includeFirst) a else a + d
        var t = 0.0
        while (i != b) { t += dwell(ctx, st[i]); i += d }
        return t
    }

    // Running time plus the wait at every station between a and b
    fun sum(ctx: Context, st: List<String>, a: Int, b: Int, def: Double): Double {
        if (a == b) return 0.0
        val d = if (b > a) 1 else -1
        var t = 0.0
        var i = a
        while (i != b) { t += segMin(ctx, st, i, i + d, def); i += d }
        return t + dwellSum(ctx, st, a, b, false)
    }

    // Returns (position, index of the station the train is waiting at or -1)
    fun stateAt(ctx: Context, st: List<String>, anchor: Int, dir: Int, elapsedMin: Double, def: Double): Pair<Float, Int> {
        var p = anchor
        var rem = elapsedMin.coerceAtLeast(0.0)
        val d0 = dwell(ctx, st[p])
        if (rem < d0) return p.toFloat() to p
        rem -= d0
        while (true) {
            val next = p + dir
            if (next < 0 || next > st.lastIndex) return p.toFloat() to p
            val m = segMin(ctx, st, p, next, def)
            if (rem >= m) {
                rem -= m
                p = next
                val d = dwell(ctx, st[p])
                if (rem < d) return p.toFloat() to p
                rem -= d
            } else {
                return (p + dir * (rem / m).toFloat()) to -1
            }
        }
    }

    fun posAt(ctx: Context, st: List<String>, anchor: Int, dir: Int, elapsedMin: Double, def: Double): Float =
        stateAt(ctx, st, anchor, dir, elapsedMin, def).first

    private fun learnTravel(ctx: Context, st: List<String>, a: Int, b: Int, travelMin: Double): Boolean {
        val k = abs(b - a)
        if (k == 0 || travelMin <= 0) return false
        val per = travelMin / k
        if (per < 0.3 || per > 8.0) return false
        val d = if (b > a) 1 else -1
        val alpha = if (k == 1) 0.3f else 0.15f
        val p = sp(ctx)
        val e = p.edit()
        var i = a
        while (i != b) {
            val kk = key(st, i, i + d)
            val old = p.getFloat(kk, -1f)
            e.putFloat(kk, if (old > 0f) old * (1 - alpha) + per.toFloat() * alpha else per.toFloat())
            i += d
        }
        val g = p.getFloat("avg", -1f)
        e.putFloat("avg", if (g > 0f) g * 0.8f + per.toFloat() * 0.2f else per.toFloat())
        e.putInt("n", p.getInt("n", 0) + 1)
        e.apply()
        return true
    }

    // Map tap: from arriving at a to arriving at b (includes the wait at a)
    fun observe(ctx: Context, st: List<String>, a: Int, b: Int, elapsedMin: Double): Boolean =
        learnTravel(ctx, st, a, b, elapsedMin - dwellSum(ctx, st, a, b, true))

    // Doors: from doors closing at a to doors opening at b
    fun observeTravel(ctx: Context, st: List<String>, a: Int, b: Int, elapsedMin: Double): Boolean =
        learnTravel(ctx, st, a, b, elapsedMin - dwellSum(ctx, st, a, b, false))

    fun stats(ctx: Context): Pair<Float, Int>? {
        val p = sp(ctx)
        val n = p.getInt("n", 0)
        return if (n > 0) p.getFloat("avg", 0f) to n else null
    }

    fun reset(ctx: Context) { sp(ctx).edit().clear().apply() }
}
