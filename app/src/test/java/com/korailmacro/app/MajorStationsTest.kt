package com.korailmacro.app

import com.korailmacro.app.korail.Stations
import org.junit.Assert.*
import org.junit.Test

class MajorStationsTest {
    @Test fun suseoIsOfferedAsQuickPick() {
        assertTrue("수서" in MainActivity.majorStations)
        assertTrue("수서" in Stations.NAMES)
    }

    @Test fun everyQuickPickIsASelectableStation() {
        assertEquals(emptyList<String>(), MainActivity.majorStations.filterNot { it in Stations.NAMES })
        assertEquals(MainActivity.majorStations.size, MainActivity.majorStations.toSet().size)
    }
}
