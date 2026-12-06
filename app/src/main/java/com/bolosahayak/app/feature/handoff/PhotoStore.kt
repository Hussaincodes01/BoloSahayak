package com.bolosahayak.app.feature.handoff

import android.net.Uri
import androidx.compose.runtime.mutableStateListOf

/**
 * The three damage photos of the current crop claim, picked with the Android Photo Picker or taken
 * with the camera app (no media or camera permission needed). Kept as content URIs; the backend
 * upload (`POST /v1/cases/{id}/document`) attaches them to the saved case.
 */
object PhotoStore {
    val slots = mutableStateListOf<Uri?>(null, null, null)

    val count: Int get() = slots.count { it != null }

    fun clear() {
        for (i in slots.indices) slots[i] = null
    }

    /** Fills empty slots first, in order. */
    fun addAll(uris: List<Uri>) {
        val queue = ArrayDeque(uris)
        for (i in slots.indices) if (slots[i] == null && queue.isNotEmpty()) slots[i] = queue.removeFirst()
        // Still more picked than empty slots: replace from the start.
        var i = 0
        while (queue.isNotEmpty() && i < slots.size) slots[i++] = queue.removeFirst()
    }
}
