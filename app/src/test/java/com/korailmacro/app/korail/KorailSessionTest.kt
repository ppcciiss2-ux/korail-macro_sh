package com.korailmacro.app.korail

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CancellationException

class KorailSessionTest {
    @Test fun expiredSessionIsRecognisedByCodeOrWording() {
        assertTrue(KorailSession.isExpired("로그아웃되었습니다. 다시 로그인하여 주십시오."))
        assertTrue(KorailSession.isExpired("로그인이 필요합니다."))
        assertTrue(KorailSession.isExpired(null, "P058"))
        assertTrue(KorailSession.isExpired(KorailException("세션 없음", code = "P058")))
        assertFalse(KorailSession.isExpired("직통 열차가 없습니다."))
        assertFalse(KorailSession.isExpired(null, null))
        assertFalse(KorailSession.isExpired(IOException("timeout")))
        // A terminal error is never answered with a re-login, whatever it says.
        assertFalse(KorailSession.isExpired(KorailException("로그아웃", stopPolling = true)))
    }

    private var logins = 0
    private var searches = 0
    private fun fresh(): String { logins++; searches++; return "fresh" }
    private fun failing(error: Exception): () -> String = { searches++; throw error }

    @Test fun reusedSessionAnswersWithoutLogin() {
        assertEquals("reused", KorailSession.withReusedSession({ searches++; "reused" }, ::fresh))
        assertEquals(0, logins)
        assertEquals(1, searches)
    }

    @Test fun noSessionLogsInOnce() {
        assertEquals("fresh", KorailSession.withReusedSession(null, ::fresh))
        assertEquals(1, logins)
    }

    @Test fun expiredSessionLogsInAndSearchesAgainOnce() {
        assertEquals("fresh", KorailSession.withReusedSession(failing(KorailException("로그아웃되었습니다.")), ::fresh))
        assertEquals(1, logins)
        assertEquals(2, searches)
    }

    @Test fun unavailableRouteFailsWithoutLogin() {
        val error = KorailException("직통 열차가 없습니다. (WRG000000)", stopPolling = true, code = "WRG000000")
        assertSame(error, assertThrows(KorailException::class.java) { KorailSession.withReusedSession(failing(error), ::fresh) })
        assertEquals(0, logins)
    }

    @Test fun networkAndServerErrorsFailWithoutLogin() {
        for (error in listOf(IOException("timeout"), KorailException("서버 연결 오류 (HTTP 503)"), KorailException("서버 연결 오류 (HTTP 403)", stopPolling = true))) {
            assertSame(error, assertThrows(Exception::class.java) { KorailSession.withReusedSession(failing(error), ::fresh) })
        }
        assertEquals(0, logins)
    }

    @Test fun cancellationPropagatesWithoutLogin() {
        assertThrows(CancellationException::class.java) { KorailSession.withReusedSession(failing(CancellationException("left screen")), ::fresh) }
        assertEquals(0, logins)
    }
}
