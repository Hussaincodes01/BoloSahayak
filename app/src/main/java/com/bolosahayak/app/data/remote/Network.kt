package com.bolosahayak.app.data.remote

import com.bolosahayak.app.BuildConfig
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/** Request identity kept in memory; persisted copies live in SettingsStore. */
class TokenHolder {
    /** Optional account token (only when the user logged in). */
    @Volatile var token: String? = null

    /** Anonymous install id: enough to sync cases and receive reminders. */
    @Volatile var installId: String? = null

    /**
     * Loads the install id when the first request goes out. Without it, calls made right after launch
     * (config, the voice socket) went out before ServiceLocator had read DataStore, and the server
     * rejected them with 400 "Missing X-Install-Id".
     */
    @Volatile var installIdLoader: (suspend () -> String)? = null

    fun installIdBlocking(): String? = installId ?: installIdLoader?.let { load ->
        synchronized(this) { installId ?: kotlinx.coroutines.runBlocking { load() }.also { installId = it } }
    }

    /** Firebase App Check token (Play Integrity). Plug the App Check SDK in here. */
    @Volatile var appCheck: (() -> String?)? = null
}

object Network {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun client(tokens: TokenHolder): OkHttpClient {
        val auth = Interceptor { chain ->
            val req = chain.request().newBuilder()
            tokens.token?.let { req.header("Authorization", "Bearer $it") }
            tokens.installIdBlocking()?.let { req.header("X-Install-Id", it) }  // OkHttp thread, never main
            tokens.appCheck?.invoke()?.let { req.header("X-Firebase-AppCheck", it) }
            req.header("Accept-Language", "hi-IN, en-IN")
            chain.proceed(req.build())
        }
        return OkHttpClient.Builder()
            .addInterceptor(auth)
            .apply {
                // Debug only, headers only: bodies carry OTP codes and case details; tokens are redacted.
                if (BuildConfig.DEBUG) addInterceptor(HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.HEADERS
                    redactHeader("Authorization")
                    redactHeader("X-Firebase-AppCheck")
                })
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    fun api(client: OkHttpClient, baseUrl: String = BuildConfig.API_BASE_URL): ApiService = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(ApiService::class.java)
}
