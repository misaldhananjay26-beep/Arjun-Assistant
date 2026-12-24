package com.arjunaenterprises.arjuna

/**
 * Instant commands — no AI call, no screenshot, no waiting.
 *
 * "Open YouTube and search tech news" should never need a cloud model:
 * Android can open YouTube straight at the search results in under a
 * second. FastPath recognises these patterns (English + Hinglish) and
 * SessionService executes them immediately, whichever brain is selected.
 * The cloud brain is only for genuinely open-ended tasks.
 */
object FastPath {

    data class Plan(
        val kind: String,   // youtube_search, google_search, maps_search,
                            // playstore_search, spotify_search,
                            // instagram_search, app_search, open_app,
                            // incognito, new_tab, close_tab, next_tab,
                            // prev_tab, timer, alarm, volume, battery,
                            // time_now, calculator, note_add, note_list,
                            // note_clear, whatsapp_msg, dial
        val app: String = "",
        val query: String = ""
    )

    private fun clean(q: String): String = q.trim()
        .trim('"', '\'', '.', '!', '?')
        .removeSuffix(" karo").removeSuffix(" kar do").removeSuffix(" please")
        .trim()

    private fun isOpenWord(q: String): Boolean =
        q in listOf("kholo", "khol do", "open", "ughad", "ughda", "chalao", "app")

    /** Speech recognition mangles words; normalise the common ones. */
    private fun normalize(raw: String): String {
        var s = Normalize.devanagariToRoman(raw.trim()).lowercase()
            .removePrefix("arjuna ").removePrefix("hey arjuna ").trim()
        // "incognito" is heard as intogi / in cognito / into guitar...
        s = s.replace(Regex("""\binto guitar\b"""), "incognito")
            .replace(Regex("""\bintogi(to)?\b"""), "incognito")
            .replace(Regex("""\bin cognito\b"""), "incognito")
            .replace(Regex("""\bincog\b"""), "incognito")
            .replace(Regex("""\bprivate tab\b"""), "incognito tab")
            .replace(Regex("""\bgogle\b"""), "google")
            .replace(Regex("""\byou tube\b"""), "youtube")
            .replace(Regex("""\bwhats app\b"""), "whatsapp")
        return s
    }

    private fun knownSearch(app: String, query: String): Plan? {
        val q = clean(query)
        if (q.isEmpty() || isOpenWord(q)) return null
        return when (app.trim().lowercase()) {
            "youtube" -> Plan("youtube_search", query = q)
            "google", "chrome", "browser" -> Plan("google_search", query = q)
            "maps", "google maps" -> Plan("maps_search", query = q)
            "play store", "playstore" -> Plan("playstore_search", query = q)
            "spotify" -> Plan("spotify_search", query = q)
            "instagram" -> Plan("instagram_search", query = q)
            else -> Plan("app_search", app = clean(app), query = q)
        }
    }

    fun parse(raw: String): Plan? {
        val s = normalize(raw)
        if (s.isEmpty()) return null

        // --- Browser tabs / incognito (instant, no AI) ---
        if (s.contains("incognito")) return Plan("incognito")
        if (Regex(""".*\b(new|naya|ek aur) tab\b.*""").matches(s) ||
            s == "new tab") return Plan("new_tab")
        if (Regex(""".*\b(close|band) (this |ye |the )?tab\b.*""").matches(s) ||
            Regex(""".*tab (close|band).*""").matches(s)) {
            return Plan("close_tab")
        }
        if (Regex(""".*\b(next|agla|dusra) tab\b.*""").matches(s)) {
            return Plan("next_tab")
        }
        if (Regex(""".*\b(previous|prev|pichla|pehle wala) tab\b.*""").matches(s)) {
            return Plan("prev_tab")
        }

        // --- "go on/to Google and search X", "switch to YouTube, play X",
        //     "open WhatsApp and find Rahul" — any app, any search verb ---
        Regex(
            """(?:go (?:on|to)|open|launch|start|switch to|chalao|kholo)\s+""" +
            """(.+?)\s+(?:and|aur|,)?\s*""" +
            """(?:search|find|look for|play|dhoondo|search karo)\s+(?:for\s+)?(.+)"""
        ).matchEntire(s)?.let {
            knownSearch(it.groupValues[1], it.groupValues[2])?.let { p -> return p }
        }
        // "search X on Google/YouTube/..." for every known app
        Regex(
            """(?:search|find|look for|dhoondo)\s+(?:for\s+)?(.+?)\s+""" +
            """(?:on|in|par|pe)\s+(youtube|google|chrome|maps|google maps|""" +
            """play ?store|spotify|instagram)"""
        ).matchEntire(s)?.let {
            knownSearch(it.groupValues[2], it.groupValues[1])?.let { p -> return p }
        }
        // "switch to WhatsApp" / "go to settings" = just open it
        Regex("""(?:switch to|go to|go on)\s+(.+)""").matchEntire(s)?.let {
            val app = clean(it.groupValues[1])
                .removeSuffix(" app").trim()
            if (app.isNotEmpty() && app.split(" ").size <= 3) {
                return Plan("open_app", app = app)
            }
        }

        // --- V24 more commands ---
        if (s.contains("pomodoro") || s.contains("study timer") ||
            s.contains("padhai timer")) {
            val mins = Regex("""(\d+)\s*(minute|min)""").find(s)
                ?.groupValues?.get(1)?.toIntOrNull() ?: 25
            return Plan("timer", query = (mins * 60).toString())
        }
        if (s.contains("storage") || s.contains("space kitna") ||
            s.contains("memory kitni")) return Plan("storage")
        if (s.contains("focus mode") || s.contains("padhai mode")) {
            return Plan("focus_mode")
        }
        if (s.contains("weather") || s.contains("mausam")) {
            return Plan("google_search", query = "weather today")
        }
        if (s.contains("cricket") && (s.contains("score") ||
                s.contains("match"))) {
            return Plan("google_search", query = "cricket live score")
        }
        if (s.contains("news") || s.contains("khabar") ||
            s.contains("samachar")) {
            return Plan("google_search", query = "latest news india")
        }
        Regex("""(?:calendar|event).*(?:add|banao|lagao|create)\s+(.+)""")
            .matchEntire(s)?.let {
                return Plan("calendar_event", query = clean(it.groupValues[1]))
            }
        Regex("""(?:add|banao)\s+(.+)\s+(?:calendar|event)(?:\s+mein)?""")
            .matchEntire(s)?.let {
                return Plan("calendar_event", query = clean(it.groupValues[1]))
            }
        // Custom command teach: "yaad rakho jab main bolu X to Y karo"
        Regex("""yaad rakho jab (?:main )?bolu (.+?) to (.+)""")
            .matchEntire(s)?.let {
                return Plan(
                    "teach_custom",
                    app = clean(it.groupValues[1]),
                    query = clean(it.groupValues[2])
                )
            }

        // --- V25: 10 unique features ---
        if (s.contains("qr scan") || s.contains("qr code scan")) {
            return Plan("qr_scan")
        }
        if (s.contains("speed test") || s.contains("internet speed")) {
            return Plan("google_search", query = "internet speed test")
        }
        if (s.contains("train") && (s.contains("status") ||
                s.contains("kahan") || s.contains("running"))) {
            val num = Regex("""(\d{5})""").find(s)?.groupValues?.get(1)
            return Plan(
                "google_search",
                query = if (num != null) "train $num running status"
                else "train running status"
            )
        }
        Regex("""(?:translate|tarjuma)\s+(.+?)\s+(?:to|mein|in)\s+(hindi|english|marathi)""")
            .matchEntire(s)?.let {
                return Plan(
                    "google_search",
                    query = "translate ${it.groupValues[1]} to " +
                        it.groupValues[2]
                )
            }
        Regex("""(?:meaning of|matlab kya hai|meaning)\s+(.+)""")
            .matchEntire(s)?.let {
                return Plan(
                    "google_search",
                    query = "${clean(it.groupValues[1])} meaning"
                )
            }
        Regex("""(\d+(?:\.\d+)?)\s*(?:ka|of)\s*(\d+(?:\.\d+)?)\s*(?:percent|%)""")
            .matchEntire(s)?.let {
                val base = it.groupValues[1].toDouble()
                val pct = it.groupValues[2].toDouble()
                return Plan("say", query = "$base ka $pct percent = " +
                    (base * pct / 100).toString().removeSuffix(".0"))
            }
        Regex("""(\d+)\s*(?:din|days?)\s*(?:baad|after)\s*(?:date|tarikh)?""")
            .matchEntire(s)?.let {
                return Plan("days_after", query = it.groupValues[1])
            }
        if (s.contains("password banao") || s.contains("generate password") ||
            s.contains("strong password")) {
            return Plan("password_gen")
        }
        if (s.contains("screen time") || s.contains("phone kitna use")) {
            return Plan("screen_time")
        }
        if (s.contains("phone dhundo") || s.contains("find my phone") ||
            s.contains("phone kahan hai")) {
            return Plan("find_phone")
        }
        Regex("""emi\s*(\d+)\s*(?:lakh|lac)?\s*(\d+)?\s*(?:saal|year)?""")
            .matchEntire(s)?.let {
                return Plan("emi", query = it.groupValues[1],
                    app = it.groupValues[2])
            }

        // --- V26 unique daily-life features ---
        Regex("""(?:kharcha|expense)\s+(\d+)\s*(?:rs|rupees|rupaye)?\s*(.*)""")
            .matchEntire(s)?.let {
                return Plan("expense_add", query = it.groupValues[1],
                    app = clean(it.groupValues[2]))
            }
        if (s.contains("kharcha kitna") || s.contains("total kharcha") ||
            s.contains("expense total")) return Plan("expense_total")
        if (s.contains("habit") && (s.contains("done") ||
                s.contains("ho gaya") || s.contains("check"))) {
            return Plan("habit_check")
        }
        if (s.contains("breathing") || s.contains("saans exercise") ||
            s.contains("relax karo")) return Plan("breathing")
        Regex("""(\d+(?:\.\d+)?)\s*(?:par|mein|with)\s*(\d+(?:\.\d+)?)\s*(?:percent\s*)?gst""")
            .matchEntire(s)?.let {
                val amt = it.groupValues[1].toDouble()
                val rate = it.groupValues[2].toDouble()
                return Plan("say", query = "GST ke saath total: Rs " +
                    (amt * (1 + rate / 100)).toInt() +
                    " (GST Rs " + (amt * rate / 100).toInt() + ")")
            }
        Regex("""bmi\s*(\d+(?:\.\d+)?)\s*(?:kg)?\s*(\d+(?:\.\d+)?)\s*(?:cm|feet|ft)?""")
            .matchEntire(s)?.let {
                return Plan("bmi", query = it.groupValues[1],
                    app = it.groupValues[2])
            }
        Regex("""(\d+)\s*(?:rs|rupees)?\s*(\d+)\s*(?:logo|people|dosto|friends)\s*(?:mein|between)?\s*(?:split|baanto|divide)""")
            .matchEntire(s)?.let {
                val total = it.groupValues[1].toDouble()
                val people = it.groupValues[2].toDouble()
                return Plan("say", query = "Har ek ko Rs " +
                    (total / people).toInt() + " dene hain.")
            }
        Regex("""(?:mera janm|born in|birth year)\s*(\d{4})""")
            .matchEntire(s)?.let {
                val year = it.groupValues[1].toInt()
                val age = java.time.LocalDate.now().year - year
                return Plan("say", query = "Tumhari umar lagbhag $age saal hai.")
            }
        if (s.contains("clipboard padho") || s.contains("copy kiya padho") ||
            s.contains("read clipboard")) return Plan("read_clipboard")
        if (s.contains("revision topic") || s.contains("kya padhu") ||
            s.contains("study topic")) return Plan("study_topic")
        Regex("""(\d+)\s*(?:percent|%)\s*(?:discount|off)\s*(?:on|par)?\s*(\d+)""")
            .matchEntire(s)?.let {
                val pct = it.groupValues[1].toDouble()
                val price = it.groupValues[2].toDouble()
                return Plan("say", query = "Discount ke baad: Rs " +
                    (price * (1 - pct / 100)).toInt() +
                    " (bachat Rs " + (price * pct / 100).toInt() + ")")
            }

        // --- V27 student/founder useful ---
        Regex("""(?:task add|todo add|kaam add)\s+(.+)""")
            .matchEntire(s)?.let {
                return Plan("todo_add", query = clean(it.groupValues[1]))
            }
        if (s.contains("task list") || s.contains("mere task") ||
            s.contains("todo list") || s.contains("kaam kya hai")) {
            return Plan("todo_list")
        }
        if (s.contains("task done") || s.contains("kaam ho gaya")) {
            return Plan("todo_done")
        }
        if (s.contains("paani piya") || s.contains("water glass") ||
            s.contains("glass paani")) return Plan("water")
        if (s.contains("stopwatch start") || s.contains("stopwatch chalu")) {
            return Plan("stopwatch_start")
        }
        if (s.contains("stopwatch stop") || s.contains("stopwatch band") ||
            s.contains("kitna time hua")) return Plan("stopwatch_stop")
        if (s.contains("formula") && (s.contains("batao") ||
                s.contains("revision") || s.contains("sunao") ||
                s.contains("ek"))) return Plan("formula")
        if (s.contains("word of the day") || s.contains("naya shabd") ||
            s.contains("vocabulary")) return Plan("vocab")
        if (s.contains("motivation") || s.contains("quote sunao") ||
            s.contains("himmat")) return Plan("quote")
        Regex("""(\d+)\s*(?:dollar|usd)\s*(?:in|mein)?\s*(?:rupees|inr)?""")
            .matchEntire(s)?.let {
                return Plan("google_search",
                    query = "${it.groupValues[1]} USD to INR")
            }
        Regex("""table of (\d+)|(\d+) ka table|(\d+) ki table""")
            .matchEntire(s)?.let {
                val n = (it.groupValues[1] + it.groupValues[2] +
                    it.groupValues[3]).toIntOrNull() ?: 0
                if (n > 0) {
                    val table = (1..10).joinToString(", ") { i ->
                        "$n x $i = ${n * i}"
                    }
                    return Plan("say", query = table)
                }
            }

        Regex("""click (?:the )?(first|second|third|fourth|fifth|1st|2nd|3rd|pehla|dusra|teesra)""")
            .matchEntire(s)?.let {
                val n = when (it.groupValues[1]) {
                    "first", "1st", "pehla" -> 1
                    "second", "2nd", "dusra" -> 2
                    "third", "3rd", "teesra" -> 3
                    "fourth" -> 4
                    else -> 5
                }
                return Plan("click_nth", query = n.toString())
            }

        // --- 10 instant features (all local, free, unlimited) ---
        // Timer: "10 minute ka timer lagao" / "set timer 5 minutes"
        Regex(""".*?(\d+)\s*(minute|min|second|sec).*timer.*""")
            .matchEntire(s)?.let {
                val n = it.groupValues[1].toIntOrNull() ?: 0
                val secs = if (it.groupValues[2].startsWith("min")) n * 60 else n
                if (secs > 0) return Plan("timer", query = secs.toString())
            }
        Regex(""".*timer.*?(\d+)\s*(minute|min|second|sec).*""")
            .matchEntire(s)?.let {
                val n = it.groupValues[1].toIntOrNull() ?: 0
                val secs = if (it.groupValues[2].startsWith("min")) n * 60 else n
                if (secs > 0) return Plan("timer", query = secs.toString())
            }
        // Alarm: "kal 7 baje alarm lagao" / "alarm 7:30" / "7:30 ka alarm"
        if (s.contains("alarm")) {
            Regex("""(\d{1,2})(?::(\d{2}))?\s*(baje|am|pm)?""")
                .find(s.replace("alarm", " "))?.let { m ->
                    var h = m.groupValues[1].toIntOrNull() ?: -1
                    val min = m.groupValues[2].toIntOrNull() ?: 0
                    if (s.contains("pm") && h in 1..11) h += 12
                    if (s.contains("am") && h == 12) h = 0
                    if (h in 0..23) {
                        return Plan("alarm", query = "$h:$min")
                    }
                }
        }
        // Volume/brightness by percent FIRST (generic volume below
        // would otherwise swallow "volume 50 percent")
        Regex(".*?(volume|brightness).*?([0-9]{1,3}) *(percent|%).*")
            .matchEntire(s)?.let {
                val pct = it.groupValues[2].toIntOrNull() ?: -1
                if (pct in 0..100) {
                    return Plan(
                        if (it.groupValues[1] == "volume") {
                            "volume_pct"
                        } else "brightness_pct",
                        query = pct.toString()
                    )
                }
            }
        // Volume
        if (s.contains("volume") || s.contains("awaaz") ||
            s.contains("awaz")) {
            val action = when {
                s.contains("mute") || s.contains("band") -> "mute"
                s.contains("full") || s.contains("max") ||
                    s.contains("tez") -> "max"
                s.contains("kam") || s.contains("down") ||
                    s.contains("dhire") -> "down"
                else -> "up"
            }
            return Plan("volume", query = action)
        }
        // Battery / time
        if (s.contains("battery")) return Plan("battery")
        if (Regex(""".*\b(time|samay|baje hain|kitne baje)\b.*""").matches(s) &&
            !s.contains("alarm") && !s.contains("timer")) {
            return Plan("time_now")
        }
        // Calculator: "25 guna 4", "what is 25 * 4", "100 jod 50"
        Regex(""".*?(\d+(?:\.\d+)?)\s*(guna|times|x|\*|jod|plus|\+|minus|-|bhaag|divide|/)\s*(\d+(?:\.\d+)?).*""")
            .matchEntire(s)?.let {
                return Plan(
                    "calculator",
                    query = "${it.groupValues[1]} ${it.groupValues[2]} ${it.groupValues[3]}"
                )
            }
        // Notes
        Regex("""(?:note karo|note kar do|yaad rakho|note)\s*[:\-]?\s+(.+)""")
            .matchEntire(s)?.let {
                val note = clean(it.groupValues[1])
                if (note.isNotEmpty() && note != "list") {
                    return Plan("note_add", query = note)
                }
            }
        if (s.contains("notes sunao") || s.contains("mere notes") ||
            s.contains("notes batao") || s == "notes") {
            return Plan("note_list")
        }
        if (s.contains("notes delete") || s.contains("notes saaf")) {
            return Plan("note_clear")
        }
        // WhatsApp message: "whatsapp par Rahul ko message bhejo hello"
        Regex(
            """whatsapp\s+(?:par\s+)?(.+?)\s+ko\s+""" +
            """(?:message\s+)?(?:bhejo|bhej do|likho)\s+(.+)"""
        ).matchEntire(s)?.let {
            return Plan(
                "whatsapp_msg",
                app = clean(it.groupValues[1]),
                query = clean(it.groupValues[2])
            )
        }
        // Dial: "call 9876543210" / "9876543210 par call karo"
        Regex(""".*?(\+?\d[\d\s\-]{7,}\d).*""").matchEntire(s)?.let {
            if (s.contains("call") || s.contains("phone") ||
                s.contains("dial")) {
                return Plan(
                    "dial",
                    query = it.groupValues[1].filter { c ->
                        c.isDigit() || c == '+'
                    }
                )
            }
        }

        // --- 20 fast local features (v12) ---
        if (s in listOf("home", "home screen", "ghar jao", "home jao")) {
            return Plan("global", query = "home")
        }
        if (s in listOf("back", "peechhe jao", "wapas jao", "back karo")) {
            return Plan("global", query = "back")
        }
        if (s.contains("recent apps") || s.contains("recent app")) {
            return Plan("global", query = "recents")
        }
        if (s.contains("notification") &&
            (s.contains("kholo") || s.contains("dikhao") ||
                s.contains("open"))) {
            return Plan("global", query = "notifications")
        }
        if (s.contains("quick settings")) {
            return Plan("global", query = "quicksettings")
        }
        if (s.contains("lock") &&
            (s.contains("screen") || s.contains("phone"))) {
            return Plan("global", query = "lock")
        }
        if (s.contains("screenshot")) return Plan("screenshot")
        if (s.contains("camera") &&
            (s.contains("kholo") || s.contains("open") ||
                s.contains("chalu"))) {
            return Plan("camera")
        }
        if (s.contains("brightness")) {
            return Plan(
                "brightness",
                query = when {
                    s.contains("full") || s.contains("max") -> "max"
                    s.contains("kam") || s.contains("down") ||
                        s.contains("low") -> "down"
                    else -> "up"
                }
            )
        }
        if (s.contains("wifi") || s.contains("wi-fi")) {
            return Plan("settings", query = "wifi")
        }
        if (s.contains("bluetooth")) {
            return Plan("settings", query = "bluetooth")
        }
        if (s.contains("airplane") || s.contains("flight mode")) {
            return Plan("settings", query = "airplane")
        }
        if (s.contains("do not disturb") || s.contains("dnd")) {
            return Plan("dnd")
        }
        if (s in listOf("pause", "music pause", "gaana roko",
                "song pause", "play", "music play", "gaana chalao")) {
            return Plan(
                "media",
                query = if (s.contains("pause") || s.contains("roko")) {
                    "pause"
                } else "play"
            )
        }
        if (s.contains("next song") || s.contains("agla gaana")) {
            return Plan("media", query = "next")
        }
        if (s.contains("previous song") || s.contains("pichla gaana")) {
            return Plan("media", query = "previous")
        }
        if (s.contains("coin") || s.contains("sikka")) {
            return Plan("coin")
        }
        if (s.contains("dice") || s.contains("pasa")) {
            return Plan("dice")
        }
        Regex("""(\d+(?:\.\d+)?)\s*(km|kilometer|mile|kg|pound|celsius|fahrenheit).*""")
            .matchEntire(s)?.let {
                if (s.contains("convert") || s.contains("mein") ||
                    s.contains("kitna") || s.contains("to")) {
                    return Plan(
                        "convert",
                        app = it.groupValues[2],
                        query = it.groupValues[1]
                    )
                }
            }
        Regex("""(\d+(?:\.\d+)?)\s*(?:ka|ki)?\s*(square|varg|cube|root|sqrt).*""")
            .matchEntire(s)?.let {
                return Plan(
                    "power",
                    app = it.groupValues[2],
                    query = it.groupValues[1]
                )
            }
        if (s.contains("kitne din") || s.contains("days left") ||
            s.contains("din bache")) {
            return Plan("days_left")
        }
        if (s.contains("joke") || s.contains("chutkula")) {
            return Plan("joke")
        }
        if (s.contains("copy karo") || s.contains("copy kar do")) {
            return Plan("copy_last")
        }

        // Torch / flashlight (fast, no brain needed)
        if (s.contains("torch") || s.contains("flashlight") ||
            s.contains("flash light")) {
            val on = !(s.contains("off") || s.contains("band"))
            return Plan("torch", query = if (on) "on" else "off")
        }
        // Volume / brightness by percent: "volume 50 percent karo"
        Regex(".*?(volume|brightness).*?([0-9]{1,3}).*")
            .matchEntire(s)?.let {
                val pct = it.groupValues[2].toIntOrNull() ?: -1
                if (pct in 0..100) {
                    return Plan(
                        if (it.groupValues[1] == "volume") {
                            "volume_pct"
                        } else "brightness_pct",
                        query = pct.toString()
                    )
                }
            }
        // Reminder = timer with a note: "10 minute baad yaad dilao paani"
        Regex(".*?([0-9]+) *(minute|min|ghante|hour).*?(yaad dilao|remind).*")
            .matchEntire(s)?.let {
                val n = it.groupValues[1].toIntOrNull() ?: 0
                val secs = when (it.groupValues[2]) {
                    "ghante", "hour" -> n * 3600
                    else -> n * 60
                }
                if (secs > 0) return Plan("timer", query = secs.toString())
            }
        // Percent calculator: "200 ka 15 percent"
        Regex(".*?([0-9]+(?:[.][0-9]+)?) *(ka|ki|of) *([0-9]+(?:[.][0-9]+)?) *(percent|%).*")
            .matchEntire(s)?.let {
                return Plan(
                    "percent",
                    app = it.groupValues[1], query = it.groupValues[3]
                )
            }

        // Share text: "share karo hello dost"
        Regex("(?:share karo|share kar do|share) +(.+)")
            .matchEntire(s)?.let {
                return Plan("share_text", query = clean(it.groupValues[1]))
            }
        // SMS compose: "sms bhejo 9876543210 hello" (user presses send)
        Regex("sms (?:bhejo|bhej do|karo) +([0-9+ ]{10,15}) +(.+)")
            .matchEntire(s)?.let {
                return Plan(
                    "sms_msg",
                    app = it.groupValues[1].filter { c ->
                        c.isDigit() || c == '+'
                    },
                    query = clean(it.groupValues[2])
                )
            }
        if (s.contains("music band") || s.contains("gaana band") ||
            s.contains("song band")) {
            return Plan("media", query = "pause")
        }

        // --- YouTube ---
        Regex("""(?:open\s+)?youtube\s+(?:and\s+|aur\s+)?(?:search\s+(?:for\s+)?|par\s+)(.+)""")
            .matchEntire(s)?.let {
                val q = clean(it.groupValues[1].removeSuffix(" search karo")
                    .removeSuffix(" search"))
                if (q.isNotEmpty()) return Plan("youtube_search", query = q)
            }
        Regex("""search\s+(?:for\s+)?(.+?)\s+(?:on|par|pe)\s+youtube""")
            .matchEntire(s)?.let {
                return Plan("youtube_search", query = clean(it.groupValues[1]))
            }
        Regex("""youtube\s+par\s+(.+?)\s+search\s*(?:karo)?""")
            .matchEntire(s)?.let {
                return Plan("youtube_search", query = clean(it.groupValues[1]))
            }
        Regex("""(?:play|chalao|lagao)\s+(.+?)(?:\s+(?:on|par)\s+youtube)?""")
            .matchEntire(s)?.let {
                val q = clean(it.groupValues[1])
                if (q.isNotEmpty() && q.split(" ").size <= 8 &&
                    !q.startsWith("store")) {
                    return Plan("youtube_search", query = q)
                }
            }

        Regex("""youtube\s+(.+)""").matchEntire(s)?.let {
            val q = clean(it.groupValues[1])
            if (q.isNotEmpty() && !isOpenWord(q)) {
                return Plan("youtube_search", query = q)
            }
        }

        // --- Maps / directions ---
        Regex("""(?:directions?\s+to|route\s+to|rasta\s+(?:batao\s+)?(?:to\s+)?)(.+)""")
            .matchEntire(s)?.let {
                return Plan("maps_search", query = clean(it.groupValues[1]))
            }
        Regex("""(?:open\s+)?(?:google\s+)?maps\s+(?:and\s+|aur\s+)?(?:search\s+(?:for\s+)?)?(.+)""")
            .matchEntire(s)?.let {
                val q = clean(it.groupValues[1])
                if (q.isNotEmpty() && q != "maps" && !isOpenWord(q)) {
                    return Plan("maps_search", query = q)
                }
            }

        // --- Play Store ---
        Regex("""(?:open\s+)?play\s*store\s+(?:and\s+|aur\s+)?(?:search\s+(?:for\s+)?)?(.+)""")
            .matchEntire(s)?.let {
                val q = clean(it.groupValues[1])
                if (q.isNotEmpty() && !isOpenWord(q)) {
                    return Plan("playstore_search", query = q)
                }
            }

        // --- Spotify ---
        Regex("""(?:open\s+)?spotify\s+(?:and\s+|aur\s+)?(?:search\s+(?:for\s+)?|play\s+)?(.+)""")
            .matchEntire(s)?.let {
                val q = clean(it.groupValues[1])
                if (q.isNotEmpty() && q != "spotify" && !isOpenWord(q)) {
                    return Plan("spotify_search", query = q)
                }
            }

        // --- Instagram ---
        Regex("""(?:open\s+)?instagram\s+(?:and\s+|aur\s+)?search\s+(?:for\s+)?(.+)""")
            .matchEntire(s)?.let {
                return Plan("instagram_search", query = clean(it.groupValues[1]))
            }

        // --- Generic: open <app> and search <query> ---
        Regex("""open\s+(.+?)\s+(?:and|aur)\s+search\s+(?:for\s+)?(.+)""")
            .matchEntire(s)?.let {
                return Plan(
                    "app_search",
                    app = clean(it.groupValues[1]),
                    query = clean(it.groupValues[2])
                )
            }
        Regex("""(.+?)\s+(?:kholo|ughad)\s+(?:aur|and)\s+(.+?)\s+search\s*(?:karo)?""")
            .matchEntire(s)?.let {
                return Plan(
                    "app_search",
                    app = clean(it.groupValues[1]),
                    query = clean(it.groupValues[2])
                )
            }

        // --- Google / web search ---
        Regex("""(?:open\s+)?(?:google|chrome)\s+(?:and\s+|aur\s+)?(?:search\s+(?:for\s+)?)?(.+)""")
            .matchEntire(s)?.let {
                val q = clean(it.groupValues[1])
                if (q.isNotEmpty() && q != "google" && q != "chrome" && !isOpenWord(q)) {
                    return Plan("google_search", query = q)
                }
            }
        Regex("""(?:search|find|look for|dhoondo)\s+(?:for\s+)?(.+)""").matchEntire(s)?.let {
            return Plan("google_search", query = clean(it.groupValues[1]))
        }
        Regex("""(.+?)\s+search\s+karo""").matchEntire(s)?.let {
            val q = clean(it.groupValues[1])
            if (q.isNotEmpty()) return Plan("google_search", query = q)
        }

        return null
    }
}
