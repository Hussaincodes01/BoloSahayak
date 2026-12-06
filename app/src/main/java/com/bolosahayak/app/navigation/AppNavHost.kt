package com.bolosahayak.app.navigation

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.bolosahayak.app.core.designsystem.components.MainTab
import com.bolosahayak.app.core.designsystem.theme.BsBrushes
import com.bolosahayak.app.data.device.Intents
import com.bolosahayak.app.data.device.Notifications
import com.bolosahayak.app.data.local.AppSettings
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.CaseStatus
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.data.model.OtpTicket
import com.bolosahayak.app.data.model.Topic
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.assistant.ChatScreen
import com.bolosahayak.app.feature.assistant.ConnectingScreen
import com.bolosahayak.app.feature.assistant.ListeningScreen
import com.bolosahayak.app.feature.assistant.OfflineScreen
import com.bolosahayak.app.feature.assistant.Sessions
import com.bolosahayak.app.feature.assistant.TypeStartScreen
import com.bolosahayak.app.feature.assistant.VoiceErrorScreen
import com.bolosahayak.app.feature.cases.CaseDetailScreen
import com.bolosahayak.app.feature.common.hasMic
import com.bolosahayak.app.feature.common.hoursLeft
import com.bolosahayak.app.feature.handoff.AllDoneScreen
import com.bolosahayak.app.feature.handoff.ComplaintReviewScreen
import com.bolosahayak.app.feature.handoff.CropDeadlineScreen
import com.bolosahayak.app.feature.handoff.CropPhotosScreen
import com.bolosahayak.app.feature.handoff.PdfPreviewScreen
import com.bolosahayak.app.feature.handoff.RailSmsScreen
import com.bolosahayak.app.feature.handoff.WebFormScreen
import com.bolosahayak.app.feature.home.HomeActions
import com.bolosahayak.app.feature.onboarding.BeforeWeTalkScreen
import com.bolosahayak.app.feature.onboarding.ChooseLanguageScreen
import com.bolosahayak.app.feature.onboarding.LoginScreen
import com.bolosahayak.app.feature.onboarding.SplashScreen
import com.bolosahayak.app.feature.onboarding.VerifyOtpScreen
import com.bolosahayak.app.feature.profile.AccountDeletedScreen
import com.bolosahayak.app.feature.profile.DeleteAccountScreen
import com.bolosahayak.app.feature.profile.EditProfileScreen
import com.bolosahayak.app.feature.profile.NotificationPermissionScreen
import com.bolosahayak.app.feature.profile.PowerButtonScreen
import com.bolosahayak.app.feature.profile.PrivacyScreen
import com.bolosahayak.app.feature.profile.ProfileActions
import com.bolosahayak.app.feature.profile.VoiceLanguageScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/* ---------------------------------------------------------------- transitions */

private const val DURATION = 320

private fun push(): AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    slideInHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(DURATION))
}

private fun pushExit(): AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    slideOutHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { -it / 8 } + fadeOut(tween(DURATION / 2))
}

private fun popEnter(): AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    slideInHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { -it / 8 } + fadeIn(tween(DURATION))
}

private fun popExit(): AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    slideOutHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { it / 4 } + fadeOut(tween(DURATION / 2))
}

/** Voice and result screens rise from the bottom like a sheet. */
private fun rise(): AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    slideInVertically(tween(DURATION + 60, easing = FastOutSlowInEasing)) { it / 6 } + fadeIn(tween(DURATION)) + scaleIn(tween(DURATION + 60), initialScale = 0.96f)
}

private fun sink(): AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    slideOutVertically(tween(DURATION)) { it / 6 } + fadeOut(tween(DURATION - 80)) + scaleOut(tween(DURATION), targetScale = 0.96f)
}

private inline fun <reified T : Any> NavGraphBuilder.screen(noinline content: @Composable (NavBackStackEntry) -> Unit) =
    composable<T>(enterTransition = push(), exitTransition = pushExit(), popEnterTransition = popEnter(), popExitTransition = popExit()) { content(it) }

private inline fun <reified T : Any> NavGraphBuilder.modal(noinline content: @Composable (NavBackStackEntry) -> Unit) =
    composable<T>(enterTransition = rise(), exitTransition = { fadeOut(tween(DURATION / 2)) }, popEnterTransition = { fadeIn(tween(DURATION)) }, popExitTransition = sink()) { content(it) }

/* ---------------------------------------------------------------- helpers */

private fun NavHostController.toMain(tab: MainTab = MainTab.Home) = navigate(MainRoute(tab.name)) {
    popUpTo(0) { inclusive = true }
    launchSingleTop = true
}

/** Opens a saved case where it is most useful: the live crop deadline, or the case detail. */
private fun NavHostController.openCase(c: CaseItem) {
    val d = c.deadlineAt
    if (c.type == CaseType.Crop && c.status == CaseStatus.ActionNeeded && d != null && hoursLeft(d) > 0) navigate(CropDeadlineRoute(c.id))
    else navigate(CaseDetailRoute(c.id))
}

private fun topicOf(name: String?): Topic? = name?.let { runCatching { Topic.valueOf(it) }.getOrNull() }

/* ---------------------------------------------------------------- graph */

@Composable
fun AppNavHost(nav: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    // Navigation must run on the main thread, also after a suspending DataStore read.
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val settings by ServiceLocator.settings.settings.collectAsState(initial = null)

    // One RECORD_AUDIO launcher for the whole app; [micThen] decides what happens next.
    var micThen by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micThen?.invoke(granted)
        micThen = null
    }
    fun withMic(then: (Boolean) -> Unit) {
        if (context.hasMic()) then(true) else {
            micThen = then
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun startTalking() = withMic { granted -> if (granted) nav.navigate(ConnectingRoute()) else nav.navigate(TypeRoute(micDenied = true)) }
    fun startTopic(t: Topic, opening: String? = null) = nav.navigate(ConnectingRoute(t.name, opening))

    fun afterSignIn() = scope.launch {
        if (ServiceLocator.settings.current().onboarded) nav.toMain()
        else nav.navigate(LanguageRoute(onboarding = true)) { popUpTo(0) { inclusive = true } }
    }

    // Assistant gesture, shortcuts, shared SMS and notification taps, once the user is past onboarding.
    val pending by LaunchRequests.pending.collectAsState()
    val entry by nav.currentBackStackEntryAsState()
    val onMain = entry?.destination?.route?.contains("MainRoute") == true
    LaunchedEffect(pending, onMain, settings?.onboarded) {
        val request = pending ?: return@LaunchedEffect
        if (settings?.onboarded != true || !onMain) return@LaunchedEffect
        LaunchRequests.pending.value = null
        when (request) {
            LaunchRequest.Listen -> startTalking()
            is LaunchRequest.StartTopic -> startTopic(request.topic)
            is LaunchRequest.SharedText -> {
                val t = ServiceLocator.assistant.classify(request.text)
                nav.navigate(ChatRoute((if (t == Topic.General) Topic.Fraud else t).name, "Mujhe yeh message aaya hai: ${request.text}", typing = true))
            }
            is LaunchRequest.OpenCase -> ServiceLocator.cases.cases.value.firstOrNull { it.id == request.caseId }?.let { nav.openCase(it) }
        }
    }

    val homeActions = HomeActions(
        onSpeak = ::startTalking,
        onType = { nav.navigate(TypeRoute()) },
        onTopic = { startTopic(it) },
        onCases = { nav.toMain(MainTab.Cases) },
        onHelplines = { nav.toMain(MainTab.Helplines) },
        onProfile = { nav.toMain(MainTab.Profile) },
        onVoiceSettings = { nav.navigate(VoiceLanguageRoute) },
        onOpenCase = { nav.openCase(it) },
        onNotificationSettings = {
            if (Notifications.canPost(context)) Intents.notificationSettings(context) else nav.navigate(NotificationPermissionRoute())
        },
    )
    val profileActions = ProfileActions(
        onEdit = { nav.navigate(EditProfileRoute) },
        onVoiceLanguage = { nav.navigate(VoiceLanguageRoute) },
        onPowerButton = { nav.navigate(PowerButtonRoute) },
        onNotificationPermission = { nav.navigate(NotificationPermissionRoute()) },
        onPrivacy = { nav.navigate(PrivacyRoute) },
        onDelete = { nav.navigate(DeleteAccountRoute) },
        onSignIn = { nav.navigate(LoginRoute) },
        onSignedOut = { nav.navigate(LoginRoute) { popUpTo(0) { inclusive = true } } },
    )

    NavHost(
        navController = nav,
        startDestination = SplashRoute,
        modifier = Modifier.fillMaxSize().background(BsBrushes.PageGradient),
    ) {
        // 00 Splash → 01 Login / 03 Language / 05 Home
        composable<SplashRoute>(exitTransition = { fadeOut(tween(400)) }) {
            SplashScreen(onFinished = {
                scope.launch {
                    val s = ServiceLocator.settings.current()
                    when {
                        s.onboarded -> nav.toMain()
                        s.signedIn -> nav.navigate(LanguageRoute(onboarding = true)) { popUpTo(0) { inclusive = true } }
                        else -> nav.navigate(LoginRoute) { popUpTo(0) { inclusive = true } }
                    }
                }
            })
        }
        composable<LoginRoute>(enterTransition = { fadeIn(tween(500)) + scaleIn(tween(500), initialScale = 0.98f) }, exitTransition = pushExit(), popEnterTransition = popEnter(), popExitTransition = popExit()) {
            LoginScreen(
                onOtpSent = { t -> nav.navigate(VerifyOtpRoute(t.phone, t.requestId, t.resendAfterSeconds)) },
                onSignedIn = { afterSignIn() },
                onOpenPrivacy = { nav.navigate(PrivacyRoute) },
            )
        }
        screen<VerifyOtpRoute> { e ->
            val r = e.toRoute<VerifyOtpRoute>()
            VerifyOtpScreen(OtpTicket(r.requestId, r.phone, r.resendAfter), onBack = { nav.popBackStack() }, onVerified = { afterSignIn() })
        }
        screen<LanguageRoute> { e ->
            val onboarding = e.toRoute<LanguageRoute>().onboarding
            ChooseLanguageScreen(
                onBack = if (onboarding) null else ({ nav.popBackStack() }),
                onContinue = { if (onboarding) nav.navigate(BeforeWeTalkRoute) else nav.popBackStack() },
            )
        }
        screen<BeforeWeTalkRoute> {
            BeforeWeTalkScreen(
                onAllowMic = { withMic { nav.navigate(NotificationPermissionRoute(onboarding = true)) } },
                onReadPrivacy = { nav.navigate(PrivacyRoute) },
            )
        }
        screen<NotificationPermissionRoute> { e ->
            val onboarding = e.toRoute<NotificationPermissionRoute>().onboarding
            NotificationPermissionScreen(onDone = {
                if (onboarding) scope.launch {
                    ServiceLocator.settings.setOnboarded(true)
                    nav.toMain()
                } else nav.popBackStack()
            })
        }

        // 05 · 13 · 15 · 16 tabs
        composable<MainRoute>(
            enterTransition = { fadeIn(tween(450)) + scaleIn(tween(450), initialScale = 0.97f) },
            exitTransition = pushExit(),
            popEnterTransition = popEnter(),
            popExitTransition = { fadeOut(tween(200)) },
        ) { e ->
            val initial = runCatching { MainTab.valueOf(e.toRoute<MainRoute>().tab) }.getOrDefault(MainTab.Home)
            var tab by androidx.compose.runtime.saveable.rememberSaveable(initial) { mutableStateOf(initial) }
            MainTabs(tab, { tab = it }, homeActions, profileActions, onOpenCase = { nav.openCase(it) })
        }

        // 33 → 06 → 07/24/25
        modal<ConnectingRoute> { e ->
            val r = e.toRoute<ConnectingRoute>()
            ConnectingScreen(
                onClose = { nav.popBackStack() },
                onReady = {
                    val next: Any = if (r.topic == null) ListeningRoute() else ChatRoute(r.topic, r.opening)
                    nav.navigate(next) { popUpTo<ConnectingRoute> { inclusive = true } }
                },
                onOffline = { nav.navigate(OfflineRoute(r.topic)) { popUpTo<ConnectingRoute> { inclusive = true } } },
            )
        }
        modal<OfflineRoute> { e ->
            val topic = e.toRoute<OfflineRoute>().topic
            OfflineScreen(
                onClose = { nav.popBackStack() },
                onRetry = { nav.navigate(ConnectingRoute(topic)) { popUpTo<OfflineRoute> { inclusive = true } } },
                onBasicVoice = {
                    withMic { granted ->
                        val next: Any = if (granted) ListeningRoute(topic) else TypeRoute(micDenied = true)
                        nav.navigate(next) { popUpTo<OfflineRoute> { inclusive = true } }
                    }
                },
            )
        }
        modal<ListeningRoute> { e ->
            val hint = topicOf(e.toRoute<ListeningRoute>().topic)
            ListeningScreen(
                topicHint = hint,
                onClose = { nav.popBackStack() },
                onKeyboard = { nav.navigate(TypeRoute()) { popUpTo<ListeningRoute> { inclusive = true } } },
                onHeard = { t, text -> nav.navigate(ChatRoute(t.name, text)) { popUpTo<ListeningRoute> { inclusive = true } } },
                onSecret = { text ->
                    val t = ServiceLocator.assistant.classify(text).let { if (it == Topic.General) Topic.Fraud else it }
                    nav.navigate(ChatRoute(t.name, text)) { popUpTo<ListeningRoute> { inclusive = true } }
                },
                onError = { reason -> nav.navigate(VoiceErrorRoute(reason)) { popUpTo<ListeningRoute> { inclusive = true } } },
                onMicDenied = { nav.navigate(TypeRoute(micDenied = true)) { popUpTo<ListeningRoute> { inclusive = true } } },
            )
        }
        modal<VoiceErrorRoute> { e ->
            VoiceErrorScreen(
                reason = e.toRoute<VoiceErrorRoute>().reason,
                onClose = { nav.popBackStack() },
                onRetry = { nav.navigate(ListeningRoute()) { popUpTo<VoiceErrorRoute> { inclusive = true } } },
                onType = { nav.navigate(TypeRoute()) { popUpTo<VoiceErrorRoute> { inclusive = true } } },
            )
        }
        screen<TypeRoute> { e ->
            TypeStartScreen(
                micDenied = e.toRoute<TypeRoute>().micDenied,
                onBack = { nav.popBackStack() },
                onStart = { t, text -> nav.navigate(ChatRoute((if (t == Topic.General) Topic.Fraud else t).name, text, typing = true)) { popUpTo<TypeRoute> { inclusive = true } } },
                onTalk = { nav.navigate(ConnectingRoute()) { popUpTo<TypeRoute> { inclusive = true } } },
            )
        }
        screen<ChatRoute> { e ->
            val r = e.toRoute<ChatRoute>()
            val topic = topicOf(r.topic) ?: Topic.Fraud
            ChatScreen(
                topic = topic,
                opening = r.opening,
                resume = r.resume,
                typing = r.typing,
                onBack = { nav.popBackStack() },
                onClose = { nav.toMain() },
                onReview = { t ->
                    when (t) {
                        Topic.Crop -> nav.navigate(CropPhotosRoute())
                        Topic.Rail -> nav.navigate(RailSmsRoute)
                        else -> nav.navigate(ComplaintReviewRoute)
                    }
                },
                onMicDenied = { Toast.makeText(context, "Mic is off. You can type, or allow the mic in Settings.", Toast.LENGTH_LONG).show() },
                onPhotos = { nav.navigate(CropPhotosRoute()) },
            )
        }

        // Hand-offs: 09 → 10 → 30 · 11 → 30 · 27 → 12 → 30
        screen<ComplaintReviewRoute> {
            ComplaintReviewScreen(onBack = { nav.popBackStack() }, onFillOnline = { nav.navigate(WebFormRoute) })
        }
        screen<WebFormRoute> {
            WebFormScreen(
                onClose = { nav.popBackStack() },
                onSubmitted = { id -> nav.navigate(AllDoneRoute(id)) { popUpTo<MainRoute>() } },
            )
        }
        screen<RailSmsRoute> {
            RailSmsScreen(
                onBack = { nav.popBackStack() },
                onClose = { Sessions.end(); nav.toMain() },
                onSent = { id -> nav.navigate(AllDoneRoute(id)) { popUpTo<MainRoute>() } },
            )
        }
        screen<CropPhotosRoute> { e ->
            val caseId = e.toRoute<CropPhotosRoute>().caseId
            CropPhotosScreen(
                caseId = caseId,
                onBack = { nav.popBackStack() },
                onClose = { if (caseId != null) nav.popBackStack() else { Sessions.end(); nav.toMain() } },
                onDone = { id -> if (caseId != null) nav.popBackStack() else nav.navigate(CropDeadlineRoute(id)) { popUpTo<MainRoute>() } },
            )
        }
        screen<CropDeadlineRoute> { e ->
            val id = e.toRoute<CropDeadlineRoute>().caseId
            CropDeadlineScreen(
                caseId = id,
                onBack = { nav.popBackStack() },
                onClose = { nav.toMain() },
                onPhotos = { nav.navigate(CropPhotosRoute(id)) },
                onCalled = { nav.navigate(AllDoneRoute(id)) { popUpTo<MainRoute>() } },
            )
        }
        modal<AllDoneRoute> { e ->
            val id = e.toRoute<AllDoneRoute>().caseId
            AllDoneScreen(
                caseId = id,
                onViewCase = { nav.navigate(CaseDetailRoute(id)) { popUpTo<MainRoute>() } },
                onHome = { nav.toMain() },
            )
        }

        // Cases
        screen<CaseDetailRoute> { e ->
            CaseDetailScreen(
                caseId = e.toRoute<CaseDetailRoute>().caseId,
                onBack = { if (!nav.popBackStack()) nav.toMain(MainTab.Cases) },
                onFinishCropClaim = { nav.navigate(CropDeadlineRoute(it)) },
                onPdf = { nav.navigate(PdfPreviewRoute(it)) },
                onContinue = { startTopic(it) },
            )
        }
        screen<PdfPreviewRoute> { e -> PdfPreviewScreen(e.toRoute<PdfPreviewRoute>().caseId, onBack = { nav.popBackStack() }) }

        // Profile & settings
        screen<EditProfileRoute> { EditProfileScreen(onBack = { nav.popBackStack() }, onSignIn = { nav.navigate(LoginRoute) }) }
        screen<VoiceLanguageRoute> { VoiceLanguageScreen(onBack = { nav.popBackStack() }) }
        screen<PowerButtonRoute> { PowerButtonScreen(onBack = { nav.popBackStack() }) }
        screen<PrivacyRoute> { PrivacyScreen(onBack = { nav.popBackStack() }) }
        screen<DeleteAccountRoute> {
            DeleteAccountScreen(onBack = { nav.popBackStack() }, onDeleted = { nav.navigate(AccountDeletedRoute) { popUpTo(0) { inclusive = true } } })
        }
        modal<AccountDeletedRoute> { AccountDeletedScreen(onContinueAsGuest = { nav.toMain() }) }
    }
}
