package com.example.poewidget

import android.content.Context

/** Refresh state indicator model. */
data class RefreshInfo(val refreshing: Boolean = false, val failed: Boolean = false)

/** Tracks refresh status separately from cached schedule data. */
object RefreshState {
    private const val PREFS = "poe_state"
    private const val TIMEOUT_MS = 45_000L

    private fun p(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Marks the start of a refresh operation. */
    fun begin(ctx: Context) {
        p(ctx).edit().putLong("started", System.currentTimeMillis()).apply()
    }

    /** Marks the completion of a refresh operation. */
    fun finish(ctx: Context, ok: Boolean) {
        p(ctx).edit()
            .putLong("started", 0L)
            .putBoolean("failed", !ok)
            .putLong("attempt", System.currentTimeMillis())
            .apply()
    }

    fun markAttempt(ctx: Context) {
        p(ctx).edit().putLong("attempt", System.currentTimeMillis()).apply()
    }

    fun lastAttempt(ctx: Context): Long = p(ctx).getLong("attempt", 0L)

    fun read(ctx: Context): RefreshInfo {
        val prefs = p(ctx)
        val started = prefs.getLong("started", 0L)
        val failed = prefs.getBoolean("failed", false)
        if (started == 0L) return RefreshInfo(refreshing = false, failed = failed)
        val expired = System.currentTimeMillis() - started > TIMEOUT_MS
        // Expire refresh state if no response received within timeout window
        return if (expired) RefreshInfo(refreshing = false, failed = true) else RefreshInfo(refreshing = true, failed = failed)
    }
}
