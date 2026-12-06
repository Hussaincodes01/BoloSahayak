package com.bolosahayak.app.core.nlu

import com.bolosahayak.app.data.model.Topic

/**
 * Offline rule NLU (Kotlin port of the prototype's `nlu.js`). Runs on every turn in all engines:
 * as the offline brain, as a second check on numbers and as the OTP / card guard.
 */
object RuleNlu {

    // ---------- Routing ----------

    private val fraudWords = listOf(
        "paise", "paisa", "rupaye", "rupay", "rupees", "kat gaye", "kat gaya", "katt", "upi", "fraud", "scam", "thagi", "thag",
        "kyc", "bank", "phonepe", "phone pe", "gpay", "google pay", "paytm", "debit", "loan", "lottery", "job", "link", "refund",
        "पैसे", "ठग", "धोखा",
    )
    private val cropWords = listOf(
        "fasal", "crop", "kheti", "khet", "wheat", "gehu", "gehun", "dhan", "paddy", "rice", "sarson", "ola", "ole", "hail",
        "barish", "baarish", "rain", "flood", "baadh", "insurance", "bima", "pmfby", "kisan", "sukha", "drought", "toofan",
        "फसल", "खेत", "ओले",
    )
    private val railWords = listOf(
        "train", "rail", "coach", "dabba", "dibba", "seat", "berth", "pnr", "tte", "station", "pantry", "toilet", "bedroll",
        "reservation", "platform", "ट्रेन", "डिब्बा",
    )

    /**
     * Latin keywords must start a word ("rain" is not in "train", "aag" is not in "aage"). Hindi keywords
     * match as substrings because Devanagari vowel signs break regex word boundaries.
     */
    private fun hasWord(text: String, word: String): Boolean =
        if (word.any { it.code > 127 }) word in text
        else Regex("(?<![a-z])" + Regex.escape(word.trim())).containsMatchIn(text)

    fun route(utterance: String): Topic {
        val t = " ${utterance.lowercase()} "
        // A "railway refund" call asking for money is a scam, not a rail complaint.
        if (("refund" in t || "kyc" in t || "otp" in t) && ("call" in t || "link" in t || "message" in t)) return Topic.Fraud
        val scores = mapOf(
            Topic.Fraud to fraudWords.count { hasWord(t, it) },
            Topic.Crop to cropWords.count { hasWord(t, it) },
            Topic.Rail to railWords.count { hasWord(t, it) },
        )
        val best = scores.maxBy { it.value }
        return if (best.value == 0) Topic.General else best.key
    }

    // ---------- Safety guard ----------

    private val secretWord = Regex("(?i)(\\botp\\b|o\\.t\\.p|\\bpin\\b|\\bcvv\\b|password|\\bmpin\\b|ओटीपी|पिन)")
    private val digitRun = Regex("\\d(?:[ -]?\\d){3,}")
    private val cardNumber = Regex("(?<!\\d)(?:\\d[ -]?){15}\\d(?!\\d)")
    private val postalPin = Regex("(?i)\\bpin\\s*-?\\s*code\\b|\\bpincode\\b|पिन\\s*कोड")

    /** OTP / PIN / CVV said with digits, or a full 16-digit card number. These are never stored. */
    fun containsSecret(utterance: String): Boolean {
        val spoken = digitsFromWords(utterance)
        // "PIN code 110025" is an address, not a bank PIN: a farmer giving their village must not be stopped.
        val withoutPostal = postalPin.replace(utterance, " ")
        return (secretWord.containsMatchIn(withoutPostal) && digitRun.containsMatchIn(spoken)) || cardNumber.containsMatchIn(spoken)
    }

    /** Replaces anything secret-looking with ••••, so it can never reach the transcript or the server. */
    fun scrub(utterance: String): String = digitRun.replace(utterance) { "••••" }

    private val ongoing = listOf("abhi call", "line pe", "line par", "call pe hai", "still on call", "phone pe hai", "baat kar raha", "abhi bhi")

    /** Scam still happening (caller on the other line) → "Hang up, don't share any code" first. */
    fun scamOngoing(utterance: String): Boolean = ongoing.any { it in utterance.lowercase() }

    private val railEmergencyWords = listOf("hurt", "chot", "bleeding", "khoon", "behosh", "unconscious", "heart", "doctor", "medical", "bimar", "bimari", "unsafe", "chhed", "chhedkhani", "harass", "harassment", "harassing", "chori", "theft", "fight", "ladai", "aag", "fire")

    /** Medical or safety issue on a train → offer 139 before asking anything else. */
    fun railEmergency(utterance: String): Boolean {
        val t = utterance.lowercase()
        // Whole words only: "aag" (fire) must not fire on "aage" (ahead).
        return railEmergencyWords.any { Regex("(?<![a-z])" + Regex.escape(it) + "(?![a-z])").containsMatchIn(t) }
    }

    // ---------- Numbers ----------

    private val units = mapOf(
        "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "chhe" to 6, "che" to 6, "chah" to 6,
        "saat" to 7, "sat" to 7, "aath" to 8, "nau" to 9, "das" to 10, "gyarah" to 11, "barah" to 12, "terah" to 13, "chaudah" to 14,
        "pandrah" to 15, "solah" to 16, "satrah" to 17, "atharah" to 18, "unnis" to 19, "bees" to 20, "tees" to 30, "chalis" to 40,
        "pachas" to 50, "saath" to 60, "sattar" to 70, "assi" to 80, "nabbe" to 90,
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
        "zero" to 0, "shunya" to 0,
    )
    private val multipliers = mapOf("sau" to 100, "hundred" to 100, "hazaar" to 1000, "hazar" to 1000, "thousand" to 1000, "lakh" to 100000, "lac" to 100000, "crore" to 10000000)

    private val numberPattern = Regex("(₹|rs\\.?|inr)?\\s*(\\d[\\d,]*(?:\\.\\d+)?)\\s*(hazaar|hazar|thousand|lakh|lac|k)?\\b", RegexOption.IGNORE_CASE)
    private val moneyWords = listOf("rupaye", "rupay", "rupees", "rupee", "rs", "₹", "inr", "paise", "kat", "debit", "gaye", "gaya")
    private val notMoneyAfter = Regex("^\\s*(baje|bje|o'?clock|pm|am|tarikh|date|acre|bigha|minute|min|ghante)")
    private val identifierBefore = Regex("(pin\\s*-?\\s*code|pincode|pnr|utr|ref|coach|berth|seat|train|account|a/c|mobile|number)\\W*$")

    /**
     * "paanch hazaar" → 5000, "dedh lakh" → 150000, "₹5,000" → 5000. Null when no amount is said.
     * Every number is scored, so "raat 10 baje 5000 gaye" gives 5000 (not 10), and a PNR, UTR, phone or
     * PIN code is never read as money. Spoken numbers count only with a multiplier or a money word, so
     * "paise wapas do" is not ₹2.
     */
    fun parseAmount(utterance: String): Long? {
        val t = utterance.lowercase()
        var best: Pair<Int, Long>? = null
        for (m in numberPattern.findAll(t)) {
            val base = m.groupValues[2].replace(",", "").toDoubleOrNull() ?: continue
            val mult = when (m.groupValues[3]) { "hazaar", "hazar", "thousand", "k" -> 1000; "lakh", "lac" -> 100000; else -> 1 }
            val value = (base * mult).toLong()
            val after = t.substring(m.range.last + 1, minOf(t.length, m.range.last + 15))
            val before = t.substring(maxOf(0, m.range.first - 16), m.range.first)
            var score = 0
            if (m.groupValues[1].isNotEmpty()) score += 3
            if (m.groupValues[3].isNotEmpty()) score += 2
            if (moneyWords.any { it in after }) score += 2
            if (notMoneyAfter.containsMatchIn(after)) score -= 5
            if (identifierBefore.containsMatchIn(before)) score -= 5
            if (m.groupValues[2].count(Char::isDigit) >= 10) score -= 5
            val cand = score to value
            if (best == null || cand.first > best.first || (cand.first == best.first && cand.second > best.second)) best = cand
        }
        best?.let { if (it.first >= 0) return it.second }

        val words = t.split(Regex("[^a-z]+"))
        if (words.none { it in multipliers } && listOf("rupaye", "rupay", "rupees").none { it in t }) return null
        var total = 0.0
        var current = 0L
        var fraction: Double? = null
        var found = false
        for (word in words) {
            val m = multipliers[word]
            when {
                word in fractions -> { fraction = fractions.getValue(word); found = true }
                units[word] != null -> { current += units.getValue(word); found = true }
                m != null -> {
                    total += (fraction ?: (if (current == 0L) 1.0 else current.toDouble())) * m
                    current = 0
                    fraction = null
                    found = true
                }
            }
        }
        val amount = (total + current).toLong()
        return if (found && amount > 0) amount else null
    }

    private val fractions = mapOf("dedh" to 1.5, "dhai" to 2.5, "sawa" to 1.25, "aadha" to 0.5)

    /** Spoken digits to numerals: "nau aath saat" → "987". */
    fun digitsFromWords(utterance: String): String {
        val digitWords = mapOf(
            "zero" to '0', "shunya" to '0', "ek" to '1', "one" to '1', "do" to '2', "two" to '2', "teen" to '3', "three" to '3',
            "char" to '4', "chaar" to '4', "four" to '4', "paanch" to '5', "panch" to '5', "five" to '5', "chhe" to '6', "six" to '6',
            "saat" to '7', "seven" to '7', "aath" to '8', "eight" to '8', "nau" to '9', "nine" to '9',
        )
        val sb = StringBuilder()
        for (token in utterance.split(Regex("\\s+"))) {
            val d = digitWords[token.lowercase().trim(',', '.')]
            if (d != null) sb.append(d) else { if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' '); sb.append(token).append(' ') }
        }
        return sb.toString().trim()
    }

    fun formatRupees(amount: Long): String {
        val s = amount.toString()
        if (s.length <= 3) return "₹$s"
        val last3 = s.takeLast(3)
        val rest = s.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        return "₹$rest,$last3"
    }

    /** Read numbers back digit by digit: "4128" → "4 1 2 8". */
    fun readBackDigits(value: String): String = value.filter(Char::isDigit).toList().joinToString(" ")

    private val hindiDigitWords = listOf("shoonya", "ek", "do", "teen", "char", "paanch", "chheh", "saat", "aath", "nau")

    /** "4521367890" → "char-paanch-do-ek, teen-chheh-saat, aath-nau-shoonya" (read-back for PNR/UTR). */
    fun hindiDigits(value: String, groups: List<Int> = listOf(4, 3, 3)): String {
        val d = value.filter(Char::isDigit)
        val parts = mutableListOf<String>()
        var i = 0
        for (g in groups) {
            if (i >= d.length) break
            parts += d.substring(i, minOf(d.length, i + g)).map { hindiDigitWords[it - '0'] }.joinToString("-")
            i += g
        }
        if (i < d.length) parts += d.substring(i).map { hindiDigitWords[it - '0'] }.joinToString("-")
        return parts.joinToString(", ")
    }

    /** First 10-digit run (after converting spoken digits) formatted "452 136 7890", or null. */
    fun findPnr(utterance: String): String? {
        val digits = Regex("\\d[\\d\\s-]{8,}\\d").findAll(digitsFromWords(utterance))
            .map { it.value.filter(Char::isDigit) }.firstOrNull { it.length == 10 } ?: return null
        return "${digits.substring(0, 3)} ${digits.substring(3, 6)} ${digits.substring(6)}"
    }

    private val yes = listOf("haan", "han", "ha", "haanji", "ji", "sahi", "yes", "correct", "theek", "thik", "bilkul", "right", "ok", "okay")
    private val no = listOf("nahi", "nahin", "nai", "galat", "no", "wrong", "mat")

    /** Answer to a "Sahi hai?" read-back: true = confirmed, false = wrong, null = unclear. */
    fun confirmation(utterance: String): Boolean? {
        val t = " ${utterance.lowercase()} "
        return when {
            no.any { Regex("\\b$it\\b").containsMatchIn(t) } -> false
            yes.any { Regex("\\b$it\\b").containsMatchIn(t) } -> true
            else -> null
        }
    }

    // ---------- Slot validation (set_slot) ----------

    fun validPnr(value: String): Boolean = value.filter(Char::isDigit).length == 10

    fun validTrainNumber(value: String): Boolean = value.filter(Char::isDigit).length == 5

    fun validMobile(value: String): Boolean = value.filter(Char::isDigit).takeLast(10).let { it.length == 10 && it.first() in '6'..'9' }

    fun plausibleAmount(amount: Long?): Boolean = amount != null && amount in 1..50_00_00_000

    // ---------- RailBolo 139 SMS ----------

    enum class RailCategory(val word: String, val callFirst: Boolean, val keywords: List<String>) {
        Medical("MEDICAL", true, listOf("doctor", "medical", "bimar", "unwell", "behosh", "chot", "heart")),
        Security("SECURITY", true, listOf("chori", "theft", "fight", "ladai", "security", "threat", "chura")),
        WomenSafety("WOMEN SAFETY", true, listOf("woman", "mahila", "ladki", "harass", "chhed")),
        Cleanliness("CLEANLINESS", false, listOf("dirty", "ganda", "safai", "clean", "kachra")),
        Water("WATER", false, listOf("water", "paani", "pani")),
        Electrical("ELECTRICAL", false, listOf(" ac", "fan", "light", "charging", "bijli", "pankha")),
        Linen("LINEN", false, listOf("bedroll", "chadar", "blanket", "linen", "takiya")),
        Catering("CATERING", false, listOf("food", "khana", "pantry", "mrp", "overcharg", "catering")),
        Staff("STAFF", false, listOf("tte", "staff", "rude", "bribe", "rishwat", "paise maang")),
        Berth("BERTH", false, listOf("berth", "seat pe", "occupied", "kabza")),
        LostItem("LOST ITEM", false, listOf("lost", "bhool", "chhoot", "left behind", "bag")),
    }

    fun railCategory(issue: String): RailCategory {
        val t = " ${issue.lowercase()} "
        return RailCategory.entries.firstOrNull { c -> c.keywords.any { it in t } } ?: RailCategory.Cleanliness
    }

    /**
     * `<CATEGORY>: PNR <10 digits>, Tr <train no>, Coach <coach>, Berth <berth>. <one-line issue>. Mob <10 digits>`
     * Trimmed so it always fits one 160-character SMS.
     */
    fun railSms(category: RailCategory, pnr: String, train: String, coach: String, berth: String, issue: String, mobile: String): String {
        val head = buildString {
            append(category.word).append(": ")
            val p = pnr.filter(Char::isDigit)
            if (p.isNotEmpty()) append("PNR ").append(p).append(", ")
            append("Tr ").append(train.filter(Char::isDigit).ifEmpty { train })
            append(", Coach ").append(coach.uppercase())
            if (berth.isNotBlank()) append(", Berth ").append(berth)
            append(". ")
        }
        val tail = ". Mob " + mobile.filter(Char::isDigit).takeLast(10)
        val room = 160 - head.length - tail.length
        val line = issue.trim().trimEnd('.').let { if (it.length > room) it.take(room - 1).trimEnd() + "…" else it }
        return head + line + tail
    }
}
