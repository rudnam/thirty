package com.rudnam.thirty.core.testing

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** A clock the test moves by hand, in [zone] (UTC unless said). */
class TestClock(private var now: Instant, private val zone: ZoneId = ZoneOffset.UTC) : Clock() {
    override fun instant(): Instant = now
    override fun getZone(): ZoneId = zone
    override fun withZone(zone: ZoneId): Clock = TestClock(now, zone)

    fun advance(minutes: Long = 0, seconds: Long = 0) {
        now = now.plusSeconds(minutes * 60 + seconds)
    }

    fun set(instant: Instant) {
        now = instant
    }
}
