package com.korailmacro.app.korail

import com.korailmacro.app.ReservationOptions
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

/** Mocked transport only: 수서발 (KTX·SRT 통합) search and reservation forms. */
class IntegratedRouteTest {
    private fun fields(request: Request): Map<String, String> {
        val form = request.body as FormBody
        return (0 until form.size).associate { form.name(it) to form.value(it) }
    }

    private fun client(handler: (Request) -> String): KorailApi = KorailApi(OkHttpClient.Builder()
        .addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(handler(chain.request()).toResponseBody("application/json".toMediaType())).build()
        }.build())

    private fun trainJson(no: String, clsfCd: String, clsfNm: String, time: String, gen: String, spe: String,
                          arrName: String = "부산", arrCode: String = "0020") = """
        {"h_trn_no":"$no","h_trn_clsf_cd":"$clsfCd","h_trn_clsf_nm":"$clsfNm","h_trn_gp_cd":"100",
         "h_dpt_rs_stn_nm":"수서","h_dpt_rs_stn_cd":"0551","h_dpt_dt":"20261212","h_dpt_tm":"$time",
         "h_arv_rs_stn_nm":"$arrName","h_arv_rs_stn_cd":"$arrCode","h_arv_tm":"120000","h_run_dt":"20261212",
         "h_dpt_stn_cons_ordr":"000001","h_arv_stn_cons_ordr":"000012","h_dpt_stn_run_ordr":"000001","h_arv_stn_run_ordr":"000009",
         "h_gen_rsv_cd":"$gen","h_spe_rsv_cd":"$spe","h_rsv_psb_nm":"예약하기"}"""

    private val suseoBusan = """{"strResult":"SUCC","trn_infos":{"trn_info":[
        ${trainJson("301", "00", "KTX", "090000", "11", "13")},
        ${trainJson("303", "07", "KTX-산천", "091000", "13", "11")},
        ${trainJson("305", "0A", "KTX-산천", "092000", "11", "11")}]}}"""

    @Test fun newStationNamesAreSentAsSearchEndpoints() {
        for ((dep, arr) in listOf("수서" to "동탄", "평택지제" to "수서", "서울" to "공주", "서대구" to "서울")) {
            val sent = mutableListOf<Map<String, String>>()
            val api = client { request -> sent += fields(request); """{"strResult":"SUCC","trn_infos":{"trn_info":[]}}""" }
            api.searchTrain(dep, arr, "20261212", "090000", 1)
            val form = sent.single()
            assertEquals(dep, form["txtGoStart"])
            assertEquals(arr, form["txtGoEnd"])
            assertEquals("109", form["txtTrnGpCd"])
            assertEquals("N", form["srtCheckYn"])
        }
    }

    @Test fun suseoKtxTrainsParseAndPassKtxFilter() {
        val trains = client { suseoBusan }.searchTrain("수서", "부산", "20261212", "090000", 1)
        assertEquals(listOf("KTX", "KTX-산천", "KTX-산천"), trains.map { it.trainTypeName })
        assertEquals(listOf("00", "07", "0A"), trains.map { it.trainTypeCode })
        assertTrue(trains.all { it.trainGroup == "100" && it.depStationName == "수서" && it.depStationCode == "0551" })
        assertEquals(listOf(true, false, true), trains.map { it.hasGeneralSeat })
        assertEquals(listOf(false, true, true), trains.map { it.hasSpecialSeat })

        val ktxOnly = ReservationOptions(departure = "수서", arrival = "부산", date = "20261212", start = "090000",
            types = setOf(TrainType.KTX))
        assertTrue(trains.all { ktxOnly.includes(it) })
    }

    @Test fun singleSuseoTrainObjectParses() {
        val body = """{"strResult":"SUCC","trn_infos":{"trn_info":${trainJson("601", "07", "KTX-산천", "093000", "11", "13", "동탄", "0552")}}}"""
        val train = client { body }.searchTrain("수서", "동탄", "20261212", "090000", 1).single()
        assertEquals("동탄", train.arrStationName)
        assertEquals("0552", train.arrStationCode)
        assertTrue(train.hasGeneralSeat)
    }

    @Test fun srtNamedTrainIsNotMatchedByAnyTypeFilter() {
        val body = """{"strResult":"SUCC","trn_infos":{"trn_info":${trainJson("381", "17", "SRT", "094000", "11", "11")}}}"""
        val train = client { body }.searchTrain("수서", "부산", "20261212", "090000", 1).single()
        assertEquals("SRT", train.trainTypeName)
        val all = ReservationOptions(departure = "수서", arrival = "부산", date = "20261212", start = "090000")
        assertFalse(all.includes(train))
    }

    @Test fun reservationCarriesSuseoTrainFieldsFromResponse() {
        val train = client { suseoBusan }.searchTrain("수서", "부산", "20261212", "090000", 1)[1]
        var sent: Map<String, String>? = null
        val api = client { request -> sent = fields(request); """{"strResult":"SUCC","h_pnr_no":"TEST-PNR"}""" }
        assertEquals("TEST-PNR", api.reserve(train, 2, KorailApi.SEAT_SPECIAL))
        val form = sent!!
        assertEquals("303", form["txtTrnNo1"])
        assertEquals("07", form["txtTrnClsfCd1"])
        assertEquals("100", form["txtTrnGpCd1"])
        assertEquals("0551", form["txtDptRsStnCd1"])
        assertEquals("0020", form["txtArvRsStnCd1"])
        assertEquals("000001", form["txtDptStnConsOrdr1"])
        assertEquals("000012", form["txtArvStnConsOrdr1"])
        assertEquals("000001", form["txtDptStnRunOrdr1"])
        assertEquals("000009", form["txtArvStnRunOrdr1"])
        assertEquals("20261212", form["txtRunDt1"])
        assertEquals("20261212", form["txtDptDt1"])
        assertEquals("091000", form["txtDptTm1"])
        assertEquals("120000", form["arvTm_1"])
        assertEquals("2", form["txtTotPsgCnt"])
        assertEquals("2", form["txtPsrmClCd1"])
    }
}
