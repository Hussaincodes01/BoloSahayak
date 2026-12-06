package com.bolosahayak.app.data.fake

import com.bolosahayak.app.data.local.LocalCasesRepository
import com.bolosahayak.app.data.local.SettingsStore
import com.bolosahayak.app.data.model.Helpline
import com.bolosahayak.app.data.model.OtpTicket
import com.bolosahayak.app.data.model.UserProfile
import com.bolosahayak.app.data.repository.AuthRepository
import com.bolosahayak.app.data.repository.FeedbackRepository
import com.bolosahayak.app.data.repository.HelplineRepository
import com.bolosahayak.app.data.repository.ProfileRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/** Network-like latency so loading states are visible in the demo. */
private suspend fun latency(ms: Long = 650) = delay(ms)

class FakeProfileRepository : ProfileRepository {
    private val _profile = MutableStateFlow<UserProfile?>(null)
    override val profile: StateFlow<UserProfile?> = _profile.asStateFlow()

    fun set(user: UserProfile?) {
        _profile.value = user
    }

    override suspend fun refresh() = Unit

    override suspend fun update(name: String, phone: String, state: String, district: String): Result<UserProfile> {
        latency(500)
        val current = _profile.value ?: FakeData.demoUser
        val updated = current.copy(name = name.trim(), phone = phone.trim(), state = state.trim(), district = district.trim(), isGuest = current.isGuest && phone.isBlank())
        _profile.value = updated
        return Result.success(updated)
    }
}

class FakeAuthRepository(
    private val settings: SettingsStore,
    private val profiles: FakeProfileRepository,
    private val cases: LocalCasesRepository,
) : AuthRepository {
    override suspend fun requestOtp(phone: String): Result<OtpTicket> {
        latency()
        val digits = phone.filter(Char::isDigit)
        if (digits.length < 10) return Result.failure(IllegalArgumentException("Enter a 10-digit mobile number"))
        return Result.success(OtpTicket(requestId = "otp_${Random.nextInt(100000)}", phone = phone, resendAfterSeconds = 30))
    }

    override suspend fun verifyOtp(ticket: OtpTicket, code: String): Result<UserProfile> {
        latency(900)
        // Demo rule: any 6-digit code except 000000 works.
        if (code.length != 6 || code == "000000") return Result.failure(IllegalArgumentException("That code didn't match. Check the SMS and try again."))
        val user = FakeData.demoUser.copy(phone = ticket.phone)
        signIn(user)
        return Result.success(user)
    }

    override suspend fun signInWithGoogle(): Result<UserProfile> {
        latency(1100)
        signIn(FakeData.demoUser)
        return Result.success(FakeData.demoUser)
    }

    override suspend fun continueAsGuest(): Result<UserProfile> {
        latency(300)
        profiles.set(FakeData.guestUser)
        cases.replaceAll(emptyList())
        settings.setSignedIn(true)
        return Result.success(FakeData.guestUser)
    }

    private suspend fun signIn(user: UserProfile) {
        profiles.set(user)
        if (cases.cases.value.isEmpty()) cases.replaceAll(FakeData.seedCases())
        settings.setAuthToken("demo-token")
        settings.setSignedIn(true)
    }

    override suspend fun signOut() {
        profiles.set(null)
        settings.setAuthToken(null)
        settings.setSignedIn(false)
    }

    override suspend fun deleteAccount(reason: String?): Result<Unit> {
        latency(1200)
        cases.clearAll()
        profiles.set(null)
        settings.clear()
        return Result.success(Unit)
    }
}

class FakeHelplineRepository : HelplineRepository {
    override suspend fun helplines(): List<Helpline> = FakeData.helplines
}

class FakeFeedbackRepository : FeedbackRepository {
    override suspend fun reportAnswer(answer: String, reasonId: String, comment: String): Result<Unit> {
        // Production: POST /v1/report via RemoteFeedbackRepository.
        latency(700)
        return Result.success(Unit)
    }
}
