package com.bolosahayak.app.core

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlin.system.exitProcess

/**
 * Which server the app talks to, chosen at run time. Empty means the built-in default (demo mode in test builds).
 * Set by opening `bolosahayak://server?url=https://…&pin=sha256:…` (the /connect page or the QR code that
 * run_server.py prints), always after the user confirms. Stored in plain SharedPreferences so it can be read
 * synchronously when the app starts.
 */
object ServerConfig {
    data class Server(val base: String, val pin: String) {
        val apiBase: String get() = base.trimEnd('/') + "/v1/"
        val host: String get() = Uri.parse(base).host.orEmpty()
    }

    private const val PREFS = "bs_server"
    private val localHosts = setOf("10.0.2.2", "localhost", "127.0.0.1")

    fun load(context: Context): Server? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val base = p.getString("base", null) ?: return null
        return Server(base, p.getString("pin", "").orEmpty())
    }

    private fun save(context: Context, server: Server) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("base", server.base).putString("pin", server.pin).commit()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** Only https (or http to this phone/emulator host), no paths or credentials, and a well-formed pin. */
    fun parse(uri: Uri?): Server? {
        if (uri == null || uri.scheme != "bolosahayak" || uri.host != "server") return null
        val url = Uri.parse(uri.getQueryParameter("url") ?: return null)
        val host = url.host ?: return null
        val okScheme = url.scheme == "https" || (url.scheme == "http" && host in localHosts)
        if (!okScheme || url.userInfo != null || !(url.path.isNullOrEmpty() || url.path == "/")) return null
        if (!Regex("[A-Za-z0-9.-]+").matches(host)) return null
        val pin = uri.getQueryParameter("pin").orEmpty()
        if (pin.isNotEmpty() && !Regex("sha256:[A-Za-z0-9_-]{43}").matches(pin)) return null
        val port = if (url.port > 0) ":${url.port}" else ""
        return Server("${url.scheme}://$host$port", pin)
    }

    /** Handles a connect link: asks first, then saves and restarts the app on the new server. */
    fun handle(activity: Activity, intent: Intent?): Boolean {
        val server = parse(intent?.data) ?: return false
        AlertDialog.Builder(activity)
            .setTitle("Connect to this server?")
            .setMessage(
                "BoloSahayak will send your cases and voice to:\n\n${server.host}\n\n" +
                    "Only connect to a server you run yourself or trust. You can go back to demo mode in Profile › Privacy & terms.",
            )
            .setPositiveButton("Connect") { _, _ ->
                save(activity, server)
                restart(activity)
            }
            .setNegativeButton("Cancel", null)
            .show()
        return true
    }

    fun restart(activity: Activity) {
        val launch = activity.packageManager.getLaunchIntentForPackage(activity.packageName) ?: return
        activity.startActivity(Intent.makeRestartActivityTask(launch.component))
        activity.finishAffinity()
        exitProcess(0)
    }
}
