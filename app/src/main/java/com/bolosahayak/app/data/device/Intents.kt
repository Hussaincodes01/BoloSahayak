package com.bolosahayak.app.data.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent

/** System hand-offs. The user always presses the final button (Call, Send) themselves. */
object Intents {
    fun dial(context: Context, number: String) =
        launch(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + number.filter { it.isDigit() || it == '+' })), "No phone app found")

    fun sms(context: Context, number: String, body: String) {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).putExtra("sms_body", body)
        launch(context, intent, "No SMS app found")
    }

    fun share(context: Context, subject: String, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
        launch(context, Intent.createChooser(send, subject), "Nothing to share with")
    }

    /** Only official portals are opened, in a Custom Tab (architecture: `open_link` tool). */
    private val allowed = listOf(".gov.in", ".nic.in", "gov.in", "nic.in")

    fun isOfficial(url: String): Boolean = Uri.parse(url).host?.let { h -> allowed.any { h == it.trimStart('.') || h.endsWith(it) } } ?: false

    fun openOfficial(context: Context, url: String) {
        if (!isOfficial(url)) {
            Toast.makeText(context, "Only official .gov.in links open from BoloSahayak", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            CustomTabsIntent.Builder()
                .setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(0xFFFFFAF7.toInt()).build())
                .setShowTitle(true)
                .build()
                .launchUrl(context, Uri.parse(url))
        } catch (_: ActivityNotFoundException) {
            launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)), "No browser found")
        }
    }

    fun openUrl(context: Context, url: String) = launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)), "No browser found")

    fun email(context: Context, to: String, subject: String) =
        launch(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$to")).putExtra(Intent.EXTRA_SUBJECT, subject), "No email app found")

    /** A letter opened in the user's mail app with subject and body filled; they choose the bank's address and tap Send. */
    fun emailWithBody(context: Context, subject: String, body: String) = launch(
        context,
        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body),
        "No email app found",
    )

    fun copy(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
        if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
    }

    fun appSettings(context: Context) = launch(
        context,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        "Open Settings › Apps › BoloSahayak",
    )

    fun notificationSettings(context: Context) = launch(
        context,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        "Open Settings › Notifications",
    )

    /** Default digital assistant picker — lets the user bind long-press power to BoloSahayak. */
    fun assistantSettings(context: Context) {
        val tried = listOf(
            Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS"),
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in tried) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
            }
        }
    }

    /** Opens another app (we never type into it) or its Play Store page, else a web fallback. */
    fun openAppOrStore(context: Context, packageName: String, webFallback: String) {
        context.packageManager.getLaunchIntentForPackage(packageName)?.let {
            launch(context, it, "Could not open the app")
            return
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            openOfficial(context, webFallback)
        }
    }

    fun wifiSettings(context: Context) = launch(context, Intent(Settings.ACTION_WIRELESS_SETTINGS), "Open Settings › Network")

    private fun launch(context: Context, intent: Intent, fallback: String) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, fallback, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, fallback, Toast.LENGTH_SHORT).show()
        }
    }
}
