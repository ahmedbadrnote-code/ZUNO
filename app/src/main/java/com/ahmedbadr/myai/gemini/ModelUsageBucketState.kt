package com.ahmedbadr.myai.gemini

import java.util.Calendar
import java.util.TimeZone
import org.json.JSONObject

/**
 * Compact counters for one account/model pair.
 *
 * Daily totals are stored as aggregates. Rolling-minute totals use one bucket
 * per second, so storage and snapshot work stay bounded regardless of request
 * volume (at most 61 buckets per metric).
 */
internal data class ModelUsageBucketState(
    val dayKey: String,
    val requestsToday: Long,
    val tokensToday: Long,
    val requestCountsBySecond: Map<Long, Long>,
    val tokenCountsBySecond: Map<Long, Long>,
    val lastTokenAt: Long?
) {
    fun recordRequest(nowMillis: Long): ModelUsageBucketState {
        val currentDay = pacificDayKey(nowMillis)
        val sameDay = dayKey == currentDay
        val second = Math.floorDiv(nowMillis, 1_000L)
        return copy(
            dayKey = currentDay,
            requestsToday = (if (sameDay) requestsToday else 0L) + 1L,
            tokensToday = if (sameDay) tokensToday else 0L,
            requestCountsBySecond = prune(requestCountsBySecond + (second to ((requestCountsBySecond[second] ?: 0L) + 1L)), nowMillis),
            tokenCountsBySecond = prune(tokenCountsBySecond, nowMillis),
            lastTokenAt = lastTokenAt
        )
    }

    fun recordTokens(totalTokens: Long, nowMillis: Long): ModelUsageBucketState {
        require(totalTokens > 0L)
        val currentDay = pacificDayKey(nowMillis)
        val sameDay = dayKey == currentDay
        val second = Math.floorDiv(nowMillis, 1_000L)
        return copy(
            dayKey = currentDay,
            requestsToday = if (sameDay) requestsToday else 0L,
            tokensToday = (if (sameDay) tokensToday else 0L) + totalTokens,
            requestCountsBySecond = prune(requestCountsBySecond, nowMillis),
            tokenCountsBySecond = prune(tokenCountsBySecond + (second to ((tokenCountsBySecond[second] ?: 0L) + totalTokens)), nowMillis),
            lastTokenAt = nowMillis
        )
    }

    fun snapshot(nowMillis: Long): ModelUsageSnapshot {
        val currentDay = pacificDayKey(nowMillis)
        val fromSecond = Math.floorDiv(nowMillis - WINDOW_MILLIS, 1_000L)
        val throughSecond = Math.floorDiv(nowMillis, 1_000L)
        val requestsLastMinute = requestCountsBySecond.entries.sumOf { (second, count) ->
            if (second in fromSecond..throughSecond) count else 0L
        }
        val tokensLastMinute = tokenCountsBySecond.entries.sumOf { (second, count) ->
            if (second in fromSecond..throughSecond) count else 0L
        }
        val hasRecentTokenData = lastTokenAt?.let {
            it >= nowMillis - RETENTION_MILLIS && it <= nowMillis
        } ?: false
        return ModelUsageSnapshot(
            requestsLastMinute = requestsLastMinute.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            requestsToday = if (dayKey == currentDay) requestsToday.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else 0,
            tokensLastMinute = tokensLastMinute,
            tokensToday = if (dayKey == currentDay) tokensToday else 0L,
            hasTokenUsageData = hasRecentTokenData
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("version", STORAGE_VERSION)
        put("dayKey", dayKey)
        put("requestsToday", requestsToday)
        put("tokensToday", tokensToday)
        put("lastTokenAt", lastTokenAt ?: JSONObject.NULL)
        put("requestSeconds", countsToJson(requestCountsBySecond))
        put("tokenSeconds", countsToJson(tokenCountsBySecond))
    }

    companion object {
        private const val STORAGE_VERSION = 2
        private const val WINDOW_MILLIS = 60_000L
        private const val RETENTION_MILLIS = 48L * 60L * 60L * 1000L
        private val PACIFIC_ZONE: TimeZone = TimeZone.getTimeZone("America/Los_Angeles")

        fun empty(nowMillis: Long): ModelUsageBucketState = ModelUsageBucketState(
            dayKey = pacificDayKey(nowMillis),
            requestsToday = 0L,
            tokensToday = 0L,
            requestCountsBySecond = emptyMap(),
            tokenCountsBySecond = emptyMap(),
            lastTokenAt = null
        )

        fun fromJson(root: JSONObject, nowMillis: Long): ModelUsageBucketState {
            val lastTokenAt = if (root.isNull("lastTokenAt")) null else root.optLong("lastTokenAt")
            return ModelUsageBucketState(
                dayKey = root.optString("dayKey", pacificDayKey(nowMillis)),
                requestsToday = root.optLong("requestsToday").coerceAtLeast(0L),
                tokensToday = root.optLong("tokensToday").coerceAtLeast(0L),
                requestCountsBySecond = prune(countsFromJson(root.optJSONObject("requestSeconds")), nowMillis),
                tokenCountsBySecond = prune(countsFromJson(root.optJSONObject("tokenSeconds")), nowMillis),
                lastTokenAt = lastTokenAt
            )
        }

        fun fromLegacyJson(root: JSONObject, nowMillis: Long): ModelUsageBucketState {
            val currentDay = pacificDayKey(nowMillis)
            val requestBuckets = linkedMapOf<Long, Long>()
            val tokenBuckets = linkedMapOf<Long, Long>()
            var requestsToday = 0L
            var tokensToday = 0L
            var lastTokenAt: Long? = null
            val minuteAgo = nowMillis - WINDOW_MILLIS

            root.optJSONArray("requests")?.let { values ->
                for (index in 0 until values.length()) {
                    val at = values.optLong(index)
                    if (at <= 0L || at > nowMillis) continue
                    if (pacificDayKey(at) == currentDay) requestsToday++
                    if (at >= minuteAgo) {
                        val second = Math.floorDiv(at, 1_000L)
                        requestBuckets[second] = (requestBuckets[second] ?: 0L) + 1L
                    }
                }
            }
            root.optJSONArray("tokens")?.let { values ->
                for (index in 0 until values.length()) {
                    val item = values.optJSONObject(index) ?: continue
                    val at = item.optLong("at")
                    val count = item.optInt("count").coerceAtLeast(0).toLong()
                    if (at <= 0L || at > nowMillis || count <= 0L) continue
                    if (pacificDayKey(at) == currentDay) tokensToday += count
                    if (at >= minuteAgo) {
                        val second = Math.floorDiv(at, 1_000L)
                        tokenBuckets[second] = (tokenBuckets[second] ?: 0L) + count
                    }
                    if (lastTokenAt == null || at > lastTokenAt) lastTokenAt = at
                }
            }
            return ModelUsageBucketState(
                dayKey = currentDay,
                requestsToday = requestsToday,
                tokensToday = tokensToday,
                requestCountsBySecond = prune(requestBuckets, nowMillis),
                tokenCountsBySecond = prune(tokenBuckets, nowMillis),
                lastTokenAt = lastTokenAt
            )
        }

        private fun prune(values: Map<Long, Long>, nowMillis: Long): Map<Long, Long> {
            val oldest = Math.floorDiv(nowMillis - WINDOW_MILLIS, 1_000L)
            val newest = Math.floorDiv(nowMillis, 1_000L)
            return values.filter { (second, count) -> second in oldest..newest && count > 0L }
        }

        private fun countsToJson(values: Map<Long, Long>): JSONObject =
            JSONObject().apply { values.forEach { (second, count) -> put(second.toString(), count) } }

        private fun countsFromJson(values: JSONObject?): Map<Long, Long> {
            if (values == null) return emptyMap()
            return buildMap {
                val keys = values.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val second = key.toLongOrNull() ?: continue
                    val count = values.optLong(key).coerceAtLeast(0L)
                    if (count > 0L) put(second, count)
                }
            }
        }

        private fun pacificDayKey(timestamp: Long): String {
            val calendar = Calendar.getInstance(PACIFIC_ZONE).apply { timeInMillis = timestamp }
            return "${calendar.get(Calendar.YEAR)}-${calendar.get(Calendar.DAY_OF_YEAR)}"
        }
    }
}

