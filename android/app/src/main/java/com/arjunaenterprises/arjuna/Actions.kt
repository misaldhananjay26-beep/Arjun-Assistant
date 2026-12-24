package com.arjunaenterprises.arjuna

/** One step Arjuna can take on the phone. Used by every brain. */
data class AgentAction(
    val type: String,          // tap, tap_text, point_text, swipe, scroll_down,
                               // scroll_up, type, open_app, back, home, recents,
                               // notifications, read_screen, search, torch,
                               // wait, ask, done, stop
    val text: String = "",     // label / typed text / app name / question
    val x: Int = -1,           // 0..1000 normalised, for tap/swipe
    val y: Int = -1,
    val x2: Int = -1,
    val y2: Int = -1,
    val say: String = ""       // what Arjuna speaks while doing it
) {
    /** Actions that can spend money or destroy data need a human tap first. */
    fun isSensitive(): Boolean {
        val hay = (type + " " + text).lowercase()
        val words = listOf(
            "pay", "payment", "send money", "transfer", "purchase", "buy now",
            "place order", "confirm order", "checkout", "delete", "remove account",
            "uninstall", "format", "factory reset", "upi pin", "otp"
        )
        return words.any { hay.contains(it) }
    }
}
