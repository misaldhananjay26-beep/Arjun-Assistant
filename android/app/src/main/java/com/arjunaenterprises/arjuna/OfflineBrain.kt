package com.arjunaenterprises.arjuna

/**
 * The free-forever brain: no account, no API key, no server.
 * Understands direct commands in English, Hinglish and Marathi (Roman and
 * Devanagari). It drives the phone through the Accessibility tree, so
 * "tap Settings" works by finding the real button on screen.
 *
 * For open-ended tasks ("find the cheapest train and book the window seat")
 * the user can switch to a free cloud brain in settings — this offline
 * brain honestly says so instead of pretending.
 */
object OfflineBrain {

    /**
     * @param allowBareApp when true, a bare app name ("WhatsApp") opens it.
     * In cloud mode this is false, so a question like "what is physics"
     * still reaches the cloud brain instead of being treated as an app.
     */
    fun parse(raw: String, allowBareApp: Boolean = true): AgentAction {
        val input = Normalize.devanagariToRoman(raw.trim())
        val s = input.lowercase()
            .removePrefix("arjuna ").removePrefix("hey arjuna ")
            .removePrefix("अर्जुन ").trim()

        if (s.isEmpty()) return AgentAction("ask", say = "Boliye, main sun raha hoon.")

        // Stop / end session
        if (s in listOf("stop", "band karo", "band kar", "ruk jao", "thamb",
                "बंद करो", "थांब", "session band karo", "bye", "goodbye")) {
            return AgentAction("stop", say = "Theek hai, session band kar raha hoon.")
        }

        // Navigation
        if (s in listOf("back", "peeche", "piche jao", "mage ja", "मागे जा", "वापस")) {
            return AgentAction("back", say = "Back.")
        }
        if (s in listOf("home", "home jao", "ghar jao", "home screen")) {
            return AgentAction("home", say = "Home screen.")
        }
        if (s in listOf("recents", "recent apps", "recent")) {
            return AgentAction("recents", say = "Recent apps.")
        }
        if (s.contains("notification")) {
            return AgentAction("notifications", say = "Notifications khol raha hoon.")
        }

        // Scroll
        if (s.contains("scroll down") || s.contains("neeche scroll") ||
            s.contains("niche scroll") || s.contains("khali scroll") ||
            s == "scroll" || s.contains("नीचे")) {
            return AgentAction("scroll_down", say = "Neeche scroll kiya.")
        }
        if (s.contains("scroll up") || s.contains("upar scroll") ||
            s.contains("var scroll") || s.contains("ऊपर")) {
            return AgentAction("scroll_up", say = "Upar scroll kiya.")
        }

        // Scroll sideways / swipe directions
        if (s.contains("scroll left") || s.contains("left scroll") ||
            s.contains("swipe left")) {
            return AgentAction("scroll_left", say = "Left scroll kiya.")
        }
        if (s.contains("scroll right") || s.contains("right scroll") ||
            s.contains("swipe right")) {
            return AgentAction("scroll_right", say = "Right scroll kiya.")
        }
        if (s.contains("swipe up")) {
            return AgentAction("scroll_down", say = "Swipe up kiya.")
        }
        if (s.contains("swipe down")) {
            return AgentAction("scroll_up", say = "Swipe down kiya.")
        }

        // Edit actions
        if (s.contains("select all") || s.contains("sab select")) {
            return AgentAction("edit", text = "select_all",
                say = "Sab select kar diya.")
        }
        if (s in listOf("copy", "copy karo", "copy kar do")) {
            return AgentAction("edit", text = "copy", say = "Copy kar diya.")
        }
        if (s in listOf("paste", "paste karo", "paste kar do",
                "chipka do")) {
            return AgentAction("edit", text = "paste",
                say = "Paste kar diya.")
        }
        if (s in listOf("cut", "cut karo")) {
            return AgentAction("edit", text = "cut", say = "Cut kar diya.")
        }
        if (s.contains("sab delete") || s.contains("clear text") ||
            s.contains("text saaf")) {
            return AgentAction("delete_text", text = "all",
                say = "Text saaf kar diya.")
        }
        if (s in listOf("delete", "delete karo", "backspace",
                "ek word delete karo", "last word delete karo")) {
            return AgentAction("delete_text", text = "word",
                say = "Delete kar diya.")
        }
        if (s in listOf("enter", "enter dabao", "search dabao",
                "ok dabao")) {
            return AgentAction("enter", say = "Enter dabaa diya.")
        }

        // Long press / double tap by label
        for (prefix in listOf("long press ", "long-press ",
                "der tak dabao ", "dabaa kar rakho ")) {
            if (s.startsWith(prefix)) {
                val target = cleanTarget(input.substring(prefix.length))
                if (target.isNotEmpty()) {
                    return AgentAction("long_press_text", text = target)
                }
            }
        }
        if (s in listOf("long press", "yahan long press karo")) {
            return AgentAction("long_press_text", text = "that")
        }
        for (prefix in listOf("double tap ", "double click ",
                "do baar dabao ")) {
            if (s.startsWith(prefix)) {
                val target = cleanTarget(input.substring(prefix.length))
                if (target.isNotEmpty()) {
                    return AgentAction("double_tap_text", text = target)
                }
            }
        }

        // Date / day / help
        if (s.contains("aaj ki date") || s.contains("date batao") ||
            s.contains("what is the date") || s.contains("aaj ka din") ||
            s.contains("kaunsa din hai")) {
            return AgentAction("date_now")
        }
        if (s in listOf("help", "madad", "commands batao",
                "kya kya kar sakte ho", "what can you do")) {
            return AgentAction("help")
        }
        if (s.contains("notifications padho") ||
            s.contains("notification padho") ||
            s.contains("notifications sunao")) {
            return AgentAction("read_notifications")
        }

        // Read screen
        if (s.contains("read screen") || s.contains("screen padho") ||
            s.contains("screen par kya") || s.contains("kya hai screen") ||
            s.contains("screen var kay") || s.contains("वाचा") ||
            s.contains("padh kar sunao")) {
            return AgentAction("read_screen")
        }

        // Torch
        if (s.contains("torch") || s.contains("flashlight") || s.contains("टॉर्च")) {
            val on = !(s.contains("off") || s.contains("band"))
            return AgentAction("torch", text = if (on) "on" else "off",
                say = if (on) "Torch on." else "Torch off.")
        }

        // Type: "type hello" / "likho hello" / "write hello"
        for (prefix in listOf("type ", "likho ", "likh do ", "write ", "लिहा ", "लिखो ")) {
            if (s.startsWith(prefix)) {
                val text = input.substring(prefix.length).trim()
                if (text.isNotEmpty()) {
                    return AgentAction("type", text = text, say = "Likh diya.")
                }
            }
        }

        // Point at something without tapping: "point at Settings" / "dikhao ..."
        for (prefix in listOf("point at ", "point ", "show me ", "dikhao ",
                "dakhva ", "दाखवा ", "where is ")) {
            if (s.startsWith(prefix)) {
                val target = cleanTarget(input.substring(prefix.length))
                if (target.isNotEmpty()) return AgentAction("point_text", text = target)
            }
        }

        // Tap by visible text: "tap Settings" / "Settings dabao" / "click OK"
        for (prefix in listOf("tap on ", "tap ", "click on ", "click ",
                "press ", "dabao ", "दबाओ ")) {
            if (s.startsWith(prefix)) {
                val target = cleanTarget(input.substring(prefix.length))
                if (target.isNotEmpty()) return AgentAction("tap_text", text = target)
            }
        }
        for (suffix in listOf(" dabao", " dabaa do", " press karo", " click karo",
                " var tap kar", " दाबा")) {
            if (s.endsWith(suffix)) {
                val target = cleanTarget(input.dropLast(suffix.length))
                if (target.isNotEmpty()) return AgentAction("tap_text", text = target)
            }
        }

        // Open app: "open WhatsApp" / "WhatsApp kholo" / "WhatsApp ughad"
        for (prefix in listOf("open ", "launch ", "start ", "khol do ", "उघडा ")) {
            if (s.startsWith(prefix)) {
                val app = cleanTarget(input.substring(prefix.length))
                    .removeSuffix(" app").trim()
                if (app.isNotEmpty()) return AgentAction("open_app", text = app)
            }
        }
        for (suffix in listOf(" kholo", " khol do", " ughad", " ughda",
                " open karo", " चालू कर", " खोलो")) {
            if (s.endsWith(suffix)) {
                val app = cleanTarget(input.dropLast(suffix.length))
                    .removeSuffix(" app").trim()
                if (app.isNotEmpty()) return AgentAction("open_app", text = app)
            }
        }

        // Web search: "search ..." / "google ..."
        for (prefix in listOf("search for ", "search ", "google karo ", "google ")) {
            if (s.startsWith(prefix)) {
                val q = input.substring(prefix.length).trim()
                if (q.isNotEmpty()) return AgentAction("search", text = q)
            }
        }

        // A bare app name ("WhatsApp") — try opening it; the executor
        // reports honestly if no such app is installed.
        if (allowBareApp && s.split(" ").size <= 3 && s.none { it.isDigit() }) {
            return AgentAction("open_app", text = cleanTarget(input))
        }

        return AgentAction(
            "ask",
            say = "Ye kaam offline mode mein nahi hoga. Settings mein free " +
                "cloud brain on karo, phir main screen dekh kar ye kar dunga. " +
                "Offline mein bolo: open app, tap button, scroll, type, " +
                "screen padho."
        )
    }

    private fun cleanTarget(t: String): String = t.trim()
        .trim('"', '\'', '.', '!', '?')
        .removePrefix("the ").removePrefix("on ")
        .trim()
}
