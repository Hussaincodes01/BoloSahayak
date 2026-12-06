package com.bolosahayak.app.data.local

import android.content.Context
import com.bolosahayak.app.data.model.CaseField
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.CaseStatus
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.data.model.TimelineStep
import com.bolosahayak.app.data.remote.Network
import com.bolosahayak.app.data.repository.CaseSync
import com.bolosahayak.app.data.repository.CasesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * Cases live on the phone (architecture: "Transcripts stay on the phone"). Stored as JSON in app-private
 * storage; [sync] pushes a case to `/v1/cases` only after the user saves it. Swap for Room + Keystore
 * encryption without touching callers.
 */
class LocalCasesRepository(context: Context, private val sync: CaseSync? = null) : CasesRepository {
    private val file = File(context.filesDir, "cases.json")
    // One writer at a time, in order: two quick edits used to race and the older list could land last.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private val io = CoroutineScope(SupervisorJob() + writer)
    private val serializer = ListSerializer(CaseItem.serializer())

    private val _cases = MutableStateFlow(load())
    override val cases: StateFlow<List<CaseItem>> = _cases.asStateFlow()

    private fun load(): List<CaseItem> =
        runCatching { if (file.exists()) Network.json.decodeFromString(serializer, file.readText()) else emptyList() }.getOrDefault(emptyList())

    /** Writes the latest list to a temp file and renames it, so a crash mid-write never leaves half a file. */
    private fun persist() {
        io.launch { writeNow() }
    }

    private fun writeNow() {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(Network.json.encodeToString(serializer, _cases.value))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }

    fun replaceAll(items: List<CaseItem>) {
        _cases.value = items
        persist()
    }

    override fun case(id: String): Flow<CaseItem?> = _cases.map { list -> list.firstOrNull { it.id == id } }

    private val syncLock = Mutex()

    /** Pushes cases saved while offline (or whose upload failed). Called when the phone is back online. */
    override suspend fun refresh() {
        val s = sync ?: return
        syncLock.withLock {
            _cases.value.filter { it.remoteId == null }.forEach { c ->
                s.push(c).onSuccess { serverId -> setRemoteId(c.id, serverId) }
            }
            _cases.value.filter { it.remoteId != null && it.updatePending }.forEach { c ->
                s.update(c).onSuccess { markUpdated(c.id, pending = false) }
            }
        }
    }

    private fun setRemoteId(id: String, serverId: String) {
        _cases.update { list -> list.map { if (it.id == id) it.copy(remoteId = serverId) else it } }
        persist()
    }

    private fun markUpdated(id: String, pending: Boolean) {
        _cases.update { list -> list.map { if (it.id == id) it.copy(updatePending = pending) else it } }
        persist()
    }

    /** New on the server → push; already there → update. Failures stay pending for [refresh]. */
    private suspend fun upload(c: CaseItem) {
        val s = sync ?: return
        if (c.remoteId == null) s.push(c).onSuccess { setRemoteId(c.id, it) }
        else s.update(c).onSuccess { markUpdated(c.id, false) }.onFailure { markUpdated(c.id, true) }
    }

    override suspend fun fileCase(type: CaseType, fields: List<CaseField>): Result<CaseItem> {
        val now = System.currentTimeMillis()
        // Unique even after deletes (the old size-based number could repeat and two cases shared an id).
        var localRef: String
        do { localRef = "BS-L" + Random.nextInt(100_000, 1_000_000) } while (_cases.value.any { it.id == localRef })
        var item = build(type, fields, localRef, now)
        // Online: the server id becomes the case number. Offline: keep the local one and sync later.
        sync?.push(item)?.onSuccess { serverId -> item = item.copy(id = serverId, referenceNo = serverId, remoteId = serverId) }
        _cases.update { listOf(item) + it }
        persist()
        return Result.success(item)
    }

    override suspend fun addAcknowledgement(id: String, number: String): Result<CaseItem> {
        var result: CaseItem? = null
        _cases.update { list ->
            list.map { c ->
                if (c.id != id) c else {
                    val idx = c.timeline.indexOfFirst { it.current }
                    val steps = c.timeline.mapIndexed { i, s ->
                        when {
                            i == idx -> s.copy(done = true, current = false, note = "Ack no. $number")
                            i == idx + 1 -> s.copy(current = true)
                            else -> s
                        }
                    }
                    c.copy(acknowledgementNo = number, timeline = steps).also { result = it }
                }
            }
        }
        persist()
        result?.let { upload(it) }
        return result?.let { Result.success(it) } ?: Result.failure(NoSuchElementException(id))
    }

    override suspend fun updateField(id: String, key: String, label: String, value: String): Result<CaseItem> {
        var result: CaseItem? = null
        _cases.update { list ->
            list.map { c ->
                if (c.id != id) c else {
                    val fields = if (c.fields.any { it.key == key }) c.fields.map { if (it.key == key) it.copy(value = value) else it }
                    else c.fields + CaseField(key, label, value)
                    var updated = c.copy(fields = fields)
                    if (key == "photos" && c.type == CaseType.Crop) {
                        val n = value.filter(Char::isDigit).toIntOrNull() ?: 0
                        updated = updated.copy(
                            meta = "${n.coerceAtMost(3)} of 3 photos",
                            timeline = c.timeline.map { if (it.title.startsWith("Photos")) it.copy(note = "$n photos with the claim", done = n >= 3) else it },
                        )
                    }
                    updated.also { result = it }
                }
            }
        }
        persist()
        result?.let { upload(it) }
        return result?.let { Result.success(it) } ?: Result.failure(NoSuchElementException(id))
    }

    override suspend fun delete(id: String): Result<Unit> {
        val gone = _cases.value.firstOrNull { it.id == id }
        _cases.update { list -> list.filterNot { it.id == id } }
        persist()
        // Best effort: the server copy goes too. "Delete my data" removes anything this misses.
        gone?.remoteId?.let { remote -> sync?.delete(remote) }
        return Result.success(Unit)
    }

    /** Runs on the same writer as [persist], so a save queued just before cannot bring the file back. */
    override suspend fun clearAll() {
        _cases.value = emptyList()
        withContext(writer) { file.delete(); File(file.parentFile, file.name + ".tmp").delete() }
    }

    private fun build(type: CaseType, fields: List<CaseField>, ref: String, now: Long): CaseItem {
        val stamp = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(now))
        val value = { key: String -> fields.firstOrNull { it.key == key }?.value.orEmpty() }
        return when (type) {
            CaseType.Fraud -> CaseItem(
                id = ref, type = type, referenceNo = ref, createdAt = now,
                title = "${value("amount").ifBlank { "Money" }} ${value("method").substringBefore(" ·").ifBlank { "UPI" }} fraud",
                status = CaseStatus.Filed, statusLabel = "Complaint filed", meta = "Form submitted",
                summary = value("story"), fields = fields,
                timeline = listOf(
                    TimelineStep("Told BoloSahayak what happened", stamp, done = true),
                    TimelineStep("Filled the form on cybercrime.gov.in", "You tapped Submit", done = true),
                    TimelineStep("Add the acknowledgement number", "Paste it from the SMS or email you got", done = false, current = true),
                    TimelineStep("Follow up with your bank", "Reminder in 3 days", done = false),
                ),
            )
            CaseType.Crop -> CaseItem(
                id = ref, type = type, referenceNo = ref, createdAt = now,
                title = cropTitle(value("crop"), value("cause")),
                status = CaseStatus.ActionNeeded,
                meta = value("photos").filter(Char::isDigit).toIntOrNull()?.let { "${it.coerceAtMost(3)} of 3 photos" } ?: "Claim started",
                summary = "${value("crop")} — ${value("area").ifBlank { "field" }} in ${value("village").ifBlank { "your village" }}", fields = fields,
                deadlineAt = now + 72 * 3_600_000L,
                timeline = listOf(
                    TimelineStep("Told BoloSahayak about the damage", stamp, done = true),
                    TimelineStep("Photos added", value("photos").ifBlank { "Kept with the claim" }, done = true),
                    TimelineStep("Report to insurer within 72 h", "Call 14447 or use the Crop Insurance app", done = false, current = true),
                    TimelineStep("Field survey", "Insurer visits within 10 days", done = false),
                ),
            )
            CaseType.Rail -> CaseItem(
                id = ref, type = type, referenceNo = ref, createdAt = now,
                title = value("problem").ifBlank { "Train problem" },
                status = CaseStatus.InProgress, statusLabel = "SMS sent", meta = "Train ${value("train").substringBefore(" ")}",
                summary = value("problem"), fields = fields,
                timeline = listOf(
                    TimelineStep("Told BoloSahayak the problem", stamp, done = true),
                    TimelineStep("SMS sent to 139", "Rail Madad replies by SMS", done = true),
                    TimelineStep("Rail Madad assigned staff", "Waiting for update", done = false, current = true),
                ),
            )
        }
    }

    /** "Wheat · hailstorm" → "Wheat hailstorm damage". */
    private fun cropTitle(crop: String, cause: String): String {
        val name = crop.substringBefore(" ·").ifBlank { "Crop" }
        val why = crop.substringAfter("· ", cause).lowercase().ifBlank { "" }
        return listOf(name, why, "damage").filter { it.isNotBlank() }.joinToString(" ")
    }
}
