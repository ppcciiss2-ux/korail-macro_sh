package com.korailmacro.app.korail

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Mock ScheduleView replies only; no request leaves the JVM. */
class KorailSearchFailureTest {
    private var requests = 0

    private fun client(status: Int = 200, pages: List<String>): KorailApi = KorailApi(OkHttpClient.Builder()
        .addInterceptor { chain ->
            val body = pages[minOf(requests++, pages.lastIndex)]
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("mock")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build())

    private fun fail(code: String, text: String) =
        JSONObject().put("strResult", "FAIL").put("h_msg_cd", code).put("h_msg_txt", text).toString()

    /** A full page (10 trains) so searchTrain asks for the next one. */
    private fun fullPage(firstHour: Int, seat: String = "11") = JSONObject().put("strResult", "SUCC").put("trn_infos",
        JSONObject().put("trn_info", JSONArray((0 until 10).map { i ->
            JSONObject().put("h_trn_clsf_nm", "KTX").put("h_trn_no", "${100 + i}").put("h_dpt_dt", "20261227")
                .put("h_dpt_tm", "%02d%02d00".format(firstHour, i * 5)).put("h_gen_rsv_cd", seat).put("h_spe_rsv_cd", seat)
        }))).toString()

    private fun search(api: KorailApi) = api.searchTrain("서울", "서대전", "20261227", "090000", 1)

    private fun firstPageError(code: String, text: String): KorailException {
        requests = 0
        return assertThrows(KorailException::class.java) { search(client(pages = listOf(fail(code, text)))) }
    }

    @Test fun businessRejectionOnFirstPageStopsPollingWithReason() {
        for ((code, text) in listOf("WRG000000" to "직통 열차가 없습니다.", "P100" to "조회 결과가 없습니다.")) {
            val error = firstPageError(code, text)
            assertTrue(code, error.stopPolling)
            assertEquals("$text ($code)", error.message)
            assertEquals(code, error.code)
            assertFalse(KorailSession.isExpired(error))
            assertEquals("a stopped query is sent once", 1, requests)
        }
    }

    @Test fun bookingWindowRejectionWithoutCodeStopsPolling() {
        val error = firstPageError("", "예매 가능 기간이 아닙니다.")
        assertTrue(error.stopPolling)
        assertEquals("예매 가능 기간이 아닙니다.", error.message)
        assertNull(error.code)
    }

    @Test fun expiredSessionOnFirstPageStaysRetryable() {
        for ((code, text) in listOf("P058" to "로그인이 필요합니다.", "" to "로그아웃되었습니다. 다시 로그인하여 주십시오.")) {
            val error = firstPageError(code, text)
            assertFalse(text, error.stopPolling)
            assertTrue(text, KorailSession.isExpired(error))
        }
    }

    @Test fun transientOrReasonlessFailureStaysRetryable() {
        assertFalse(firstPageError("", "시스템 오류가 발생했습니다. 잠시 후 다시 시도하세요.").stopPolling)
        val blank = firstPageError("", "")
        assertFalse(blank.stopPolling)
        assertEquals("조회 실패", blank.message)
    }

    @Test fun soldOutFailureKeepsPolling() {
        for ((code, text) in listOf("ERR211161" to "매진되었습니다.", "IRT010110" to "", "" to "잔여석이 없습니다.")) {
            val error = firstPageError(code, text)
            assertFalse("$code/$text", error.stopPolling)
            assertFalse(KorailSession.isExpired(error))
        }
    }

    @Test fun unconfirmedCodeWithoutReasonTextKeepsPolling() {
        val error = firstPageError("XYZ999999", "")
        assertFalse(error.stopPolling)
        assertEquals("조회 실패 (XYZ999999)", error.message)
    }

    @Test fun transientFailureOnLaterPageIsReportedNotTreatedAsExhausted() {
        for (text in listOf("시스템 점검 중입니다.", "일시적인 장애입니다. 잠시 후 다시 시도하세요.")) {
            requests = 0
            val error = assertThrows(KorailException::class.java) {
                search(client(pages = listOf(fullPage(9), fail("", text))))
            }
            assertFalse(text, error.stopPolling)
            assertEquals(2, requests)
        }
    }

    @Test fun blockedServerAccessKeepsItsOwnStopClassification() {
        requests = 0
        val http403 = assertThrows(KorailException::class.java) { search(client(403, listOf("""{"strResult":"FAIL"}"""))) }
        assertTrue(http403.stopPolling)
        assertTrue(http403.message!!.contains("HTTP 403"))
        requests = 0
        val blocked = assertThrows(KorailException::class.java) { search(client(pages = listOf(fail("-2000", "차단")))) }
        assertTrue(blocked.stopPolling)
        assertTrue(blocked.message!!.startsWith("-2000"))
    }

    @Test fun serverErrorStaysRetryable() {
        requests = 0
        assertFalse(assertThrows(KorailException::class.java) { search(client(503, listOf("{}"))) }.stopPolling)
    }

    @Test fun exhaustedLaterPageKeepsEarlierTrains() {
        requests = 0
        val trains = search(client(pages = listOf(fullPage(9), fail("P100", "조회 결과가 없습니다."))))
        assertEquals(2, requests)
        assertEquals(10, trains.size)
        assertEquals("100", trains.first().trainNo)
    }

    @Test fun expiredSessionOnLaterPageIsStillReported() {
        requests = 0
        val error = assertThrows(KorailException::class.java) {
            search(client(pages = listOf(fullPage(9), fail("P058", "로그인이 필요합니다."))))
        }
        assertFalse(error.stopPolling)
        assertTrue(KorailSession.isExpired(error))
    }

    @Test fun soldOutTrainsAreANormalResult() {
        requests = 0
        val soldOut = JSONObject(fullPage(9, seat = "13")).apply {
            getJSONObject("trn_infos").put("trn_info", getJSONObject("trn_infos").getJSONArray("trn_info").getJSONObject(0))
        }.toString()
        val trains = search(client(pages = listOf(soldOut)))
        assertEquals(1, trains.size)
        assertFalse(trains.single().hasGeneralSeat)
        assertFalse(trains.single().hasSpecialSeat)
    }
}
