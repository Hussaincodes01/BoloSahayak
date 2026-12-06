package com.bolosahayak.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bolosahayak.app.data.model.Language
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "bolosahayak_settings")

enum class VoiceGender { Female, Male }

data class AppSettings(
    val onboarded: Boolean = false,
    val signedIn: Boolean = false,
    val language: Language = Language.Hindi,
    val voiceGender: VoiceGender = VoiceGender.Female,
    val speechRate: Float = 1f,
    val readAloud: Boolean = true,
    val reminders: Boolean = true,
    val powerButton: Boolean = false,
    /** Save-data mode: shorter replies, no voice read-aloud streaming, text fallback channel. */
    val saveData: Boolean = false,
    /** Read PNR / UTR / phone numbers one digit at a time (38). */
    val readDigits: Boolean = true,
    /** Fill village and district from the profile in crop claims (37). */
    val useDistrict: Boolean = true,
    val authToken: String? = null,
)

/** Small key-value store for app state that must survive restarts. */
class SettingsStore(private val context: Context) {
    private object Keys {
        val Onboarded = booleanPreferencesKey("onboarded")
        val SignedIn = booleanPreferencesKey("signed_in")
        val Language = stringPreferencesKey("language")
        val Gender = stringPreferencesKey("voice_gender")
        val Rate = floatPreferencesKey("speech_rate")
        val ReadAloud = booleanPreferencesKey("read_aloud")
        val Reminders = booleanPreferencesKey("reminders")
        val PowerButton = booleanPreferencesKey("power_button")
        val SaveData = booleanPreferencesKey("save_data")
        val ReadDigits = booleanPreferencesKey("read_digits")
        val UseDistrict = booleanPreferencesKey("use_district")
        val Token = stringPreferencesKey("auth_token")
        val InstallId = stringPreferencesKey("install_id")
    }

    /** Anonymous install id sent with every backend call (no login needed in v1). */
    suspend fun installId(): String {
        context.dataStore.data.first()[Keys.InstallId]?.let { return it }
        // DataStore runs edits one at a time, so two callers racing here still end up with the same id.
        var id = ""
        context.dataStore.edit { prefs -> id = prefs[Keys.InstallId] ?: java.util.UUID.randomUUID().toString().also { prefs[Keys.InstallId] = it } }
        return id
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    private fun Preferences.toSettings() = AppSettings(
        onboarded = this[Keys.Onboarded] ?: false,
        signedIn = this[Keys.SignedIn] ?: false,
        language = this[Keys.Language]?.let { runCatching { Language.valueOf(it) }.getOrNull() } ?: Language.Hindi,
        voiceGender = this[Keys.Gender]?.let { runCatching { VoiceGender.valueOf(it) }.getOrNull() } ?: VoiceGender.Female,
        speechRate = this[Keys.Rate] ?: 1f,
        readAloud = this[Keys.ReadAloud] ?: true,
        reminders = this[Keys.Reminders] ?: true,
        powerButton = this[Keys.PowerButton] ?: false,
        saveData = this[Keys.SaveData] ?: false,
        readDigits = this[Keys.ReadDigits] ?: true,
        useDistrict = this[Keys.UseDistrict] ?: true,
        authToken = this[Keys.Token],
    )

    suspend fun setOnboarded(value: Boolean) = context.dataStore.edit { it[Keys.Onboarded] = value }
    suspend fun setSignedIn(value: Boolean) = context.dataStore.edit { it[Keys.SignedIn] = value }
    suspend fun setLanguage(value: Language) = context.dataStore.edit { it[Keys.Language] = value.name }
    suspend fun setVoiceGender(value: VoiceGender) = context.dataStore.edit { it[Keys.Gender] = value.name }
    suspend fun setSpeechRate(value: Float) = context.dataStore.edit { it[Keys.Rate] = value }
    suspend fun setReadAloud(value: Boolean) = context.dataStore.edit { it[Keys.ReadAloud] = value }
    suspend fun setReminders(value: Boolean) = context.dataStore.edit { it[Keys.Reminders] = value }
    suspend fun setPowerButton(value: Boolean) = context.dataStore.edit { it[Keys.PowerButton] = value }
    suspend fun setReadDigits(value: Boolean) = context.dataStore.edit { it[Keys.ReadDigits] = value }
    suspend fun setUseDistrict(value: Boolean) = context.dataStore.edit { it[Keys.UseDistrict] = value }
    suspend fun setSaveData(value: Boolean) = context.dataStore.edit { it[Keys.SaveData] = value }
    suspend fun setAuthToken(value: String?) = context.dataStore.edit {
        if (value == null) it.remove(Keys.Token) else it[Keys.Token] = value
    }

    /** Wipes everything (account deletion) but keeps the anonymous install id. */
    suspend fun clear() = context.dataStore.edit { prefs ->
        val id = prefs[Keys.InstallId]
        prefs.clear()
        if (id != null) prefs[Keys.InstallId] = id
    }
}
