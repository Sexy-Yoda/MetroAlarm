package com.example.metroalarm

data class Leg(val route: Int, val from: Int, val to: Int)

object Planner {
    const val TRANSFER_MIN = 4.0
    private const val TRANSFER_PENALTY = 5.0

    fun routeShort(r: Int): String = when (r) {
        0 -> "Line 1"
        1 -> "Line 2"
        2 -> "Line 3 (Branch A)"
        else -> "Line 3 (Branch B)"
    }

    fun encode(legs: List<Leg>): String =
        legs.joinToString(";") { "${it.route}:${it.from}:${it.to}" }

    fun decode(s: String): List<Leg> {
        if (s.isBlank()) return emptyList()
        return s.split(";").mapNotNull { p ->
            val a = p.split(":")
            if (a.size != 3) return@mapNotNull null
            val r = a[0].toIntOrNull()
            val f = a[1].toIntOrNull()
            val t = a[2].toIntOrNull()
            if (r == null || f == null || t == null) return@mapNotNull null
            if (r !in Metro.lines.indices) return@mapNotNull null
            val last = Metro.lines[r].stations.lastIndex
            if (f !in 0..last || t !in 0..last) return@mapNotNull null
            Leg(r, f, t)
        }
    }

    fun plan(startName: String, endName: String): List<Leg>? {
        if (startName == endName) return null
        val routes = Metro.lines.size
        val offset = IntArray(routes)
        var total = 0
        for (r in 0 until routes) {
            offset[r] = total
            total += Metro.lines[r].stations.size
        }
        val routeOf = IntArray(total)
        val idxOf = IntArray(total)
        for (r in 0 until routes) {
            for (i in Metro.lines[r].stations.indices) {
                routeOf[offset[r] + i] = r
                idxOf[offset[r] + i] = i
            }
        }
        fun nameAt(id: Int) = Metro.lines[routeOf[id]].stations[idxOf[id]]

        val dist = DoubleArray(total) { Double.MAX_VALUE }
        val prev = IntArray(total) { -1 }
        val done = BooleanArray(total)
        for (id in 0 until total) if (nameAt(id) == startName) dist[id] = 0.0

        while (true) {
            var u = -1
            for (id in 0 until total) {
                if (!done[id] && dist[id] < Double.MAX_VALUE && (u == -1 || dist[id] < dist[u])) u = id
            }
            if (u == -1) break
            done[u] = true
            val r = routeOf[u]
            val i = idxOf[u]
            val du = dist[u]
            fun relax(v: Int, w: Double) {
                if (du + w < dist[v]) { dist[v] = du + w; prev[v] = u }
            }
            if (i > 0) relax(offset[r] + i - 1, 1.0)
            if (i < Metro.lines[r].stations.lastIndex) relax(offset[r] + i + 1, 1.0)
            val nm = nameAt(u)
            for (r2 in 0 until routes) {
                if (r2 == r) continue
                val j = Metro.lines[r2].stations.indexOf(nm)
                if (j >= 0) relax(offset[r2] + j, TRANSFER_PENALTY)
            }
        }

        var best = -1
        for (id in 0 until total) {
            if (nameAt(id) == endName && dist[id] < Double.MAX_VALUE && (best == -1 || dist[id] < dist[best])) best = id
        }
        if (best == -1) return null

        val path = ArrayList<Int>()
        var c = best
        while (c != -1) { path.add(c); c = prev[c] }
        path.reverse()

        val legs = ArrayList<Leg>()
        var curRoute = routeOf[path[0]]
        var fromIdx = idxOf[path[0]]
        var lastIdx = fromIdx
        for (k in 1 until path.size) {
            val id = path[k]
            if (routeOf[id] == curRoute) {
                lastIdx = idxOf[id]
            } else {
                legs.add(Leg(curRoute, fromIdx, lastIdx))
                curRoute = routeOf[id]
                fromIdx = idxOf[id]
                lastIdx = fromIdx
            }
        }
        legs.add(Leg(curRoute, fromIdx, lastIdx))
        return legs
    }
}