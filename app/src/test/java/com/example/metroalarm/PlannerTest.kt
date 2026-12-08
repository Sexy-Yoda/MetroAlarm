package com.example.metroalarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlannerTest {

    @Test
    fun sameStation_returnsNull() {
        assertNull(Planner.plan("Helwan", "Helwan"))
    }

    @Test
    fun unknownStation_returnsNull() {
        assertNull(Planner.plan("Nowhere", "Helwan"))
    }

    @Test
    fun sameLine_isOneLeg() {
        val legs = Planner.plan("Helwan", "New El Marg")
        assertNotNull(legs)
        assertEquals(1, legs!!.size)
        val st = Metro.lines[legs[0].route].stations
        assertEquals(0, legs[0].route)
        assertEquals("Helwan", st[legs[0].from])
        assertEquals("New El Marg", st[legs[0].to])
    }

    @Test
    fun crossLine_changesAtASharedStation() {
        val legs = Planner.plan("Helwan", "Shubra El Kheima")
        assertNotNull(legs)
        assertEquals(2, legs!!.size)
        assertEquals(0, legs[0].route)
        assertEquals(1, legs[1].route)
        val exitFirst = Metro.lines[legs[0].route].stations[legs[0].to]
        val enterSecond = Metro.lines[legs[1].route].stations[legs[1].from]
        assertEquals(exitFirst, enterSecond)
    }

    @Test
    fun encodeThenDecode_roundTrips() {
        val legs = listOf(Leg(0, 34, 13), Leg(1, 7, 0))
        assertEquals(legs, Planner.decode(Planner.encode(legs)))
    }

    @Test
    fun decode_dropsMalformedLegs() {
        // bad line, non-numeric index, index out of range, then one valid leg
        val decoded = Planner.decode("9:0:1;0:x:2;0:0:999;1:0:3")
        assertEquals(listOf(Leg(1, 0, 3)), decoded)
    }

    @Test
    fun decode_blankIsEmpty() {
        assertEquals(emptyList<Leg>(), Planner.decode(""))
    }
}
