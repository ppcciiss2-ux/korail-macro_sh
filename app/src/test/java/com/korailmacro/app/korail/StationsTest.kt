package com.korailmacro.app.korail

import org.junit.Assert.*
import org.junit.Test
import java.text.Collator
import java.util.Locale

class StationsTest {
    private val integrated = listOf("수서", "동탄", "평택지제", "공주", "서대구")

    @Test fun integratedHighSpeedStationsAreSelectable() {
        for (name in integrated) assertTrue("$name missing", name in Stations.NAMES)
        val codes = Stations.STATIONS.associate { it.name to it.code }
        assertEquals("0551", codes["수서"])
        assertEquals("0552", codes["동탄"])
        assertEquals("0553", codes["평택지제"])
        assertEquals("0514", codes["공주"])
        assertEquals("0506", codes["서대구"])
    }

    @Test fun stationNamesAndCodesAreUnique() {
        val names = Stations.STATIONS.map { it.name }
        assertEquals(names.size, names.toSet().size)
        val codes = Stations.STATIONS.map { it.code }
        assertEquals(codes.size, codes.toSet().size)
    }

    @Test fun namesStayInKoreanOrder() {
        assertEquals(Stations.NAMES.sortedWith(Collator.getInstance(Locale.KOREAN)), Stations.NAMES)
        val names = Stations.NAMES
        assertTrue(names.indexOf("송정") < names.indexOf("수서"))
        assertTrue(names.indexOf("수서") < names.indexOf("수영"))
        assertTrue(names.indexOf("동익산") < names.indexOf("동탄"))
        assertTrue(names.indexOf("동탄") < names.indexOf("동해"))
        assertTrue(names.indexOf("평택") < names.indexOf("평택지제"))
    }

    @Test fun integratedStationsMatchNameAndChoseongSearch() {
        fun search(query: String) = Stations.NAMES.filter { Stations.matches(it, query) }
        assertTrue("수서" in search("수서"))
        assertTrue("동탄" in search("동탄"))
        assertEquals(listOf("평택", "평택지제"), search("평택"))
        assertTrue("수서" in search("ㅅㅅ"))
        assertTrue("동탄" in search("ㄷㅌ"))
        assertEquals(listOf("평택지제"), search("ㅍㅌㅈㅈ"))
        assertTrue("공주" in search("ㄱㅈ"))
        assertTrue("서대구" in search("ㅅㄷㄱ"))
        assertFalse("수서" in search("ㄷㅌ"))
    }

    @Test fun jumpTabsReachNewStations() {
        val names = Stations.NAMES
        for (name in integrated) {
            val initial = Stations.AVAILABLE_INITIALS.single { Stations.matches(name.take(1), it.toString()) }
            val first = Stations.firstIndexOf(initial)
            assertTrue("$initial not found", first >= 0)
            assertTrue(Stations.matches(names[first].take(1), initial.toString()))
            if (first > 0) assertFalse(Stations.matches(names[first - 1].take(1), initial.toString()))
            assertTrue(first <= names.indexOf(name))
        }
    }
}
