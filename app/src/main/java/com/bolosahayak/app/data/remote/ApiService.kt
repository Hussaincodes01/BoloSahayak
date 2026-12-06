package com.bolosahayak.app.data.remote

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * BoloSahayak backend (Cloud Run, asia-south1). Base URL = BuildConfig.API_BASE_URL, which ends in `/v1/`.
 * Every call carries `X-Install-Id` (anonymous) and `X-Firebase-AppCheck` (see Network.kt).
 */
interface ApiService {
    /** Token service: single-use Gemini Live ephemeral token locked to our model, prompt and tools. */
    @POST("live-token") suspend fun liveToken(@Body body: LiveTokenRequest): LiveTokenDto

    /** Agent config: versioned prompts, slot schemas, helplines and official links per language. */
    /** Post-quantum public keys, signed with ML-DSA-65; checked against the key pinned in the app. */
    @GET("keys") suspend fun keys(): PqKeysDto

    /** Sahayak's reply spoken by Gemini TTS: 24 kHz mono 16-bit WAV. */
    @POST("tts") suspend fun tts(@Body body: TtsRequestDto): okhttp3.ResponseBody

    @GET("config") suspend fun config(@Query("lang") lang: String): AgentConfigDto

    /** Case service: saved only when the user chooses to; returns an anonymous case id. */
    @POST("cases") suspend fun createCase(@Body body: CaseUpsertDto): CaseRefDto

    @PATCH("cases/{id}") suspend fun updateCase(@Path("id") id: String, @Body body: CaseUpsertDto): CaseRefDto

    @GET("cases/{id}") suspend fun getCase(@Path("id") id: String): CaseUpsertDto

    /** Deleting a case on the phone also deletes the server copy. */
    @DELETE("cases/{id}") suspend fun deleteCase(@Path("id") id: String)

    /** Document service: complaint as text and PDF in Hindi + English. */
    @POST("cases/{id}/document") suspend fun document(@Path("id") id: String, @Body body: DocumentRequest): DocumentDto

    /** Safety service: the in-app "Report this answer" flag (Play AI-generated content policy). */
    @POST("report") suspend fun report(@Body body: ReportDto)

    // ---- Optional accounts (the Figma login screens). v1 works without them via the install id. ----

    @POST("auth/otp") suspend fun requestOtp(@Body body: OtpRequestDto): OtpRequestResponse

    @POST("auth/otp/verify") suspend fun verifyOtp(@Body body: OtpVerifyDto): AuthResponse

    @POST("auth/google") suspend fun google(@Body body: GoogleSignInDto): AuthResponse

    @POST("auth/logout") suspend fun logout()

    @GET("me") suspend fun me(): UserDto

    @POST("me") suspend fun updateMe(@Body body: UpdateProfileDto): UserDto

    /** "Delete my data": wipes the server copy of every case and the account. */
    @POST("me/delete") suspend fun deleteMyData(@Body body: DeleteAccountDto)
}
