package com.bolosahayak.app.navigation

import android.content.Intent
import com.bolosahayak.app.MainActivity
import com.bolosahayak.app.data.model.Topic
import kotlinx.coroutines.flow.MutableStateFlow

/** Something outside the app asked us to open a screen (assist gesture, shortcut, share, notification). */
sealed interface LaunchRequest {
    data object Listen : LaunchRequest
    data class StartTopic(val topic: Topic) : LaunchRequest
    data class SharedText(val text: String) : LaunchRequest
    data class OpenCase(val caseId: String) : LaunchRequest
}

object LaunchRequests {
    /** Consumed by the nav host once the user is past onboarding. */
    val pending = MutableStateFlow<LaunchRequest?>(null)

    fun handle(intent: Intent?) {
        intent ?: return
        val request = when {
            intent.getStringExtra(MainActivity.EXTRA_CASE_ID) != null -> LaunchRequest.OpenCase(intent.getStringExtra(MainActivity.EXTRA_CASE_ID)!!)
            intent.action == Intent.ACTION_ASSIST -> LaunchRequest.Listen
            intent.action == Intent.ACTION_SEND && intent.type == "text/plain" ->
                intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { LaunchRequest.SharedText(it.take(1000)) }
            intent.action == MainActivity.ACTION_SHORTCUT -> when (val s = intent.getStringExtra(MainActivity.EXTRA_SHORTCUT)) {
                "listen" -> LaunchRequest.Listen
                null -> null
                else -> runCatching { Topic.valueOf(s) }.getOrNull()?.let { LaunchRequest.StartTopic(it) }
            }
            else -> null
        }
        if (request != null) pending.value = request
    }
}
