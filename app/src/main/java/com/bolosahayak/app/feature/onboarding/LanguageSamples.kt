package com.bolosahayak.app.feature.onboarding

import com.bolosahayak.app.data.model.Language

/** What the voice preview says, romanised for display and in native script for TTS. */
val Language.sampleRoman: String
    get() = when (this) {
        Language.Hindi -> "Namaste, main aapki madad karungi"
        Language.English -> "Hello, I'm here to help you"
        Language.Hinglish -> "Namaste, main aapki help karungi"
        Language.Marathi -> "Namaskar, mi tumchi madat karen"
        Language.Bengali -> "Nomoskar, ami apnake sahajyo korbo"
        Language.Tamil -> "Vanakkam, naan ungalukku udhavugiren"
        Language.Telugu -> "Namaskaram, nenu meeku sahayam chestanu"
        Language.Gujarati -> "Namaste, hu tamari madad karish"
    }

val Language.sampleNative: String
    get() = when (this) {
        Language.Hindi -> "नमस्ते, मैं आपकी मदद करूँगी"
        Language.English -> "Hello, I'm here to help you"
        Language.Hinglish -> "नमस्ते, मैं आपकी help करूँगी"
        Language.Marathi -> "नमस्कार, मी तुमची मदत करेन"
        Language.Bengali -> "নমস্কার, আমি আপনাকে সাহায্য করব"
        Language.Tamil -> "வணக்கம், நான் உங்களுக்கு உதவுகிறேன்"
        Language.Telugu -> "నమస్కారం, నేను మీకు సహాయం చేస్తాను"
        Language.Gujarati -> "નમસ્તે, હું તમારી મદદ કરીશ"
    }
