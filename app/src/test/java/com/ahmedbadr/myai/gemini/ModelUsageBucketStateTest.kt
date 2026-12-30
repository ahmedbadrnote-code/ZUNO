package com.ahmedbadr.myai.gemini

import java.util.Calendar
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelUsageBucketStateTest {
    @Test
    fun repeatedEventsInOneSecondShareBoundedBuckets() {
        val now = 1_800_000_000_000L
        var state = ModelUsageBucketState.empty(now)
        repeat(500) { state = state.recordRequest(now) }
        repeat(20) { state = state.recordTokens(25, now) }

        val snapshot = state.snapshot(now)
        assertEquals(500, snapshot.requestsToday)
        assertEquals(500, snapshot.requestsLastMinute)
        assertEquals(500L, snapshot.tokensToday)
        assertEquals(500L, snapshot.tokensLastMinute)
        assertEquals(1, state.requestCountsBySecond.size)
        assertEquals(1, state.tokenCountsBySecond.size)
    }

    @Test
    fun rollingBucketsExpireOutsideTheLastMinute() {
        val start = 1_800_000_000_000L
        val state = ModelUsageBucketState.empty(start)
            .recordRequest(start)
            .recordTokens(12, start)
            .recordRequest(start + 61_000L)
            .recordTokens(8, start + 61_000L)

        val snapshot = state.snapshot(start + 61_000L)
        assertEquals(1, snapshot.requestsLastMinute)
        assertEquals(8L, snapshot.tokensLastMinute)
        assertEquals(2, snapshot.requestsToday)
        assertEquals(20L, snapshot.tokensToday)
        assertEquals(1, state.requestCountsBySecond.size)
        assertEquals(1, state.tokenCountsBySecond.size)
    }

    @Test
    fun dailyTotalsResetAtPacificMidnightButRollingWindowDoesNot() {
        val zone = TimeZone.getTimeZone("America/Los_Angeles")
        val beforeMidnight = Calendar.getInstance(zone).apply {
            clear()
            set(2026, Calendar.JANUARY, 1, 23, 59, 59)
        }.timeInMillis
        val afterMidnight = beforeMidnight + 2_000L
        val state = ModelUsageBucketState.empty(beforeMidnight)
            .recordRequest(beforeMidnight)
            .recordTokens(40, beforeMidnight)
            .recordRequest(afterMidnight)

        val snapshot = state.snapshot(afterMidnight)
        assertEquals(1, snapshot.requestsToday)
        assertEquals(0L, snapshot.tokensToday)
        assertEquals(2, snapshot.requestsLastMinute)
        assertEquals(40L, snapshot.tokensLastMinute)
    }

    @Test
    fun migratesLegacyEventArraysIntoAggregates() {
        // Keep all legacy events on the same Pacific calendar day.
        val now = 1_800_000_600_000L
        val legacy = JSONObject()
            .put("requests", JSONArray().put(now - 5_000L).put(now - 2_000L).put(now - 90_000L))
            .put("tokens", JSONArray()
                .put(JSONObject().put("at", now - 3_000L).put("count", 11))
                .put(JSONObject().put("at", now - 100_000L).put("count", 7)))

        val migrated = ModelUsageBucketState.fromLegacyJson(legacy, now)
        val snapshot = migrated.snapshot(now)
        assertEquals(3, snapshot.requestsToday)
        assertEquals(2, snapshot.requestsLastMinute)
        assertEquals(18L, snapshot.tokensToday)
        assertEquals(11L, snapshot.tokensLastMinute)
        assertTrue(snapshot.hasTokenUsageData)
    }

    @Test
    fun jsonRoundTripPreservesAggregatesAndBuckets() {
        val now = 1_800_000_000_000L
        val state = ModelUsageBucketState.empty(now)
            .recordRequest(now)
            .recordTokens(123, now)

        val restored = ModelUsageBucketState.fromJson(state.toJson(), now)
        assertEquals(state, restored)
        assertEquals(state.snapshot(now), restored.snapshot(now))
    }

    @Test
    fun tokenDataExpiresFromAvailabilityAfterRetentionWindow() {
        val now = 1_800_000_000_000L
        val state = ModelUsageBucketState.empty(now).recordTokens(10, now)
        assertTrue(state.snapshot(now).hasTokenUsageData)
        assertFalse(state.snapshot(now + 48L * 60L * 60L * 1000L + 1L).hasTokenUsageData)
    }
}
