package com.bolosahayak.app.di

import android.content.Context
import com.bolosahayak.app.BuildConfig
import com.bolosahayak.app.data.device.ConnectivityObserver
import com.bolosahayak.app.data.fake.FakeAssistantRepository
import com.bolosahayak.app.data.fake.FakeAuthRepository
import com.bolosahayak.app.data.fake.FakeData
import com.bolosahayak.app.data.fake.FakeFeedbackRepository
import com.bolosahayak.app.data.fake.FakeHelplineRepository
import com.bolosahayak.app.data.fake.FakeProfileRepository
import com.bolosahayak.app.data.device.Notifications
import com.bolosahayak.app.data.local.LocalCasesRepository
import com.bolosahayak.app.data.local.SettingsStore
import com.bolosahayak.app.data.remote.Network
import com.bolosahayak.app.data.remote.ProxyAssistantRepository
import com.bolosahayak.app.data.remote.RemoteAuthRepository
import com.bolosahayak.app.data.remote.RemoteCaseSync
import com.bolosahayak.app.data.remote.RemoteFeedbackRepository
import com.bolosahayak.app.data.remote.RemoteHelplineRepository
import com.bolosahayak.app.data.remote.RemoteProfileRepository
import com.bolosahayak.app.data.remote.TokenHolder
import com.bolosahayak.app.data.repository.AssistantRepository
import com.bolosahayak.app.data.repository.AuthRepository
import com.bolosahayak.app.data.repository.CasesRepository
import com.bolosahayak.app.data.repository.FeedbackRepository
import com.bolosahayak.app.data.repository.HelplineRepository
import com.bolosahayak.app.data.repository.ProfileRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Hand-rolled dependency container. Flip BuildConfig.USE_FAKE_BACKEND to false to talk to
 * the real API — no screen or ViewModel changes needed.
 */
object ServiceLocator {
    lateinit var appContext: Context
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var settings: SettingsStore
        private set
    lateinit var auth: AuthRepository
        private set
    lateinit var profile: ProfileRepository
        private set
    lateinit var cases: CasesRepository
        private set
    lateinit var helplines: HelplineRepository
        private set
    lateinit var assistant: AssistantRepository
        private set
    lateinit var feedback: FeedbackRepository
        private set

    /** Sahayak's Gemini speaking voice, when the connected server offers it; null = the phone's own voice. */
    @Volatile var cloudVoice: com.bolosahayak.app.data.remote.CloudVoice? = null
        private set
    lateinit var connectivity: ConnectivityObserver
        private set

    private lateinit var profileCache: com.bolosahayak.app.data.local.ProfileCache

    private suspend fun persistProfile() {
        profile.profile.collect { profileCache.save(it) }
    }

    /** The server chosen at run time (connect link), or null for the build's default. */
    var server: com.bolosahayak.app.core.ServerConfig.Server? = null
        private set

    fun init(
        context: Context,
        useFake: Boolean = BuildConfig.USE_FAKE_BACKEND && com.bolosahayak.app.core.ServerConfig.load(context) == null,
    ) {
        appContext = context.applicationContext
        server = if (useFake) null else com.bolosahayak.app.core.ServerConfig.load(appContext)
        val baseUrl = server?.apiBase ?: BuildConfig.API_BASE_URL
        val pqPin = server?.pin ?: BuildConfig.PQ_SIGNING_KEY
        profileCache = com.bolosahayak.app.data.local.ProfileCache(appContext)
        settings = SettingsStore(appContext)
        connectivity = ConnectivityObserver(appContext)
        Notifications.ensureChannels(appContext)
        if (useFake) {
            val profiles = FakeProfileRepository()
            val caseRepo = LocalCasesRepository(appContext, sync = null)
            profile = profiles
            cases = caseRepo
            auth = FakeAuthRepository(settings, profiles, caseRepo)
            helplines = FakeHelplineRepository()
            assistant = FakeAssistantRepository()
            feedback = FakeFeedbackRepository()
            // Restore the user (with any profile edits) after a restart.
            appScope.launch {
                val s = settings.current()
                if (s.signedIn) profiles.set(profileCache.load() ?: if (s.authToken == null) FakeData.guestUser else FakeData.demoUser)
                launch { persistProfile() }
            }
        } else {
            val tokens = TokenHolder().apply { installIdLoader = { settings.installId() } }
            val client = Network.client(tokens)
            val api = Network.api(client, baseUrl)
            val profiles = RemoteProfileRepository(api, tokens)
            val caseRepo = LocalCasesRepository(appContext, sync = RemoteCaseSync(api, settings, com.bolosahayak.app.data.remote.PqKeyStore(api, pqPin)))
            profile = profiles
            cases = caseRepo
            auth = RemoteAuthRepository(api, tokens, settings, profiles, caseRepo)
            helplines = RemoteHelplineRepository(api, settings)
            val proxy = ProxyAssistantRepository(client, baseUrl)
            assistant = proxy
            feedback = RemoteFeedbackRepository(api)
            appScope.launch {
                tokens.installId = settings.installId()
                tokens.token = settings.current().authToken
                if (settings.current().signedIn) profiles.set(profileCache.load() ?: FakeData.guestUser)
                launch { persistProfile() }
                // Cases saved offline go up as soon as the phone is online again.
                launch { connectivity.online.collect { online -> if (online) caseRepo.refresh() } }
                profiles.refresh()
                // Natural voice is used only when the server says it can run it.
                runCatching { api.config(settings.current().language.tag.substringBefore('-')) }.onSuccess {
                    proxy.liveVoice = it.liveVoice
                    proxy.liveMode = it.liveMode
                    if (it.ttsVoice) cloudVoice = com.bolosahayak.app.data.remote.CloudVoice(api)
                }
            }
        }
    }
}
