package com.ahmedbadr.myai.gemini

/** Returns only preference entries owned by the exact account ID. */
internal fun accountScopedPreferenceKeys(
    keys: Set<String>,
    keyPrefix: String,
    accountId: String
): Set<String> = keys.filterTo(mutableSetOf()) { it.startsWith("$keyPrefix${accountId}_") }

/** Resets the global pool cursor only when it points at the removed account. */
internal fun cursorAfterAccountRemoval(currentAccountId: String?, removedAccountId: String): String? =
    currentAccountId?.takeUnless { it == removedAccountId }
