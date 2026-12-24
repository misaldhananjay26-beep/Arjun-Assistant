package com.arjunaenterprises.arjuna

import android.content.Context

/**
 * V23 diagnostics: the exact last failure, visible in the app so
 * Misal can screenshot it instead of guessing. Persisted so it
 * survives the service being killed by the phone.
 */
object Diag {
    @Volatile var listenState = "band"
    @Volatile var lastError = "koi error nahi (abhi tak)"
    @Volatile var lastHeard = "—"
    @Volatile var lastCommand = "—"
    @Volatile var lastResult = "—"
    @Volatile var languageUsed = "—"
    @Volatile var restartCount = 0
    @Volatile var lastEventAt = 0L

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences("arjuna_diag", Context.MODE_PRIVATE)

    fun record(ctx: Context, key: String, value: String) {
        lastEventAt = System.currentTimeMillis()
        when (key) {
            "error" -> lastError = value
            "heard" -> lastHeard = value
            "command" -> lastCommand = value
            "result" -> lastResult = value
        }
        try {
            prefs(ctx).edit()
                .putString(key, value)
                .putLong("at", lastEventAt)
                .putInt("restarts", restartCount)
                .apply()
        } catch (e: Exception) { /* diag must never crash app */ }
    }

    fun load(ctx: Context) {
        try {
            val p = prefs(ctx)
            lastError = p.getString("error", lastError) ?: lastError
            lastHeard = p.getString("heard", lastHeard) ?: lastHeard
            lastCommand = p.getString("command", lastCommand) ?: lastCommand
            lastResult = p.getString("result", lastResult) ?: lastResult
            restartCount = p.getInt("restarts", restartCount)
            lastEventAt = p.getLong("at", lastEventAt)
        } catch (e: Exception) { /* ignore */ }
    }

    fun errorMeaning(code: Int): String = when (code) {
        1 -> "ERROR_NETWORK_TIMEOUT (internet slow/band)"
        2 -> "ERROR_NETWORK (internet nahi — recognizer ko net chahiye)"
        3 -> "ERROR_AUDIO (mic se awaaz nahi aayi / mic busy)"
        4 -> "ERROR_SERVER (Google server error)"
        5 -> "ERROR_CLIENT (recognizer busy/cancel — engine atak gaya)"
        6 -> "ERROR_SPEECH_TIMEOUT (kuch sunaai nahi diya)"
        7 -> "ERROR_NO_MATCH (awaaz aayi par samajh nahi aaya)"
        8 -> "ERROR_RECOGNIZER_BUSY (purana session abhi band nahi hua)"
        9 -> "ERROR_INSUFFICIENT_PERMISSIONS (mic permission band)"
        12 -> "ERROR_LANGUAGE_NOT_SUPPORTED (language pack nahi)"
        13 -> "ERROR_LANGUAGE_UNAVAILABLE (language download nahi)"
        else -> "ERROR code $code"
    }
}
