package com.bolosahayak.app.navigation

import kotlinx.serialization.Serializable

/*
 * Type-safe destinations. Every Figma frame maps to one route, or to a sheet / inline state inside
 * one (08 call sheet, 19 report sheet, 23 notifications, 26 rail emergency sheet, 29 safety stop).
 * Topic arguments are passed as enum names (Topic.Fraud.name …).
 */

@Serializable data object SplashRoute // 00
@Serializable data object LoginRoute // 01
@Serializable data class VerifyOtpRoute(val phone: String, val requestId: String, val resendAfter: Int) // 02
@Serializable data class LanguageRoute(val onboarding: Boolean = true) // 03
@Serializable data object BeforeWeTalkRoute // 04
@Serializable data class MainRoute(val tab: String = "Home") // 05 Home · 13/36 Cases · 15 Helplines · 16 Profile
@Serializable data class ListeningRoute(val topic: String? = null) // 06
@Serializable data class ChatRoute(val topic: String, val opening: String? = null, val resume: Boolean = false, val typing: Boolean = false) // 07 · 24 · 25 · 28 · 29
@Serializable data object ComplaintReviewRoute // 09
@Serializable data object WebFormRoute // 10
@Serializable data object RailSmsRoute // 11
@Serializable data class CropDeadlineRoute(val caseId: String) // 12
@Serializable data class CaseDetailRoute(val caseId: String) // 14
@Serializable data object DeleteAccountRoute // 17
@Serializable data object AccountDeletedRoute // 18
@Serializable data class TypeRoute(val micDenied: Boolean = false) // 20 (and "type instead")
@Serializable data class NotificationPermissionRoute(val onboarding: Boolean = false) // 21
@Serializable data object PrivacyRoute // 22
@Serializable data class CropPhotosRoute(val caseId: String? = null) // 27
@Serializable data class AllDoneRoute(val caseId: String) // 30
@Serializable data object PowerButtonRoute // 31
@Serializable data class PdfPreviewRoute(val caseId: String) // 32
@Serializable data class ConnectingRoute(val topic: String? = null, val opening: String? = null) // 33
@Serializable data class OfflineRoute(val topic: String? = null) // 34
@Serializable data class VoiceErrorRoute(val reason: String = "noMatch") // 35
@Serializable data object EditProfileRoute // 37
@Serializable data object VoiceLanguageRoute // 38
