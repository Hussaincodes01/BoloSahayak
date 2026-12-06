package com.bolosahayak.app.navigation

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bolosahayak.app.MainActivity
import com.bolosahayak.app.data.model.CaseField
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.di.ServiceLocator
import com.bolosahayak.app.feature.handoff.PhotoStore
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Clicks through the app the way a person would and saves a screenshot of every screen to
 * app/build/outputs/roborazzi/tour/. Run with: ./gradlew :app:testDebugUnitTest --tests '*NavigationTourTest*'
 */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class NavigationTourTest {
    @get:Rule val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private var shot = 0

    @Before fun reset() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        runBlocking {
            ServiceLocator.settings.clear()
            ServiceLocator.cases.clearAll()
        }
        PhotoStore.clear()
        setOnline(true)
    }

    private fun setOnline(online: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val caps = ShadowNetworkCapabilities.newInstance()
        if (online) shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    @After fun close() {
        scenario?.close()
    }

    private fun launch(onboarded: Boolean) {
        if (onboarded) runBlocking {
            ServiceLocator.auth.continueAsGuest()
            ServiceLocator.settings.setOnboarded(true)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    private fun snap(flow: String, name: String) {
        repeat(10) { tick() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(700)
        captureScreenRoboImage("build/outputs/roborazzi/tour/$flow-${"%02d".format(++shot)}-$name.png")
    }

    /** Robolectric's main looper only moves when told to; let main-thread delays run while we wait. */
    private fun tick() = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(40))

    private fun waitFor(matcher: SemanticsMatcher, timeout: Long = 15_000) = try {
        compose.waitUntil(timeout) { tick(); compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: Throwable) {
        // Show what is on screen instead, so a failure says where the flow went.
        val roots = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes()
        roots.indices.forEach { i -> println(compose.onAllNodes(androidx.compose.ui.test.isRoot())[i].printToString()) }
        throw AssertionError("Never saw ${matcher.description}", e)
    }

    private fun node(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        waitFor(matcher)
        return compose.onAllNodes(matcher)[0]
    }

    private fun tap(matcher: SemanticsMatcher) {
        val n = node(matcher)
        runCatching { n.performScrollTo() }
        n.performClick()
        compose.waitForIdle()
    }

    private fun tapText(text: String, substring: Boolean = false) = tap(hasText(text, substring = substring))
    private fun tapDesc(desc: String) = tap(hasContentDescription(desc))
    private fun see(text: String, substring: Boolean = true, timeout: Long = 15_000) = waitFor(hasText(text, substring = substring), timeout)
    private fun back() = scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }.also { compose.waitForIdle() }

    @Test fun onboardingAsGuest() {
        launch(onboarded = false)
        see("Skip, use without an account"); snap("onboarding", "login")
        tapText("Skip, use without an account")
        see("Continue", substring = false); snap("onboarding", "language")
        tapText("Continue")
        see("Allow microphone"); snap("onboarding", "before-we-talk")
        tapText("Allow microphone")
        see("Allow notifications"); snap("onboarding", "notifications")
        tapText("Not now")
        see("Aapka Sahayak"); snap("onboarding", "home")
    }

    @Test fun phoneLogin() {
        launch(onboarded = false)
        see("Get OTP")
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.EditableText))[0].performTextInput("9876543210")
        snap("login", "phone")
        tapText("Get OTP")
        see("Enter the 6-digit code"); snap("login", "otp")
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.EditableText))[0].performTextInput("123456")
        tapText("Verify and continue")
        see("Continue", substring = false, timeout = 20_000); snap("login", "after-verify-language")
    }

    @Test fun tabsAndSettings() {
        launch(onboarded = true)
        see("Aapka Sahayak"); snap("tabs", "home")
        tapDesc("Cases tab"); see("Start talking"); snap("tabs", "cases-empty")
        tapDesc("Helplines tab"); see("1930"); snap("tabs", "helplines")
        tapDesc("Profile tab"); see("Sign in with phone number"); snap("tabs", "profile")
        tapText("Voice speed", substring = true)
        snap("tabs", "voice-language")
        back()
        see("Sign in with phone number")
        back(); see("Aapka Sahayak")
        tapDesc("Voice and language settings"); snap("tabs", "voice-language-from-home")
        back(); see("Aapka Sahayak")
        tapDesc("Reminders"); snap("tabs", "reminders-sheet")
    }

    @Test fun fraudByTyping() {
        launch(onboarded = true)
        see("Aapka Sahayak")
        tapText("Bolo… 'mere paise kat gaye'")
        see("Typing mode"); snap("fraud", "type")
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.EditableText))[0]
            .performTextInput("Kal raat PhonePe se 5000 rupaye kat gaye")
        tapDesc("Send")
        see("UTR", timeout = 20_000); snap("fraud", "chat-opening")
        repeat(6) {
            if (compose.onAllNodes(hasText("Check your complaint")).fetchSemanticsNodes().isNotEmpty()) return@repeat
            tapDesc("Speak")
            compose.waitUntil(20_000) { compose.onAllNodes(hasContentDescription("Speak")).fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(2500)
            compose.waitForIdle()
        }
        see("Check your complaint", timeout = 30_000); snap("fraud", "chat-done")
        tapText("Check your complaint")
        see("Fill it on cybercrime.gov.in"); snap("fraud", "review")
        tapText("Fill it on cybercrime.gov.in")
        see("I tapped Submit"); snap("fraud", "web-form")
        tapText("I tapped Submit")
        see("View case", timeout = 20_000); snap("fraud", "all-done")
        tapText("View case")
        snap("fraud", "case-detail")
        back()
        see("Aapka Sahayak")
    }

    @Test fun cropFromHome() {
        launch(onboarded = true)
        see("Aapka Sahayak")
        tapText("Crop damaged")
        snap("crop", "connecting")
        see("Fasal ko kya nuksaan hua?", timeout = 20_000); snap("crop", "chat")
        repeat(7) {
            if (compose.onAllNodes(hasText("Add photos and finish")).fetchSemanticsNodes().isNotEmpty()) return@repeat
            tapDesc("Speak")
            Thread.sleep(3500)
            compose.waitForIdle()
        }
        see("Add photos and finish", timeout = 30_000); snap("crop", "chat-done")
        tapText("Add photos and finish")
        see("Add at least one photo"); snap("crop", "photos-empty")
        // Stand-in for the camera / photo picker: three small files.
        val app = ApplicationProvider.getApplicationContext<Application>()
        compose.runOnIdle {
            PhotoStore.addAll((0..2).map { i ->
                val f = java.io.File(app.cacheDir, "test_$i.jpg")
                android.graphics.Bitmap.createBitmap(40, 30, android.graphics.Bitmap.Config.ARGB_8888)
                    .apply { eraseColor(if (i == 1) 0xFF202020.toInt() else 0xFF8FB04A.toInt()) }
                    .compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, f.outputStream())
                android.net.Uri.fromFile(f)
            })
        }
        see("Use these 3 photos"); snap("crop", "photos-added")
        tapText("Use these 3 photos")
        see("Call 14447", timeout = 20_000); snap("crop", "deadline")
        tapText("Call 14447")
        snap("crop", "call-sheet")
    }

    @Test fun railFromHome() {
        launch(onboarded = true)
        see("Aapka Sahayak")
        tapText("Problem on a train")
        see("Train mein kya problem hai?", timeout = 20_000); snap("rail", "chat")
        repeat(4) {
            if (compose.onAllNodes(hasText("Review the 139 SMS")).fetchSemanticsNodes().isNotEmpty()) return@repeat
            tapDesc("Speak")
            Thread.sleep(3500)
            compose.waitForIdle()
        }
        see("Review the 139 SMS", timeout = 30_000); snap("rail", "chat-done")
        tapText("Review the 139 SMS")
        see("Open SMS app"); snap("rail", "sms")
    }

    @Test fun offlineThenBackOnline() {
        setOnline(false)
        launch(onboarded = true)
        see("Aapka Sahayak")
        tapText("Problem on a train")
        see("You are offline", timeout = 20_000); snap("offline", "offline")
        setOnline(true)
        tapText("Try again")
        see("Train mein kya problem hai?", timeout = 20_000); snap("offline", "back-online-chat")
    }

    @Test fun voiceFromHome() {
        launch(onboarded = true)
        see("Aapka Sahayak")
        tapDesc("Speak")
        see("Connecting to Sahayak"); snap("voice", "connecting")
        see("Main sun raha hoon", timeout = 20_000)
        see("Live transcript · demo"); Thread.sleep(1500); compose.waitForIdle(); snap("voice", "listening")
        tap(SemanticsMatcher("stop button") { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "Stop and continue" })
        see("Namaste", timeout = 20_000); Thread.sleep(3000); compose.waitForIdle(); snap("voice", "chat")
        tapDesc("Report this answer")
        see("Wrong or unsafe advice"); snap("voice", "report-sheet")
        tapText("Wrong or unsafe advice")
        tapText("Send report")
        see("report sent", timeout = 10_000); snap("voice", "report-sent")
    }

    @Test fun caseDetailPdfAndDelete() {
        launch(onboarded = true)
        see("Aapka Sahayak")

        runBlocking {
            ServiceLocator.cases.fileCase(
                CaseType.Fraud,
                listOf(
                    CaseField("amount", "Amount lost", "₹5,000"),
                    CaseField("when", "When", "Yesterday, night"),
                    CaseField("utr", "UTR / transaction ID", "4128  9033  1172"),
                ),
            )
        }
        tapDesc("Cases tab")
        see("₹5,000"); snap("cases", "list")
        tap(hasText("₹5,000", substring = true).and(hasClickAction()))
        see("Complaint PDF"); snap("cases", "detail")
        tapText("Complaint PDF")
        see("Share PDF"); snap("cases", "pdf")
        back()
        see("Delete this case")
        tapText("Delete this case")
        see("Keep it"); snap("cases", "delete-sheet")
        tapText("Delete case")
        see("Start talking", timeout = 10_000); snap("cases", "after-delete")
    }

    @Test fun profileSettingsAndDeleteData() {
        launch(onboarded = true)
        see("Aapka Sahayak")
        tapDesc("Profile tab"); see("Sign in with phone number")
        tapDesc("Edit profile"); see("Save changes"); snap("profile", "edit")
        back(); see("Sign in with phone number")
        tapText("Open with the power button"); snap("profile", "power-button")
        back(); see("Sign in with phone number")
        tapText("Privacy policy"); snap("profile", "privacy")
        back(); see("Sign in with phone number")
        tapText("Delete my data")
        see("Keep my data"); snap("profile", "delete")
        tap(hasText("Delete my data").and(hasClickAction()))
        see("Keep using without an account", timeout = 10_000); snap("profile", "deleted")
        tapText("Keep using without an account")
        see("Aapka Sahayak", timeout = 10_000); snap("profile", "home-after-delete")
    }
}
