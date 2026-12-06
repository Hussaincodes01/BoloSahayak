package com.bolosahayak.app.feature.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.core.designsystem.components.BsBottomSheet
import com.bolosahayak.app.core.designsystem.components.BsButton
import com.bolosahayak.app.core.designsystem.components.BsIcon
import com.bolosahayak.app.core.designsystem.components.BsIconImage
import com.bolosahayak.app.core.designsystem.components.ButtonType
import com.bolosahayak.app.core.designsystem.components.CheckLine
import com.bolosahayak.app.core.designsystem.components.IconTile
import com.bolosahayak.app.core.designsystem.theme.BsColors
import com.bolosahayak.app.core.designsystem.theme.BsRadius
import com.bolosahayak.app.core.designsystem.theme.BsType
import com.bolosahayak.app.core.designsystem.theme.Tone
import com.bolosahayak.app.data.device.Intents

data class CallRequest(
    val number: String,
    val title: String,
    val body: String,
    val haveReady: List<String> = emptyList(),
    val dismissLabel: String = "Not now",
)

fun fraudCall(haveReady: List<String>, fromChat: Boolean) = CallRequest(
    number = "1930",
    title = "Call 1930 now?",
    body = "National Cyber Crime Helpline. Calling in the first few hours gives the best chance to freeze the money.",
    haveReady = haveReady,
    dismissLabel = if (fromChat) "Not now, keep filling the form" else "Not now",
)

fun cropCall(haveReady: List<String>) = CallRequest(
    number = "14447",
    title = "Call 14447 now?",
    body = "Crop insurance (PMFBY) helpline. Tell them within 72 hours of the damage so your claim counts.",
    haveReady = haveReady,
    dismissLabel = "Not now, keep going",
)

fun railCall(haveReady: List<String>) = CallRequest(
    number = "139",
    title = "Call 139 now?",
    body = "Rail Madad. For anyone hurt or unsafe on the train, call first. I will write the SMS as your record.",
    haveReady = haveReady,
    dismissLabel = "Not now",
)

/**
 * 08 "Call 1930 confirm" — the confirmation card every outside action goes through.
 * The model proposes; the user taps. Opens the dialer with the number filled in.
 */
@Composable
fun CallConfirmSheet(request: CallRequest, onDismiss: () -> Unit, onCalled: () -> Unit = {}) {
    val context = LocalContext.current
    BsBottomSheet(onDismiss = onDismiss) {
        IconTile(BsIcon.Phone, Tone.Red, size = 56.dp, iconSize = 26.dp, shape = BsRadius.Md)
        Text(request.title, style = BsType.Title, color = BsColors.TextPrimary, textAlign = TextAlign.Center)
        Text(request.body, style = BsType.BodyRegular, color = BsColors.TextSecondary, textAlign = TextAlign.Center)
        if (request.haveReady.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().background(BsColors.SurfaceSunken, BsRadius.Md).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Keep this ready for the call", style = BsType.Label, color = BsColors.TextPrimary)
                request.haveReady.forEach { CheckLine(it) }
            }
        }
        BsButton("Call ${request.number}", icon = BsIcon.Phone, onClick = {
            Intents.dial(context, request.number)
            RecentCalls.record(request.number)
            onCalled()
            onDismiss()
        })
        BsButton(request.dismissLabel, type = ButtonType.Ghost, onClick = onDismiss)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BsIconImage(BsIcon.Lock, tint = BsColors.TextMuted, size = 14.dp)
            Text("Opens your dialer with ${request.number} filled in. You press Call.", style = BsType.Caption, color = BsColors.TextMuted)
        }
    }
}

/** When the user last opened the dialer for a helpline (for the 30 "All done" summary). No call-log access. */
object RecentCalls {
    private val calls = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun record(number: String) {
        calls[number] = System.currentTimeMillis()
    }

    fun lastCall(number: String): Long? = calls[number]
}
