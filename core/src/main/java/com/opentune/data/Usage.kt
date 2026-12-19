package com.opentune.data

import android.content.Context

/**
 * Usage tracking stub (disabled; no analytics or network requests).
 */
object Usage {
    fun init(context: Context) { }

    fun active(now: Long = System.currentTimeMillis()) { }
    fun played(now: Long = System.currentTimeMillis()) { }

    fun consentChanged(enabled: Boolean) { }

    internal fun counted(): Boolean = true

    internal suspend fun flushPending() { }
}
