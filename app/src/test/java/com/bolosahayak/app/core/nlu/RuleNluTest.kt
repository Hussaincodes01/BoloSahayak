package com.bolosahayak.app.core.nlu

import com.bolosahayak.app.data.model.Topic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleNluTest {
    @Test fun routesFraud() = assertEquals(Topic.Fraud, RuleNlu.route("Kal raat PhonePe se 5000 rupaye kat gaye"))
    @Test fun routesCrop() = assertEquals(Topic.Crop, RuleNlu.route("Ole gire, mere gehun ki fasal kharab ho gayi"))
    @Test fun routesRail() = assertEquals(Topic.Rail, RuleNlu.route("Coach B2 mein train ka toilet ganda hai"))
    @Test fun railwayRefundCallIsFraud() = assertEquals(Topic.Fraud, RuleNlu.route("Railway refund ke liye call aaya, link bheja"))
    @Test fun unknownIsGeneral() = assertEquals(Topic.General, RuleNlu.route("namaste"))

    @Test fun otpWithDigitsIsSecret() = assertTrue(RuleNlu.containsSecret("mera OTP 482913 hai"))
    @Test fun spokenOtpIsSecret() = assertTrue(RuleNlu.containsSecret("otp hai chaar aath do nau"))
    @Test fun cardNumberIsSecret() = assertTrue(RuleNlu.containsSecret("card 4111 1111 1111 1111"))
    @Test fun utrIsNotSecret() = assertFalse(RuleNlu.containsSecret("UTR hai 4128 9033 1172"))
    @Test fun otpWordAloneIsNotSecret() = assertFalse(RuleNlu.containsSecret("unhone OTP maanga tha"))

    @Test fun parsesDigits() = assertEquals(5000L, RuleNlu.parseAmount("5000 rupaye"))
    @Test fun parsesCommas() = assertEquals(5000L, RuleNlu.parseAmount("₹5,000 kat gaye"))
    @Test fun parsesHindiWords() = assertEquals(5000L, RuleNlu.parseAmount("paanch hazaar rupaye"))
    @Test fun parsesCompound() = assertEquals(1500L, RuleNlu.parseAmount("ek hazaar paanch sau"))
    @Test fun parsesDedhLakh() = assertEquals(150000L, RuleNlu.parseAmount("dedh lakh"))
    @Test fun parsesDigitWithHazaar() = assertEquals(5000L, RuleNlu.parseAmount("5 hazaar"))
    @Test fun noAmount() = assertNull(RuleNlu.parseAmount("kuch nahi"))

    @Test fun indianRupeeFormat() = assertEquals("₹1,50,000", RuleNlu.formatRupees(150000))
    @Test fun smallRupeeFormat() = assertEquals("₹500", RuleNlu.formatRupees(500))
    @Test fun readBack() = assertEquals("4 1 2 8", RuleNlu.readBackDigits("41-28"))

    @Test fun pnrNeedsTenDigits() {
        assertTrue(RuleNlu.validPnr("245 118 9032"))
        assertFalse(RuleNlu.validPnr("24511"))
    }

    @Test fun mobileValidation() {
        assertTrue(RuleNlu.validMobile("+91 98765 43210"))
        assertFalse(RuleNlu.validMobile("12345"))
    }

    @Test fun railCategoryWater() = assertEquals(RuleNlu.RailCategory.Water, RuleNlu.railCategory("No water in toilets of the coach"))
    @Test fun railCategoryMedicalCallsFirst() = assertTrue(RuleNlu.railCategory("Passenger unwell, needs doctor").callFirst)

    @Test fun railSmsFitsOneMessage() {
        val sms = RuleNlu.railSms(
            RuleNlu.RailCategory.Water, "2451189032", "12301", "b2", "34",
            "No water in the toilets of coach B2 since Kanpur and the attendant says nothing can be done until Delhi, please help", "+91 98765 43210",
        )
        assertTrue(sms.length <= 160)
        assertTrue(sms.startsWith("WATER: PNR 2451189032, Tr 12301, Coach B2, Berth 34. "))
        assertTrue(sms.endsWith("Mob 9876543210"))
    }

    @Test fun scamOngoing() = assertTrue(RuleNlu.scamOngoing("woh abhi call pe hai, OTP maang raha"))
    @Test fun railEmergency() = assertTrue(RuleNlu.railEmergency("ek aadmi behosh ho gaya"))

    @Test fun hindiDigitGroups() = assertEquals("char-paanch-do-ek, teen-chheh-saat, aath-nau-shoonya", RuleNlu.hindiDigits("4521367890"))
    @Test fun findsPnrInSentence() = assertEquals("452 136 7890", RuleNlu.findPnr("Coach B2 mein paani nahi hai. PNR 4521367890."))
    @Test fun findsSpacedPnr() = assertEquals("452 136 7890", RuleNlu.findPnr("PNR 452 136 7890 hai"))
    @Test fun shortNumberIsNoPnr() = assertNull(RuleNlu.findPnr("coach B2 berth 34"))
    @Test fun confirmYes() = assertEquals(true, RuleNlu.confirmation("Haan, sahi hai."))
    @Test fun confirmTheek() = assertEquals(true, RuleNlu.confirmation("theek hai"))
    @Test fun confirmNo() = assertEquals(false, RuleNlu.confirmation("nahi, galat hai"))
    @Test fun confirmNotRightIsNo() = assertEquals(false, RuleNlu.confirmation("haan, nahi nahi galat"))
    @Test fun confirmUnclear() = assertNull(RuleNlu.confirmation("coach B2"))
    @Test fun wordInsideOtherWordIsNotYes() = assertNull(RuleNlu.confirmation("bijli gayi"))

    // Regressions found while building the backend.
    @Test fun rainInsideTrainIsNotCrop() = assertEquals(Topic.Rail, RuleNlu.route("train mein AC kaam nahi kar raha"))
    @Test fun postalPinCodeIsNotSecret() = assertFalse(RuleNlu.containsSecret("gaon ka pin code 110025 hai"))
    @Test fun timeIsNotTheAmount() = assertEquals(5000L, RuleNlu.parseAmount("raat 10 baje 5000 rupaye kat gaye"))
    @Test fun pnrIsNotAnAmount() = assertEquals(null, RuleNlu.parseAmount("PNR 4521367890"))
    @Test fun doIsNotTwoRupees() = assertEquals(null, RuleNlu.parseAmount("mere paise wapas do"))
    @Test fun aageIsNotFire() = assertFalse(RuleNlu.railEmergency("train aage nahi badh rahi"))
}
