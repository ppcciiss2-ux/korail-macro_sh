package com.korailmacro.app

import com.korailmacro.app.korail.Train
import com.korailmacro.app.korail.TrainType
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class ReservationOptionsTest {
    private val reopenTime = LocalDateTime.of(2026, 10, 26, 18, 20, 45)

    @Test fun expiredDateAndBothTimesBecomeCurrentMinute() {
        val saved = ReservationOptions(date = "20261021", start = "140000", end = "160000", onlySelected = true, trainKeys = setOf("old"))
        val updated = saved.refreshed(reopenTime)
        assertEquals("20261026", updated.date)
        assertEquals("182000", updated.start)
        assertEquals("182000", updated.end)
        assertFalse(updated.onlySelected)
        assertTrue(updated.trainKeys.isEmpty())
    }
    @Test fun todayClampsOnlyExpiredTime() {
        val updated = ReservationOptions(date = "20261026", start = "140000", end = "210000").refreshed(reopenTime)
        assertEquals("182000", updated.start)
        assertEquals("210000", updated.end)
    }
    @Test fun futureDateAndActiveRunAreUnchanged() {
        val future = ReservationOptions(date = "20261027", start = "140000", end = "160000")
        assertEquals(future, future.refreshed(reopenTime))
        val active = future.copy(date = "20261021")
        assertEquals(active, active.refreshed(reopenTime, running = true))
    }
    @Test fun midnightUpdatesDateAndPreservesFutureClockAndOpenEnd() {
        val updated = ReservationOptions(date = "20261025", start = "140000", end = "")
            .refreshed(LocalDateTime.of(2026, 10, 26, 0, 0))
        assertEquals("20261026", updated.date)
        assertEquals("140000", updated.start)
        assertEquals("", updated.end)
    }
    @Test fun sameMinuteRefreshDoesNotClearSelection() {
        val saved = ReservationOptions(date = "20261026", start = "182000", end = "182000", onlySelected = true, trainKeys = setOf("selected"))
        assertEquals(saved, saved.refreshed(reopenTime))
    }
    private val now = LocalDateTime.of(2026, 9, 7, 18, 0)
    private val options = ReservationOptions("서울", "부산", "20260908", "180000", "210000", types = setOf(TrainType.KTX))
    private fun train(time: String = "183000", name: String = "KTX", date: String = "20260908", no: String = "153") = Train(
        "100", name, "100", no, "서울", "0001", date, time, "부산", "0020", "211100", date,
        "1", "2", "1", "2", "11", "11", "예약 가능")

    @Test fun validFutureWindow() { assertNull(options.error(now)) }
    @Test fun malformedClockIsRejected() {
        assertNull(ReservationOptions.parseTime("240000"))
        assertNull(ReservationOptions.parseTime("186000"))
        assertNotNull(options.copy(start = "invalid").error(now))
    }
    @Test fun ongoingQueryCanUsePastStartWithoutChangingItsSnapshot() {
        assertNull(options.copy(date = "20260907", start = "170000").error(now, checkSelection = false, checkPast = false))
    }
    @Test fun sameStationsAreRejected() { assertNotNull(options.copy(arrival = "서울").error(now)) }
    @Test fun pastDepartureIsRejected() { assertNotNull(options.copy(date = "20260907", start = "175500").error(now)) }
    @Test fun sameMinuteIsAllowed() { assertNull(options.copy(date = "20260907").error(now.plusSeconds(30))) }
    @Test fun reversedWindowIsRejected() { assertNotNull(options.copy(end = "170000").error(now)) }
    @Test fun openEndedWindowIsAllowed() { assertNull(options.copy(end = "").error(now)) }
    @Test fun emptyTypesAreRejected() { assertNotNull(options.copy(types = emptySet()).error(now)) }
    @Test fun emptyExplicitSelectionCannotBook() {
        assertNotNull(options.copy(onlySelected = true).error(now))
        assertNull(options.copy(onlySelected = true).error(now, checkSelection = false))
    }
    @Test fun queryAndReservationShareWindowAndTypeFilters() {
        assertTrue(options.includes(train()))
        assertFalse(options.includes(train("213000")))
        assertFalse(options.includes(train("175500")))
        assertFalse(options.includes(train(name = "무궁화호")))
        assertFalse(options.includes(train(date = "20260909")))
        assertTrue(options.includes(train("210000")))
    }
    @Test fun specificTrainSelectionNeverFallsBackToAll() {
        val selected = options.copy(onlySelected = true, trainKeys = setOf(ReservationOptions.key(train())))
        assertTrue(selected.targets(train()))
        assertFalse(selected.targets(train(no = "157")))
        assertFalse(selected.copy(trainKeys = emptySet()).targets(train()))
        assertTrue(options.targets(train(no = "157")))
    }
    @Test fun passengerAndSeatEditsKeepSelectedTrains() {
        val selected = options.copy(onlySelected = true, trainKeys = setOf("a", "b"))
        assertEquals(selected.copy(adults = 2), options.copy(adults = 2).carrySelection(selected))
        assertEquals(setOf("a", "b"), selected.copy(seat = "2").carrySelection(selected).trainKeys)
    }
    @Test fun editsThatChangeTheTrainListDropKeysButNeverFallBackToAllTrains() {
        val selected = options.copy(onlySelected = true, trainKeys = setOf("a"))
        listOf(selected.copy(departure = "용산"), selected.copy(arrival = "대전"), selected.copy(date = "20260909"),
            selected.copy(start = "190000"), selected.copy(end = ""), selected.copy(types = setOf(TrainType.MUGUNGHWA))).forEach { edited ->
            val carried = edited.carrySelection(selected)
            assertTrue(carried.onlySelected)
            assertTrue(carried.trainKeys.isEmpty())
            assertNotNull(carried.error(now))
        }
    }
    @Test fun editsWithoutSelectionModeStayOnAllTrains() {
        val carried = options.copy(adults = 3, onlySelected = true, trainKeys = setOf("stale")).carrySelection(options)
        assertFalse(carried.onlySelected)
        assertTrue(carried.trainKeys.isEmpty())
    }
    @Test fun tappingTrainsSelectsThemAndClearingTheLastReturnsToAllTrains() {
        val one = options.toggleTrain("a")
        assertTrue(one.onlySelected)
        assertEquals(setOf("a"), one.trainKeys)
        assertEquals(setOf("a", "b"), one.toggleTrain("b").trainKeys)
        val none = one.toggleTrain("a")
        assertFalse(none.onlySelected)
        assertTrue(none.trainKeys.isEmpty())
        // After a condition change dropped the selection, one tap makes the run startable again.
        assertNull(options.copy(onlySelected = true).toggleTrain("a").error(now))
    }
    @Test fun selectionKeysIncludeDateAndDepartureTime() {
        assertNotEquals(ReservationOptions.key(train()), ReservationOptions.key(train(date = "20260909")))
        assertNotEquals(ReservationOptions.key(train()), ReservationOptions.key(train("190000")))
    }
    @Test fun durationAndClockDeadlineAreSeparateFromTravelWindow() {
        assertNull(options.deadline(now))
        assertEquals(now.plusMinutes(30), options.copy(stopAfterMinutes = 30).deadline(now))
        assertEquals(now.withHour(23), options.copy(stopAt = "230000").deadline(now))
    }
    @Test fun stopClockAlreadyPassedMeansTomorrowInsteadOfBlockingTheStart() {
        val passed = options.copy(stopAt = "170000")
        assertNull(passed.error(now))
        assertEquals(now.plusDays(1).withHour(17), passed.deadline(now))
        assertEquals("내일 17:00", passed.stopLabel(now))
        assertEquals("오늘 23:00", options.copy(stopAt = "230000").stopLabel(now))
        assertEquals("시작 30분 후", options.copy(stopAfterMinutes = 30).stopLabel(now))
        assertEquals("직접 중지할 때까지", options.stopLabel(now))
        assertEquals(ReservationOptions.Field.STOP, options.copy(stopAt = "bad").issue(now)?.field)
    }
    @Test fun issuesNameTheFieldTheyBelongTo() {
        assertEquals(ReservationOptions.Field.STATIONS, options.copy(arrival = "서울").issue(now)?.field)
        assertEquals(ReservationOptions.Field.TIME, options.copy(end = "170000").issue(now)?.field)
        assertEquals(ReservationOptions.Field.TYPES, options.copy(types = emptySet()).issue(now)?.field)
        assertEquals(ReservationOptions.Field.SELECTION, options.copy(onlySelected = true).issue(now)?.field)
        assertNull(options.copy(onlySelected = true).issue(now, checkSelection = false))
    }
    @Test fun briefNamesRouteWindowSeatAndTarget() {
        assertEquals("서울 → 부산 · 9월 8일 (화) 18:00~21:00 · 일반실 1명 · 전체 열차", options.brief())
        assertEquals("서울 → 부산 · 9월 8일 (화) 18:00~ · 특실 2명 · 선택 열차 1개",
            options.copy(end = "", seat = "2", adults = 2, onlySelected = true, trainKeys = setOf("a")).brief())
        assertEquals("출발역과 도착역을 선택하세요.", options.copy(departure = "").brief())
    }
    @Test fun optionsRoundTripPreservesSelectionAndStopCondition() {
        val value = options.copy(onlySelected = true, trainKeys = setOf("20260908:100:153:183000"), stopAfterMinutes = 30)
        assertEquals(value, ReservationOptions.fromJson(value.json()))
        assertNull(ReservationOptions.fromJson("bad input"))
    }
    // options: KTX only, 18:00–21:00 on 2026-09-08.
    @Test fun emptyServerResultMeansNoService() {
        assertEquals("선택한 날짜·시각 이후 운행하는 열차가 없습니다.", options.emptyReason(emptyList()))
    }
    @Test fun trainsOnlyOutsideTheWindowBlameTheTimeWindow() {
        assertEquals("선택한 시간대에 운행하는 열차가 없습니다.",
            options.emptyReason(listOf(train("170000"), train("213000", name = "무궁화호"))))
    }
    @Test fun otherTypesInsideTheWindowBlameTheTrainType() {
        assertEquals("선택한 열차 종류(KTX)에 해당하는 열차가 없습니다.",
            options.emptyReason(listOf(train("183000", name = "무궁화호"), train("200000", name = "ITX-새마을"))))
    }
    @Test fun typeAndWindowEachMatchSomewhereButNeverTogether() {
        // KTX only before the window, 무궁화호 inside it.
        assertEquals("선택한 열차 종류(KTX)·시간대에 운행하는 열차가 없습니다.",
            options.emptyReason(listOf(train("170000"), train("190000", name = "무궁화호"))))
        assertEquals("선택한 열차 종류(KTX, 무궁화호)·시간대에 운행하는 열차가 없습니다.",
            options.copy(types = setOf(TrainType.KTX, TrainType.MUGUNGHWA))
                .emptyReason(listOf(train("170000"), train("190000", name = "ITX-청춘"))))
    }
    @Test fun anyMatchingTrainHasNoEmptyReasonEvenWhenSoldOut() {
        val soldOut = Train("100", "KTX", "100", "153", "서울", "0001", "20260908", "210000", "부산", "0020", "233000",
            "20260908", "1", "2", "1", "2", "13", "13", "매진")
        assertNull(options.emptyReason(listOf(train("170000"), soldOut)))
        // Boundary departures (start and end minute) are inside the window.
        assertNull(options.emptyReason(listOf(train("180000"))))
    }
    @Test fun lostSelectionIsAReasonOnlyWhenChecked() {
        val selected = options.copy(onlySelected = true, trainKeys = setOf(ReservationOptions.key(train(no = "999"))))
        assertNull(selected.emptyReason(listOf(train())))
        assertEquals("선택한 열차가 조회 결과에 없습니다. 좌석 현황에서 열차를 다시 선택하세요.",
            selected.emptyReason(listOf(train()), checkSelection = true))
        assertNull(selected.emptyReason(listOf(train(no = "999")), checkSelection = true))
    }
    @Test fun intervalsIncludeRequestedOneAndThreeSeconds() {
        assertEquals(listOf(1, 3, 5, 10, 15, 30, 60), ReservationOptions.INTERVALS)
    }
}
