# BoloSahayak — Android app

Voice helper for people in Bharat who need to act fast: money lost to fraud (1930 + cybercrime.gov.in),
crop damage (PMFBY claim inside 72 hours, 14447) and problems on a train (Rail Madad 139 SMS).
The user speaks in Hindi or Hinglish. Sahayak fills the form, sets up the call and reminds them of deadlines.

Native Kotlin, Jetpack Compose, Material 3. All 39 Figma screens (00–38) are built and connected.
minSdk 26, targetSdk 36. BoloSahayak is not affiliated with any government body.

**Connecting your server:** see [docs/API_SETUP.md](docs/API_SETUP.md). You set it in `local.properties`.
`backend/` is the production server (FastAPI on Google Cloud Run); `backend-mock/` is the older reference mock.

## Install on your phone

1. On the phone, open [`dist/BoloSahayak-1.0.0.apk`](dist/BoloSahayak-1.0.0.apk) in this repository on GitHub and tap **Download** (or **View raw**).
2. Open the file. Android asks to allow installs from your browser or Files app: allow it once.
3. Install, then open **BoloSahayak**. Android 8.0 or newer.

`dist/` holds the build for testing on a phone. Rebuild it with `./gradlew :app:assembleRelease`.

The build runs in **demo mode** (`USE_FAKE_BACKEND = true`): no server is needed.
- Speech is real. Android's own speech recogniser listens and the system voice reads the answers.
  If a phone has no recogniser, the Listening screen types out a demo sentence instead.
- The agent is a scripted stand-in with the same contract as the real backend. It extracts what you say:
  amount, time, PNR, crop and cause, UTR. It asks for anything you did not say, reads the PNR back digit
  by digit, and accepts a "nahi" to correct it.
- Saying or typing an OTP, PIN, CVV or card number triggers the safety stop. The secret is masked and never stored.
- Cases, reminders, PDFs, photos, the profile and settings are saved on the phone.

Try it: on Home tap **Crop damaged** and say *"Kal shaam ole gire, gehun ki fasal kharab ho gayi"*.
Or tap the search bar and type *"Kal raat PhonePe se 5000 rupaye kat gaye"*.

## Screens and navigation

One activity (`MainActivity`) and one Compose `NavHost` (`navigation/AppNavHost.kt`) with type-safe routes
(`navigation/Routes.kt`). Pushed screens slide in from the side. Voice and result screens rise from
the bottom. Tabs slide toward the tab you picked. Screen elements enter in a stagger with spring motion.

| Figma | Screen | Code |
|---|---|---|
| 00–04 | Splash, Login, Verify OTP, Language, Before we talk | `feature/onboarding/OnboardingScreens.kt` |
| 05 · 13 · 36 · 15 · 16 | Home, My cases, Empty cases, Helplines, Profile tabs | `navigation/MainTabs.kt`, `feature/home`, `feature/cases`, `feature/helplines`, `feature/profile` |
| 06 | Listening | `feature/assistant/ListeningScreen.kt` |
| 07 · 24 · 25 · 28 · 29 | Fraud / crop / rail chat, typing mode, safety stop (inline) | `feature/assistant/ChatScreen.kt` |
| 08 | Call confirm sheet (every outside action is confirmed) | `feature/common/CallSheet.kt` |
| 09 · 10 | Complaint review, cybercrime.gov.in form | `feature/handoff/HandoffScreens.kt` |
| 11 · 12 · 26 | Rail SMS, crop 72-hour deadline, rail emergency sheet | `feature/handoff/RailCropScreens.kt`, `ChatScreen.kt` |
| 14 | Case detail (timeline, acknowledgement number, delete) | `feature/cases/CasesScreens.kt` |
| 17 · 18 · 21 · 22 | Delete my data, Deleted, Notification permission, Privacy & terms | `feature/profile/ProfileScreens.kt` |
| 19 | Report this answer (sheet) | `feature/common/ReportSheet.kt` |
| 20 · 33 · 34 · 35 | Mic off / type, Connecting, Offline, Voice error | `feature/assistant/StateScreens.kt` |
| 23 | Notifications: mic in use, reminders, call in progress | `data/device/Notifications.kt`, `VoiceSessionService.kt` |
| 27 · 30 · 32 | Crop photos, All done, Complaint PDF | `feature/handoff/DoneScreens.kt`, `data/device/ComplaintPdf.kt` |
| 31 · 37 · 38 | Power button, Edit profile, Voice & language | `feature/profile/SettingsScreens.kt` |

The app also responds to things that happen outside it:
- **Assistant gesture.** A long press on power opens Listening once the user makes BoloSahayak the default assistant (31).
- **Shared SMS.** "Share → BoloSahayak" on a suspicious SMS opens a fraud chat with the text.
- **Launcher shortcuts.** Shortcuts go straight to Speak, Fraud, Crop or Rail.
- **Notifications.** Tapping a reminder opens the case.

## Connecting the backend

**Step-by-step guide: [docs/API_SETUP.md](docs/API_SETUP.md).** It covers where to set the server, local and
phone testing, every request and response, and a reference server you can run.

In short: add these lines to `local.properties` (project root) and rebuild. No screen changes are needed.

```properties
bs.apiBaseUrl=https://api.yourdomain.in/v1/
bs.useFakeBackend=false
```

Everything the screens need goes through interfaces in `data/repository/Repositories.kt`.
`di/ServiceLocator.kt` picks the fake or the real implementation. `backend-mock/` is a small FastAPI server that
implements the whole contract, and `BackendContractTest` checks any server against the app's own network code.

Every request carries `X-Install-Id` (anonymous; no login is needed in v1) and, after an optional sign-in,
`Authorization: Bearer`.

| Endpoint | Used by | Client code |
|---|---|---|
| `GET /v1/config?lang=` | Helplines (built-in list if offline) | `RemoteHelplineRepository` |
| `WS /v1/voice?agent=&lang=` | Chat (07/24/25) | `ProxyAssistantRepository` |
| `POST/PATCH/GET /v1/cases` | Saving cases; offline cases sync when back online | `RemoteCaseSync`, `LocalCasesRepository` |
| `POST /v1/report` | Report this answer (19) | `RemoteFeedbackRepository` |
| `POST /v1/auth/otp`, `/auth/otp/verify`, `/auth/logout` | Optional sign-in (01/02) | `RemoteAuthRepository` |
| `POST /v1/me`, `/v1/me/delete` | Edit profile (37), Delete my data (17) | `RemoteProfileRepository`, `RemoteAuthRepository` |
| `POST /v1/live-token`, `/v1/cases/{id}/document`, `/v1/auth/google` | Ready in `ApiService`, for the direct Gemini Live client, server PDFs and Google sign-in | `ApiService` |

### `WS /v1/voice` event contract

The fake agent (`data/fake/FakeAssistant.kt`) produces exactly these events, so the UI is already tested against them.

Server → app (`SessionEventDto`):
- `agent` sends `text`.
- `typing` has no payload.
- `tool` sends `id`, `tool`, `action` and `state`. `state` is `running`, `done` or `needs_you` (a tappable hand-off card).
- `slot` sends `key`, `label`, `value` and `state`. `state` is `pending`, `active` or `filled`.
- `urgent` sends `text`.
- `safety_stop` has no payload.
- `complete` has no payload.

App → server (`ClientTurnDto`):
- `user_text` sends `text`.
- `edit_slot` sends `key` and `value`.

The secret guard (`RuleNlu.containsSecret`) also runs on the phone, before anything is sent.

## How it maps to the architecture doc

The tools named in the architecture doc map to these Android features:

| Tool | Android implementation |
|---|---|
| `open_dialer` | `ACTION_DIAL`. The user presses Call; the app needs no CALL permission. |
| `open_link` | Custom Tab, only for `.gov.in` / `.nic.in` links. |
| `share_text` | Share sheet. |
| `pick_photo` | Android Photo Picker (no storage permission), or the camera through FileProvider. |
| `save_case` | `LocalCasesRepository`, then synced to `/v1/cases`. |
| `set_reminder` | WorkManager plus a notification with a "Call" action. |

Other requirements from the doc:
- **Agents.** A router picks one of ScamSOS, FasalClaim or RailBolo (`RuleNlu.route`, then the server agent). Each agent fills its own slots.
- **Microphone.** The foreground service runs only while a spoken conversation is open. Its notification has Stop.
- **Never collected.** OTP, PIN, CVV, card numbers and passwords are never collected. The check runs on the phone and again on the server.
- **Required screens.** "Delete my data", "Report this answer" and the not-affiliated-with-government line are all present.

## Why a ServiceLocator and not Hilt

The graph is small: eight repositories and one fake/real switch. A plain `object` keeps it easy to read and starts
instantly on low-end phones. It adds no annotation processing (faster builds, smaller APK) and lets tests swap
implementations without extra setup. Screens only read interfaces, so moving to Hilt later means replacing
`ServiceLocator` with modules, with no screen changes.

## What's new in v2

- **One assistant, one router.** Sahayak routes every turn to fraud, crop, rail, emergency (112) or women's help
  (181), and can switch mid-conversation without losing what was said.
- **One tap from the complaint.** When the details are complete, the agent picks the right templates (cybercrime field
  sheet, UPI or card dispute letter to the bank, 139 SMS, PMFBY letter, call scripts) and shows each as a card whose one
  button dials, opens SMS or mail with everything filled, or opens the official portal with fields ready to copy.
- **Natural voice.** With a Gemini key on the server, Sahayak talks through Gemini's native-audio model (pauses,
  "hmm", a sympathetic sigh, tone that follows yours). Without it, on-device speech is paced like a person talking.
- **Glass bubble.** The listening and speaking animation is a liquid glass bubble that ripples with the voice.
- **Guardrails, prompt-injection hardening and post-quantum encryption.** See
  [`docs/SECURITY_REVIEW.md`](docs/SECURITY_REVIEW.md).

## Backend and fixes

The production backend is in [`backend/`](backend/README.md) (FastAPI, Cloud Run, Firestore). The design,
with its trade-offs, is in [`docs/SYSTEM_DESIGN.md`](docs/SYSTEM_DESIGN.md).

Bugs fixed in the app while building it:

| Area | Bug | Fix |
|---|---|---|
| Startup | Requests sent right after launch had no `X-Install-Id` (it was loaded in the background), so a real server rejected them | The id loads on the first request; DataStore creates it atomically so one install never gets two ids |
| Voice socket | One dropped connection ended the conversation; text typed while offline was lost | Reconnects with backoff (1–16 s) and a `session` id; the server resumes; unsent turns are queued |
| Cases | Two quick edits could save out of order; a crash mid-save could corrupt `cases.json`; "Delete my data" could be undone by a save still in flight | One ordered writer, temp file + rename, and clear-all runs on the same writer |
| Cases | Local case numbers were built from the list size, so they could repeat after a delete | Random unique ids |
| Cases | Deleting a case left it on the server; a failed edit was never retried; an edit before upload PATCHed a non-existent id | `DELETE /v1/cases/{id}`, an `updatePending` flag retried on reconnect, update only after upload |
| Profile | The signed-in profile was never refreshed from the server | `GET /v1/me` on launch |
| NLU | "train" counted as crop (it contains "rain"); "aage" (ahead) counted as fire ("aag") | Keywords must start a word; emergency words must match whole |
| NLU | "Pin code 110025" triggered the OTP/PIN safety stop | Postal PIN codes are ignored by the secret guard |
| NLU | The first number won: "raat 10 baje 5000 gaye" gave ₹10, and a PNR could become the amount; "paise wapas do" gave ₹2 | Every number is scored (money words, time words, identifiers); spoken numbers need a money word |
| Privacy | Cases, profile and photo went to Google Drive backup and device transfer | Excluded in both backup rule files |
| Privacy | Debug logs printed request bodies (OTP codes, case details) and the auth token | Headers only, with `Authorization` and App Check redacted |
| Release | Release builds were signed with the debug key, which Play rejects | Upload key from `local.properties` |

## Build and test

```bash
./gradlew :app:assembleRelease
```

The APK lands in `app/build/outputs/apk/release/`. It is minified with R8. Without an upload key it is signed
with the shared `app/debug.keystore` (fine for testing on phones). For the Play Store, add
`bs.release.storeFile`, `bs.release.storePassword`, `bs.release.keyAlias` and `bs.release.keyPassword` to
`local.properties`; release builds then use that key automatically.

```bash
./gradlew :app:testDebugUnitTest
```

This runs these test suites:
- `RuleNluTest`: routing, secret guard, amounts, PNR and yes/no, plus the regressions above.
- `FakeAssistantTest`: full scripted conversations, the PNR correction and the safety stop.
- `NavigationTourTest`: Robolectric clicks through every flow.
- `CaseSyncTest`: a case saved offline uploads later.
- `BackendContractTest`: checks a running backend; skipped unless `BS_API_URL` is set.

```bash
./gradlew :app:testDebugUnitTest --tests '*NavigationTourTest*' -Droborazzi.test.record=true
```

This also saves a screenshot of every screen of the tour to `app/build/outputs/roborazzi/tour/`.

Toolchain: AGP 8.13, Kotlin 2.2, Compose BOM 2025.12, Navigation 2.9 (type-safe routes), JDK 17+.
