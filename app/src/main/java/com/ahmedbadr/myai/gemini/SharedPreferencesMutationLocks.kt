package com.ahmedbadr.myai.gemini

/**
 * Process-wide monitors for services whose instances can be recreated while
 * their SharedPreferences files remain shared.
 */
internal object SharedPreferencesMutationLocks {
    val smartApiPool: Any = Any()
    val modelUsageTracker: Any = Any()
}
