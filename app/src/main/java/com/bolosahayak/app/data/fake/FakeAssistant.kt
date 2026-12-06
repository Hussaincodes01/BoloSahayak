package com.bolosahayak.app.data.fake

import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.core.templates.DraftTemplates
import com.bolosahayak.app.core.nlu.RuleNlu
import com.bolosahayak.app.data.model.ChatItem
import com.bolosahayak.app.data.model.Language
import com.bolosahayak.app.data.model.SessionState
import com.bolosahayak.app.data.model.Slot
import com.bolosahayak.app.data.model.SlotStatus
import com.bolosahayak.app.data.model.ToolState
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.data.repository.AssistantRepository
import com.bolosahayak.app.data.repository.AssistantSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/** One question the agent asks to fill one slot. */
data class ScriptStep(
    val key: String,
    val label: String,
    /** What the agent says to ask for this value (null if the previous message already asked). */
    val ask: String?,
    /** Demo: what the user "says" when they tap the mic without real speech. */
    val sampleSay: String,
    /** Demo: the value the agent extracts from [sampleSay]. */
    val sampleValue: String,
    val tool: Pair<String, String>? = null,
    /** This step is a yes/no read-back of slot [confirms]; the value comes from a lookup tool. */
    val confirms: String? = null,
    /** Other slots the lookup in [tool] fills at the same time (key to demo value). */
    val alsoFills: List<Pair<String, String>> = emptyList(),
)

/** A slot the first sentence usually answers. If the user did not say it, it is asked for. */
data class OpeningFill(val key: String, val label: String, val demo: String, val ask: String)

data class Script(
    val topic: Topic,
    val greeting: String,
    val sampleOpening: String,
    val openingTool: Pair<String, String>,
    val openingFills: List<OpeningFill>,
    /** A second tool started right after the first (e.g. the crop-deadline reminder). */
    val followTool: Pair<String, String>? = null,
    val urgent: String?,
    /** Spoken after the opening is understood; may contain {pnr} for a digit read-back. */
    val acknowledgement: String,
    val steps: List<ScriptStep>,
    val done: String,
    /** Card that hands the finished work to the user ("SMS to 139 is ready. Tap to send"). */
    val doneTool: Pair<String, String>? = null,
    /** A slot filled outside the chat (crop photos are taken on their own screen): key to label. */
    val handoffSlot: Pair<String, String>? = null,
)

/**
 * Scripted stand-in for the real voice agent (Gemini + Sarvam in production). It behaves like the
 * backend contract: user turns in, agent messages / tool cards / slot updates out.
 */
class FakeAssistantRepository : AssistantRepository {
    override fun open(topic: Topic, language: Language, opening: String?): AssistantSession =
        FakeAssistantSession(Scripts.forTopic(topic), language, opening)

    override fun classify(utterance: String): Topic = RuleNlu.route(utterance)

    override fun containsSecret(utterance: String): Boolean = RuleNlu.containsSecret(utterance)
}

object Scripts {
    private fun yesterday(part: String): String =
        java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(System.currentTimeMillis() - 86_400_000L)) + ", $part"

    val fraud = Script(
        topic = Topic.Fraud,
        greeting = "Namaste! Batayiye, kya hua?",
        sampleOpening = "Kal raat PhonePe se 5000 rupaye kat gaye. KYC ka link aaya tha.",
        openingTool = "TOOL · CYBER FRAUD" to "Started a cyber-fraud report",
        openingFills = listOf(
            OpeningFill("amount", "Amount lost", "₹5,000", "Kitne paise gaye?"),
            OpeningFill("when", "When", "Yesterday, 10:40 PM", "Yeh kab hua — aaj ya kal, kis samay?"),
        ),
        urgent = "Money left 40 min ago. Calling 1930 now gives the best chance to stop it.",
        acknowledgement = "Samajh gaya. Ek zaroori baat: OTP ya PIN mujhe kabhi mat batayiye. Ab UTR number bataiye.",
        steps = listOf(
            ScriptStep("utr", "UTR / transaction ID", null, "UTR hai 4128 9033 1172", "4128  9033  1172"),
            ScriptStep("method", "Paid using", "Mil gaya. Paise kis app se gaye — PhonePe, Google Pay ya bank app?", "PhonePe se, UPI tha", "UPI · PhonePe"),
            ScriptStep("bank", "Bank", "Aapka khaata kis bank mein hai?", "State Bank of India", "State Bank of India"),
            ScriptStep("scammer", "Scammer", "Jis number se SMS aaya tha, woh bataiye. Link yaad ho toh woh bhi.", "70 se shuru hone wala number tha, KYC update ka link tha", "+91 70XXX XXX12 · fake KYC link"),
            ScriptStep(
                "story", "What happened", "Aakhri sawaal: ek line mein bataiye kya hua tha?",
                "SMS aaya ki KYC expire ho jayega, link khola aur 5000 kat gaye",
                "SMS said my KYC would expire. I opened the link and ₹5,000 was debited.",
                tool = "TOOL · COMPLAINT" to "Wrote your complaint in English",
            ),
        ),
        done = "Ho gaya! Saari details mil gayi. Ek baar check kar lijiye, phir main cybercrime.gov.in ka form bhar dunga.",
    )

    val crop = Script(
        topic = Topic.Crop,
        greeting = "Namaste! Fasal ko kya nuksaan hua?",
        sampleOpening = "Kal shaam ole gire, gehun ki fasal kharab ho gayi.",
        openingTool = "TOOL · CROP CLAIM" to "Started your 72-hour crop claim",
        openingFills = listOf(
            OpeningFill("crop", "Crop · calamity", "Wheat · hailstorm", "Kaunsi fasal thi, aur nuksaan kis wajah se hua — ole, baarish, baadh ya keede?"),
            OpeningFill("when", "Date of loss", yesterday("evening"), "Nuksaan kis din hua?"),
        ),
        followTool = "TOOL · REMINDER" to "Setting reminders before the deadline",
        urgent = "72-hour window: 51 h left to tell the insurer about the damage.",
        acknowledgement = "Bahut afsos hua. Aapka gaon kaunsa hai, aur kitne acre mein nuksaan hua?",
        steps = listOf(
            ScriptStep("village", "Village", null, "Rampur gaon, Barabanki", "Rampur, Barabanki (UP)"),
            ScriptStep("area", "Area hit", "Aur kitne acre mein nuksaan hua?", "Teen acre mein se do acre", "2 acres of 3"),
            ScriptStep("policy", "PMFBY policy", "Fasal bima ki policy ya bank khaata number bataiye. Nahi pata toh main dhoondh leta hoon.", "Pata nahi, aap dhoondh lijiye", "Kharif 2026 · SBI Barabanki", tool = "TOOL · PMFBY" to "Found your Kharif 2026 policy"),
        ),
        done = "Shabaash! Claim ki details taiyaar hain. Ab khet ki 3 photo lijiye — poora khet, paas se baali, aur zameen par ole. Phir 14447 ko batate hain.",
        doneTool = "TOOL · CAMERA" to "Take 3 photos of the field. Tap to open",
        handoffSlot = "photos" to "Photos",
    )

    val rail = Script(
        topic = Topic.Rail,
        greeting = "Namaste! Train mein kya problem hai?",
        sampleOpening = "Coach B2 mein paani nahi hai. PNR 4521367890.",
        openingTool = "TOOL · RAIL 139" to "Started a Rail Madad complaint",
        openingFills = listOf(
            OpeningFill("problem", "Problem", "No water in coach B2", "Train mein kya dikkat hai?"),
            OpeningFill("pnr", "PNR", "452 136 7890", "PNR number bataiye — ticket SMS mein 10 number hota hai."),
        ),
        urgent = null,
        acknowledgement = "Samajh gaya, yeh Rail Madad 139 par jaata hai.",
        steps = listOf(
            ScriptStep(
                "train", "Train", null, "Haan, sahi hai.", "12301 · Howrah Rajdhani",
                tool = "TOOL · PNR" to "Checked your PNR: train 12301, B2 · 34",
                confirms = "pnr",
                alsoFills = listOf("coach" to "B2 · 34"),
            ),
            ScriptStep("coach", "Coach · berth", "Coach aur berth number?", "B2, berth 34", "B2 · 34"),
        ),
        done = "SMS taiyaar hai. Tap karke dekh lijiye aur bhejiye.",
        doneTool = "TOOL · SMS" to "SMS to 139 is ready. Tap to send",
    )

    val general = fraud.copy(topic = Topic.General)

    fun forTopic(topic: Topic) = when (topic) {
        Topic.Fraud, Topic.General -> fraud
        Topic.Crop -> crop
        Topic.Rail -> rail
    }
}

private class FakeAssistantSession(
    private val script: Script,
    private val language: Language,
    opening: String?,
) : AssistantSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ids = AtomicInteger()
    private fun nextId() = "m${ids.incrementAndGet()}"

    private val allSlots = script.openingFills.map { Slot(it.key, it.label) } + script.steps.map { Slot(it.key, it.label) } +
        listOfNotNull(script.handoffSlot?.let { (key, label) -> Slot(key, label) })

    /** Questions still to ask, in order. Opening slots the user did not mention are asked first. */
    private val queue = ArrayDeque<ScriptStep>()
    private var current: ScriptStep? = null
    private var opened = false

    /** User turns, handled one at a time and in order, so nothing said while the agent replies is lost. */
    private val inbox = Channel<Pair<String, Boolean>>(Channel.UNLIMITED)

    private val _state = MutableStateFlow(
        SessionState(
            topic = script.topic,
            language = language,
            items = listOf(ChatItem.Agent(nextId(), script.greeting)),
            slots = allSlots,
        ),
    )
    override val state: StateFlow<SessionState> = _state.asStateFlow()

    init {
        scope.launch { for ((said, sample) in inbox) runTurn(said, sample) }
        if (!opening.isNullOrBlank()) send(opening)
    }

    override fun answerWithSample() {
        if (_state.value.agentTyping) return // a double tap must not answer the next question too
        val say = if (!opened) script.sampleOpening else current?.sampleSay ?: return
        send(say, sample = true)
    }

    override fun send(text: String) = send(text, sample = false)

    private fun send(text: String, sample: Boolean) {
        val said = text.trim()
        if (said.isEmpty()) return
        if (RuleNlu.containsSecret(said)) {
            safetyStop(said)
            return
        }
        _state.update { it.copy(items = it.items + ChatItem.User(nextId(), said), agentTyping = true) }
        inbox.trySend(said to sample)
    }

    private suspend fun runTurn(said: String, sample: Boolean) {
        _state.update { it.copy(agentTyping = true) }
        delay(700)
        if (script.topic == Topic.Fraud && RuleNlu.scamOngoing(said)) {
            say("Pehle phone kaat dijiye. Koi bhi code ya OTP kisi ko mat batayiye. Main yahin hoon.")
            delay(600)
        }
        if (script.topic == Topic.Rail && RuleNlu.railEmergency(said)) {
            _state.update { it.copy(urgentBanner = "Someone may be hurt or unsafe. Call 139 first, then I will write the SMS.") }
        }
        if (!opened) handleOpening(said, sample) else handleAnswer(said, sample)
    }

    /** SAFETY_STOP (29): never keep the secret, explain why, then continue where we were. */
    private fun safetyStop(said: String) {
        val what = when {
            Regex("(?i)\\bpin\\b").containsMatchIn(said) -> "PIN"
            Regex("(?i)cvv").containsMatchIn(said) -> "CVV"
            Regex("(?i)otp|code").containsMatchIn(said) -> "OTP"
            else -> "card number"
        }
        val resume = current?.let { step -> step.ask ?: "${step.label} bataiye." } ?: "Batayiye, kya hua?"
        _state.update {
            it.copy(
                safetyStop = true,
                items = it.items +
                    ChatItem.User(nextId(), RuleNlu.scrub(said).replace("••••", "••••••")) +
                    ChatItem.Safety(nextId(), "I stopped you", "Never share an $what, not even with me. I deleted what you said.") +
                    ChatItem.Tool(nextId(), "TOOL · SAFETY", "Removed the $what from this chat", ToolState.Done) +
                    ChatItem.Agent(nextId(), "Koi baat nahi. Bank, police ya 1930 kabhi $what nahi maangte. Chaliye — $resume"),
            )
        }
    }

    private suspend fun handleOpening(said: String, sample: Boolean) {
        val toolId = nextId()
        _state.update { it.copy(items = it.items + ChatItem.Tool(toolId, script.openingTool.first, script.openingTool.second, ToolState.Running)) }
        delay(900)
        val fills = script.openingFills.mapNotNull { f -> (if (sample) f.demo else extract(f.key, said))?.let { f.key to it } }.toMap()
        script.openingFills.filter { it.key !in fills }.forEach { f -> queue += ScriptStep(f.key, f.label, f.ask, f.demo, f.demo) }
        queue += script.steps.filter { it.key !in fills }
        opened = true
        current = queue.removeFirstOrNull()
        finishTool(toolId)
        _state.update { s ->
            s.copy(
                slots = s.slots.map { slot ->
                    when {
                        fills.containsKey(slot.key) -> slot.copy(value = fills.getValue(slot.key), status = SlotStatus.Filled)
                        slot.key == current?.key -> slot.copy(value = "Listening…", status = SlotStatus.Active)
                        else -> slot
                    }
                },
                urgentBanner = s.urgentBanner ?: script.urgent,
            )
        }
        script.followTool?.let { (tool, action) ->
            val id = nextId()
            _state.update { it.copy(items = it.items + ChatItem.Tool(id, tool, action, ToolState.Running)) }
            scope.launch { delay(2400); finishTool(id) }
        }
        delay(500)
        val step = current
        val reply = when {
            step == null -> script.done
            // "Samajh gaya, yeh Rail Madad 139 par jaata hai. PNR chaar-paanch-do-ek… Sahi hai?"
            step.confirms != null -> "${script.acknowledgement} ${askFor(step)}"
            else -> askFor(step)
        }
        say(reply, complete = step == null)
    }

    private suspend fun handleAnswer(said: String, sample: Boolean) {
        val step = current ?: run {
            // Everything is collected; point at the next action instead of leaving the user waiting.
            say(if (script.handoffSlot != null) "Photo ke liye upar wala card dabaiye — camera khul jayega." else "Saari details mil gayi. Neeche ka button dabaiye, aage main sambhal lunga.")
            return
        }
        // Yes/no read-back (e.g. "PNR char-paanch-do-ek… Sahi hai?")
        if (step.confirms != null && !sample) {
            when (RuleNlu.confirmation(said)) {
                false -> {
                    val demo = script.openingFills.firstOrNull { it.key == step.confirms }?.demo.orEmpty()
                    val fix = ScriptStep(step.confirms, labelOf(step.confirms), null, "PNR $demo", demo)
                    queue.addFirst(step)
                    current = fix
                    setActive(step.confirms)
                    say("Koi baat nahi. ${labelOf(step.confirms)} dobara boliye, ek-ek number.")
                    return
                }
                null -> {
                    say("Maaf kijiye, samjha nahi. Haan ya nahi boliye — ${labelOf(step.confirms)} sahi hai?")
                    return
                }
                true -> Unit
            }
        }
        val value = when {
            sample || step.confirms != null -> step.sampleValue
            // A PNR must be exactly 10 digits: ask again instead of saving whatever was heard.
            step.key == "pnr" -> extract("pnr", said) ?: run {
                say("PNR 10 number ka hota hai. Ticket ka SMS dekh kar ek-ek number boliye.")
                return
            }
            else -> extract(step.key, said) ?: said
        }
        step.tool?.let { (tool, action) ->
            val id = nextId()
            _state.update { it.copy(items = it.items + ChatItem.Tool(id, tool, action, ToolState.Running)) }
            delay(900)
            finishTool(id)
        }
        val extra = step.alsoFills.toMap()
        queue.removeAll { it.key in extra.keys }
        current = queue.removeFirstOrNull()
        val next = current
        _state.update { s ->
            s.copy(
                slots = s.slots.map { slot ->
                    when (slot.key) {
                        step.key -> slot.copy(value = value, status = SlotStatus.Filled)
                        in extra.keys -> slot.copy(value = extra.getValue(slot.key), status = SlotStatus.Filled)
                        next?.key -> slot.copy(value = "Listening…", status = SlotStatus.Active)
                        else -> slot
                    }
                },
            )
        }
        // A corrected PNR is read back again before moving on.
        if (next != null && next.confirms == step.key) {
            delay(300)
            say("${step.label} ${RuleNlu.hindiDigits(value)}. Sahi hai?")
            return
        }
        delay(400)
        if (next == null) {
            addDrafts()
            script.doneTool?.let { (tool, action) ->
                _state.update { it.copy(items = it.items + ChatItem.Tool(nextId(), tool, action, ToolState.NeedsYou)) }
                delay(300)
            }
        }
        say(next?.let { askFor(it) } ?: script.done, complete = next == null)
    }

    /** Finds the matching templates (same library as the server) and adds each ready-to-send draft. */
    private suspend fun addDrafts() {
        val templates = runCatching { DraftTemplates.load(ServiceLocator.appContext) }.getOrDefault(emptyList())
        if (templates.isEmpty()) return
        val toolId = nextId()
        _state.update { it.copy(items = it.items + ChatItem.Tool(toolId, "TOOL · TEMPLATES", "Finding the right forms and letters", ToolState.Running)) }
        delay(500)
        val slots = _state.value.slots.associate { it.key to it.value }
        val profile = runCatching { ServiceLocator.profile.profile.value }.getOrNull()
        val drafts = DraftTemplates.drafts(
            templates, script.topic.name, slots, if (language.tag.startsWith("en")) "en" else "hi",
            name = profile?.name.orEmpty(), phone = profile?.phone.orEmpty(),
            railSms = { v ->
                val problem = v["problem"].orEmpty()
                RuleNlu.railSms(RuleNlu.railCategory(problem), v["pnr"].orEmpty(), v["train"].orEmpty().substringBefore(" "),
                    v["coach"].orEmpty().substringBefore(" ·").trim(), v["coach"].orEmpty().substringAfter("· ", "").trim(), problem, profile?.phone.orEmpty())
            },
        )
        _state.update { s ->
            s.copy(items = s.items.map { if (it.id == toolId) (it as ChatItem.Tool).copy(action = "${drafts.size} ready to send", state = ToolState.Done) else it } + drafts)
        }
        delay(300)
    }

    /** The question for [step]: its own line, the scripted acknowledgement, or a read-back. */
    private fun askFor(step: ScriptStep): String {
        step.confirms?.let { key ->
            val v = _state.value.slots.firstOrNull { it.key == key }?.value.orEmpty()
            return "${labelOf(key)} ${RuleNlu.hindiDigits(v)}. Sahi hai?"
        }
        step.ask?.let { return it }
        if (step.key == script.steps.firstOrNull()?.key) return script.acknowledgement
        return "${step.label} bataiye."
    }

    private fun labelOf(key: String) = allSlots.firstOrNull { it.key == key }?.label ?: key

    private fun setActive(key: String) {
        _state.update { s -> s.copy(slots = s.slots.map { if (it.key == key) it.copy(value = "Listening…", status = SlotStatus.Active) else it }) }
    }

    private fun finishTool(id: String) {
        _state.update { s -> s.copy(items = s.items.map { if (it.id == id) (it as ChatItem.Tool).copy(state = ToolState.Done) else it }) }
    }

    private fun say(text: String, complete: Boolean = false) {
        _state.update { s ->
            s.copy(
                items = s.items + ChatItem.Agent(nextId(), text),
                agentTyping = false,
                complete = s.complete || complete,
                // The hand-off slot (photos) becomes the one thing left to do.
                slots = if (complete && script.handoffSlot != null) {
                    s.slots.map { if (it.key == script.handoffSlot.first && it.status != SlotStatus.Filled) it.copy(value = "Tap to add", status = SlotStatus.Active) else it }
                } else s.slots,
            )
        }
    }

    /** Small rule-based extraction for typed/spoken answers; the real backend does proper NLU. */
    private fun extract(key: String, said: String): String? {
        val t = said.lowercase()
        return when (key) {
            "amount" -> RuleNlu.parseAmount(said)?.takeIf { RuleNlu.plausibleAmount(it) }?.let { RuleNlu.formatRupees(it) }
            "when" -> whenOf(t)
            "problem" -> said.replace(Regex("(?i)\\s*pnr[^.]*\\.?"), "").trim().trimEnd('.').take(80).ifBlank { null }
            "pnr" -> RuleNlu.findPnr(said)
            "crop" -> {
                val crop = crops.entries.firstOrNull { (k, _) -> k.any { it in t } }?.value
                val cause = causes.entries.firstOrNull { (k, _) -> k.any { it in t } }?.value
                when {
                    crop != null && cause != null -> "$crop · $cause"
                    crop != null || cause != null -> listOfNotNull(crop, cause).joinToString(" · ")
                    else -> null
                }
            }
            "utr" -> RuleNlu.digitsFromWords(said).filter(Char::isDigit).takeIf { it.length in 10..22 }?.chunked(4)?.joinToString("  ")
            else -> null
        }
    }

    private fun whenOf(t: String): String? {
        val part = when {
            "subah" in t || "morning" in t -> "morning"
            "dopahar" in t || "afternoon" in t -> "afternoon"
            "shaam" in t || "evening" in t -> "evening"
            "raat" in t || "night" in t -> "night"
            else -> null
        }
        val day = when {
            "parso" in t -> -2
            "kal" in t || "yesterday" in t -> -1
            "aaj" in t || "today" in t || "abhi" in t -> 0
            else -> return null
        }
        if (day == -1 && script.topic == Topic.Fraud) return "Yesterday" + (part?.let { ", $it" } ?: "")
        if (day == 0) return "Today" + (part?.let { ", $it" } ?: "")
        val date = java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(System.currentTimeMillis() + day * 86_400_000L))
        return date + (part?.let { ", $it" } ?: "")
    }

    private val crops = mapOf(
        listOf("gehun", "gehu", "wheat") to "Wheat", listOf("dhan", "chawal", "paddy", "rice") to "Paddy",
        listOf("ganna", "sugarcane") to "Sugarcane", listOf("sarson", "mustard") to "Mustard", listOf("kapas", "cotton") to "Cotton",
        listOf("makka", "maize", "corn") to "Maize", listOf("chana", "gram") to "Gram", listOf("soyabean", "soybean") to "Soybean",
        listOf("aloo", "potato") to "Potato", listOf("bajra") to "Bajra",
    )
    private val causes = mapOf(
        listOf("ole", "ola", "hail") to "hailstorm", listOf("baarish", "barish", "rain") to "heavy rain", listOf("baadh", "flood") to "flood",
        listOf("sukha", "sookha", "drought") to "drought", listOf("keede", "kide", "pest") to "pests", listOf("aag", "fire") to "fire",
        listOf("aandhi", "toofan", "storm", "cyclone") to "storm",
    )

    override fun editSlot(key: String, value: String) {
        _state.update { s -> s.copy(slots = s.slots.map { if (it.key == key) it.copy(value = value, status = SlotStatus.Filled) else it }) }
    }

    override fun dismissSafetyStop() {
        _state.update { it.copy(safetyStop = false) }
    }

    override fun close() {
        inbox.close()
        scope.cancel()
    }
}
