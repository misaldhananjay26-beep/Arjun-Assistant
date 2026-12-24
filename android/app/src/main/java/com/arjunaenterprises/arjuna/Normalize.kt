package com.arjunaenterprises.arjuna

/**
 * Hindi recognition returns Devanagari ("यूट्यूब खोलो"), while the
 * command grammar is Roman Hinglish ("youtube kholo"). Without this
 * bridge every Hindi command silently failed to match. Dictionary
 * first for command words, then a generic Devanagari transliteration.
 */
object Normalize {

    private val dictionary = mapOf(
        "यूट्यूब" to "youtube", "गूगल" to "google", "व्हाट्सएप" to "whatsapp",
        "इंस्टाग्राम" to "instagram", "क्रोम" to "chrome",
        "खोलो" to "kholo", "खोल" to "khol", "चालू" to "chalu",
        "बंद" to "band", "करो" to "karo", "कर" to "kar", "दो" to "do",
        "बैटरी" to "battery", "कितनी" to "kitni", "कितना" to "kitna",
        "टॉर्च" to "torch", "फ्लैश" to "flash", "लाइट" to "light",
        "समय" to "samay", "टाइम" to "time", "बजे" to "baje",
        "टाइमर" to "timer", "अलार्म" to "alarm", "मिनट" to "minute",
        "सेकंड" to "second", "घंटा" to "ghanta", "कल" to "kal",
        "सर्च" to "search", "खोजो" to "khojo", "ढूंढो" to "dhundho",
        "गाना" to "gaana", "चलाओ" to "chalao", "रोको" to "roko",
        "आवाज़" to "awaaz", "आवाज" to "awaaz", "वॉल्यूम" to "volume",
        "कम" to "kam", "ज्यादा" to "zyada", "फुल" to "full",
        "स्क्रीन" to "screen", "पढ़ो" to "padho", "दिखाओ" to "dikhao",
        "नोट" to "note", "याद" to "yaad", "रखो" to "rakho",
        "सुनाओ" to "sunao", "मेरे" to "mere", "मेरा" to "mera",
        "कॉल" to "call", "फोन" to "phone", "मैसेज" to "message",
        "भेजो" to "bhejo", "पर" to "par", "को" to "ko",
        "होम" to "home", "पीछे" to "peechhe", "वापस" to "wapas",
        "कैमरा" to "camera", "फोटो" to "photo", "वीडियो" to "video",
        "ब्राइटनेस" to "brightness", "वाईफाई" to "wifi",
        "ब्लूटूथ" to "bluetooth", "सेटिंग" to "settings",
        "सेटिंग्स" to "settings", "ऐप" to "app", "खेलो" to "khelo",
        "गुणा" to "guna", "जोड़" to "jod", "घटा" to "ghata",
        "भाग" to "bhaag", "कितने" to "kitne", "दिन" to "din",
        "बचे" to "bache", "चुटकुला" to "chutkula", "सिक्का" to "sikka",
        "अर्जुन" to "arjun", "अर्जुना" to "arjuna", "हे" to "hey",
        "रुको" to "ruko", "जाओ" to "jao", "आओ" to "aao",
        "नया" to "naya", "टैब" to "tab", "इनकॉग्निटो" to "incognito",
        "प्राइवेट" to "private", "मैप" to "maps", "मैप्स" to "maps",
        "प्ले" to "play", "स्टोर" to "store", "स्पॉटिफाई" to "spotify",
        "न्यूज़" to "news", "खबर" to "khabar", "तकनीक" to "tech",
        "आज" to "aaj", "अभी" to "abhi", "जल्दी" to "jaldi",
        "नीचे" to "neeche", "ऊपर" to "upar", "दबाओ" to "dabao",
        "लिखो" to "likho", "पढ़ो" to "padho", "तारीख" to "date",
        "मदद" to "madad", "सब" to "sab", "चिपकाओ" to "paste",
        "एक" to "1", "दो" to "2", "तीन" to "3", "चार" to "4",
        "पांच" to "5", "पाँच" to "5", "छह" to "6", "सात" to "7",
        "आठ" to "8", "नौ" to "9", "दस" to "10"
    )

    private val consonants = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh",
        'ष' to "sh", 'स' to "s", 'ह' to "h", 'ळ' to "l"
    )
    private val vowels = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u",
        'ऊ' to "oo", 'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o",
        'औ' to "au"
    )
    private val matras = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo",
        'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        'ं' to "n", 'ँ' to "n", 'ः' to "h"
    )

    fun devanagariToRoman(text: String): String {
        if (text.none { it in '\u0900'..'\u097F' }) return text
        return text.split(" ").joinToString(" ") { word ->
            dictionary[word] ?: transliterate(word)
        }
    }

    private fun transliterate(word: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < word.length) {
            val c = word[i]
            when {
                consonants.containsKey(c) -> {
                    out.append(consonants[c])
                    val next = word.getOrNull(i + 1)
                    when {
                        next == '्' -> i++
                        next != null && matras.containsKey(next) -> {
                            out.append(matras[next]); i++
                        }
                        next == null -> Unit
                        else -> out.append("a")
                    }
                }
                vowels.containsKey(c) -> out.append(vowels[c])
                matras.containsKey(c) -> out.append(matras[c])
                c == '्' || c == '़' -> Unit
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }
}
