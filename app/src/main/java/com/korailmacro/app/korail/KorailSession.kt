package com.korailmacro.app.korail

import kotlin.coroutines.cancellation.CancellationException

/**
 * One definition of "the login session is gone" for the query screen, the polling service and
 * the API itself, so a business rejection (no direct train, outside the booking window) is never
 * mistaken for an expired session and answered with a pointless re-login.
 */
internal object KorailSession {
    // P058: "로그인이 필요합니다" in the published Korail mobile clients (e.g. korail2 NeedToLoginError).
    private val EXPIRED_CODES = setOf("P058")
    private val EXPIRED_WORDS = listOf("로그아웃", "다시 로그인", "로그인이 필요", "로그인 후")

    fun isExpired(message: String?, code: String? = null): Boolean =
        (code != null && code in EXPIRED_CODES) || (message != null && EXPIRED_WORDS.any { it in message })

    /** A terminal error (blocked client, unavailable route) is never retried through a re-login. */
    fun isExpired(error: Throwable): Boolean =
        !(error is KorailException && error.stopPolling) && isExpired(error.message, (error as? KorailException)?.code)

    /**
     * Runs [reused] on an existing session and only falls back to [fresh] (log in + search) when
     * that session is confirmed expired. Every other failure is the answer for this query and is
     * rethrown as-is; cancellation always propagates.
     */
    fun <T> withReusedSession(reused: (() -> T)?, fresh: () -> T): T {
        if (reused != null) {
            try {
                return reused()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isExpired(e)) throw e
            }
        }
        return fresh()
    }
}
