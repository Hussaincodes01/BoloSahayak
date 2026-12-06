package com.bolosahayak.app.data.local

import android.content.Context
import com.bolosahayak.app.data.model.UserProfile
import com.bolosahayak.app.data.remote.Network
import java.io.File

/** Keeps the signed-in profile on the phone so edits (37) survive a restart. */
class ProfileCache(context: Context) {
    private val file = File(context.filesDir, "profile.json")

    fun load(): UserProfile? = runCatching {
        if (file.exists()) Network.json.decodeFromString(UserProfile.serializer(), file.readText()) else null
    }.getOrNull()

    fun save(profile: UserProfile?) {
        runCatching { if (profile == null) file.delete() else file.writeText(Network.json.encodeToString(UserProfile.serializer(), profile)) }
    }
}
