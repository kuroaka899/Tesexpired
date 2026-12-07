package com.jelan.gaspass

import java.time.LocalDateTime

/**
 * Jendela akses Gaspass berdasarkan waktu lokal perangkat.
 * Batas akhir bersifat eksklusif: tepat pukul 19.00 pada 12 Desember sudah expired.
 */
object AccessWindow {
    const val UPDATE_CHANNEL = "https://whatsapp.com/channel/0029VbEguFb59PwJ1Sk3Xf0b"

    // TEST sementara: expired pada 7 Desember 2026 pukul 23.20 WITA (waktu Makassar).
    private val startsAt = LocalDateTime.of(2026, 12, 7, 0, 0)
    private val expiresAt = LocalDateTime.of(2026, 12, 7, 23, 20)

    enum class State { NOT_STARTED, ACTIVE, EXPIRED }

    fun currentState(now: LocalDateTime = LocalDateTime.now()): State = when {
        now.isBefore(startsAt) -> State.NOT_STARTED
        !now.isBefore(expiresAt) -> State.EXPIRED
        else -> State.ACTIVE
    }
}
