package com.bolosahayak.app.core.templates

import android.content.Context
import com.bolosahayak.app.data.model.ChatItem
import com.bolosahayak.app.data.model.DraftField
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The same template library the server uses (backend/app/agent/templates/templates.json is bundled as an asset),
 * so demo mode and offline mode prepare the same ready-to-send drafts as the real agent.
 */
object DraftTemplates {
    private val helplines = setOf("1930", "14447", "139", "112", "181", "182", "1098", "155260")
    private val officialHosts = listOf("cybercrime.gov.in", "pmfby.gov.in", "railmadad.indianrailways.gov.in", "sancharsaathi.gov.in", "rbi.org.in", "npci.org.in", "indianrailways.gov.in")
    // Braces and brackets fully escaped: Android's ICU regex engine rejects a lone "}" that desktop Java accepts.
    private val optional = Regex("""\[\[(.*?)\]\]""", RegexOption.DOT_MATCHES_ALL)
    private val key = Regex("""\{([a-z_]+)\}""")

    @Volatile private var cached: List<JsonObject>? = null

    fun load(context: Context): List<JsonObject> = cached ?: runCatching {
        val text = context.assets.open("templates.json").bufferedReader().use { it.readText() }
        parse(text)
    }.getOrDefault(emptyList()).also { cached = it }

    fun parse(text: String): List<JsonObject> =
        Json.parseToJsonElement(text).jsonObject["templates"]!!.jsonArray.map { it.jsonObject }.filter { allowed(it.s("channel"), it.s("to")) }

    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content.orEmpty()
    private fun JsonObject.lang(k: String, lang: String): String {
        val o = this[k] as? JsonObject ?: return ""
        return (o[lang] ?: o["en"])?.jsonPrimitive?.content.orEmpty()
    }

    /** Same rule as the server: drafts may only point at allow-listed helplines and official sites. */
    fun allowed(channel: String, to: String): Boolean = when (channel) {
        "call", "sms" -> to in helplines
        "web" -> to.startsWith("https://") && to.removePrefix("https://").substringBefore('/').let { h -> officialHosts.any { h == it || h.endsWith(".$it") } }
        "email", "share" -> to.isEmpty()
        else -> false
    }

    private fun matches(t: JsonObject, slots: Map<String, String>): Boolean {
        val method = slots["method"].orEmpty().lowercase()
        val whenObj = t["when"] as? JsonObject ?: return true
        (whenObj["method_has"] as? JsonArray)?.let { has -> if (has.none { method.contains(it.jsonPrimitive.content.lowercase()) }) return false }
        (whenObj["method_not"] as? JsonArray)?.let { not -> if (not.any { method.contains(it.jsonPrimitive.content.lowercase()) }) return false }
        return true
    }

    /** Plain one-line values without markup, invisible characters or links (except the suspect link as evidence). */
    fun clean(k: String, v: String): String {
        var s = java.text.Normalizer.normalize(v, java.text.Normalizer.Form.NFKC)
            .replace(Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u2069\\uFEFF]"), "")
            .replace(Regex("[<>{}\\[\\]`|\\\\]"), " ")
        if (k != "scammer") s = s.replace(Regex("(?i)\\b((https?://|www\\.)\\S+|([a-z0-9-]+\\.)+(com|in|net|org|xyz|top|link|app|io|me|co|info|site|online|ly)\\b\\S*)"), "[link]")
        if (k != "story") s = s.replace('\n', ' ')
        if (k != "utr") s = s.replace(Regex(" {2,}"), " ")
        val max = when (k) { "story" -> 600; "problem" -> 200; "scammer" -> 120; else -> 80 }
        return s.trim().take(max)
    }

    fun drafts(
        templates: List<JsonObject>,
        service: String,
        slots: Map<String, String>,
        lang: String,
        name: String = "",
        phone: String = "",
        railSms: (Map<String, String>) -> String = { "" },
    ): List<ChatItem.Draft> {
        val values = slots.filterValues { it.isNotBlank() && it != "Not known" && it != "Listening…" && it != "Tap to add" }
            .mapValues { (k, v) -> clean(k, v) }.toMutableMap()
        values["name"] = clean("name", name).ifBlank { "(your name)" }
        values["phone"] = clean("phone", phone).ifBlank { "(your mobile number)" }
        return templates.filter { it.s("service") == service && matches(it, values) }
            .sortedBy { it["priority"]?.jsonPrimitive?.content?.toIntOrNull() ?: 9 }
            .mapNotNull { t ->
                val requires = (t["requires"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
                if (requires.any { it !in values }) return@mapNotNull null
                val v = if (t.s("id") == "rail_139_sms") values + ("rail_sms" to railSms(values)) else values
                fun fill(text: String): String = key.replace(optional.replace(text) { m ->
                    val inner = m.groupValues[1]
                    if (key.findAll(inner).all { it.groupValues[1] in v }) inner else ""
                }) { m -> v[m.groupValues[1]].orEmpty() }.trim()
                val fields = (t["fields"] as? JsonArray)?.map { f ->
                    val pair = f.jsonArray
                    DraftField(pair[0].jsonPrimitive.content, fill(pair[1].jsonPrimitive.content))
                }?.filter { it.value.isNotBlank() }.orEmpty()
                ChatItem.Draft(
                    id = "draft-${t.s("id")}",
                    template = t.s("id"),
                    channel = t.s("channel"),
                    to = t.s("to"),
                    title = t.lang("title", lang),
                    action = t.lang("action", lang),
                    subject = fill(t.s("subject")),
                    body = fill(t.lang("body", lang)),
                    fields = fields,
                    primary = t["priority"]?.jsonPrimitive?.content == "0",
                )
            }
    }
}
