package com.bolosahayak.app.data.fake

import com.bolosahayak.app.data.model.CaseField
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.CaseStatus
import com.bolosahayak.app.data.model.CaseType
import com.bolosahayak.app.data.model.Helpline
import com.bolosahayak.app.data.model.HelplineCategory
import com.bolosahayak.app.data.model.TimelineStep
import com.bolosahayak.app.data.model.UserProfile
import java.util.concurrent.TimeUnit

/** Sample content taken from the Figma screens. Used by the fake backend only. */
object FakeData {
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    val demoUser = UserProfile(
        id = "u_demo",
        name = "Ramesh Kumar",
        phone = "+91 98765 43210",
        state = "Uttar Pradesh",
        district = "Barabanki",
    )

    val guestUser = UserProfile(id = "u_guest", name = "Guest", phone = "", isGuest = true)

    val fraudFields = listOf(
        CaseField("amount", "Amount lost", "₹5,000"),
        CaseField("when", "Date and time", "3 Dec 2026, 10:40 PM"),
        CaseField("method", "Paid using", "UPI · PhonePe"),
        CaseField("utr", "UTR number", "4128  9033  1172"),
        CaseField("bank", "Bank", "State Bank of India"),
        CaseField("scammer", "Scammer", "+91 70XXX XXX12 · fake KYC link"),
        CaseField("story", "What happened", "SMS said my KYC would expire. I opened the link and ₹5,000 was debited."),
    )

    fun seedCases(now: Long = System.currentTimeMillis()): List<CaseItem> = listOf(
        CaseItem(
            id = "BS-24117",
            type = CaseType.Fraud,
            title = "₹5,000 UPI fraud",
            referenceNo = "BS-24117",
            status = CaseStatus.Filed,
            statusLabel = "Complaint filed",
            createdAt = now - 2 * DAY,
            summary = "SMS said my KYC would expire. I opened the link and ₹5,000 was debited.",
            meta = "1930 called",
            fields = fraudFields,
            timeline = listOf(
                TimelineStep("Told BoloSahayak what happened", "3 Dec, 10:52 PM", done = true),
                TimelineStep("Called 1930", "10:58 PM · 6 min call", done = true),
                TimelineStep("Filled the form on cybercrime.gov.in", "11:20 PM · you tapped Submit", done = true),
                TimelineStep("Add the acknowledgement number", "Paste it from the SMS or email you got", done = false, current = true),
                TimelineStep("Follow up with your bank", "Reminder set for 6 Dec", done = false),
            ),
        ),
        CaseItem(
            id = "BS-24121",
            type = CaseType.Crop,
            title = "Wheat hail damage",
            referenceNo = "BS-24121",
            status = CaseStatus.ActionNeeded,
            createdAt = now - 3 * DAY,
            summary = "Hailstorm flattened 2 acres of wheat in Barabanki.",
            meta = "2 of 3 photos",
            deadlineAt = now + 51 * HOUR,
            fields = listOf(
                CaseField("crop", "Crop", "Wheat"),
                CaseField("cause", "What damaged it", "Hailstorm"),
                CaseField("when", "Date of loss", "2 Dec 2026, around 6 PM"),
                CaseField("area", "Area hit", "2 acres of 3"),
                CaseField("village", "Village", "Rampur, Barabanki (UP)"),
                CaseField("photos", "Photos", "2"),
            ),
            timeline = listOf(
                TimelineStep("Told BoloSahayak about the damage", "2 Dec, 7:05 PM", done = true),
                TimelineStep("Policy found", "PMFBY · Kharif 2026", done = true),
                TimelineStep("Add one more photo", "Show the whole field from the edge", done = false, current = true),
                TimelineStep("Report to insurer within 72 h", "Sahayak calls 14447 with you", done = false),
                TimelineStep("Field survey", "Insurer visits within 10 days", done = false),
            ),
        ),
        CaseItem(
            id = "BS-24109",
            type = CaseType.Rail,
            title = "No water in coach B2",
            referenceNo = "BS-24109",
            status = CaseStatus.InProgress,
            statusLabel = "SMS sent",
            createdAt = now - 7 * DAY,
            summary = "No water in the toilets of coach B2 since Kanpur.",
            meta = "Train 12301",
            fields = listOf(
                CaseField("train", "Train", "12301 · Howrah Rajdhani"),
                CaseField("coach", "Coach and seat", "B2 · 34"),
                CaseField("problem", "Problem", "No water in coach B2"),
                CaseField("pnr", "PNR", "245 118 9032"),
            ),
            timeline = listOf(
                TimelineStep("Told BoloSahayak the problem", "28 Nov, 6:10 AM", done = true),
                TimelineStep("SMS sent to 139", "6:12 AM · ref RM-88213", done = true),
                TimelineStep("Rail Madad assigned staff", "Waiting for update", done = false, current = true),
                TimelineStep("Problem fixed", "Tell me if it is not", done = false),
            ),
        ),
        CaseItem(
            id = "BS-24102",
            type = CaseType.Fraud,
            title = "Fake job offer",
            referenceNo = "BS-24102",
            status = CaseStatus.Draft,
            createdAt = now - 9 * DAY,
            summary = "Paid ₹1,200 registration fee for a work-from-home job on WhatsApp.",
            meta = "Not sent yet · kept on this phone",
            fields = listOf(
                CaseField("amount", "Amount lost", "₹1,200"),
                CaseField("method", "Paid using", "UPI · Google Pay"),
                CaseField("scammer", "Scammer", "WhatsApp +91 88XXX XXX40"),
                CaseField("story", "What happened", "Paid a registration fee for a work-from-home job. No job, number blocked me."),
            ),
            timeline = listOf(
                TimelineStep("Told BoloSahayak what happened", "26 Nov, 4:30 PM", done = true),
                TimelineStep("Check and file the complaint", "Not sent yet", done = false, current = true),
            ),
        ),
    )

    /** Order and names follow design 15; the extra three sit under "More helplines". */
    val helplines = listOf(
        Helpline("1930", "Cyber fraud helpline", "Freeze money lost to online fraud. Call within the first few hours.", HelplineCategory.Money),
        Helpline("14447", "Crop insurance (PMFBY)", "Report crop loss within 72 hours of the damage.", HelplineCategory.Farm, "10 AM – 6 PM"),
        Helpline("139", "Rail Madad", "Train complaints, safety and enquiry.", HelplineCategory.Travel),
        Helpline("112", "Police, fire, ambulance", "One number for every emergency.", HelplineCategory.Emergency),
        Helpline("181", "Women helpline", "Violence, harassment and support.", HelplineCategory.Women),
        Helpline("1800-180-1551", "Kisan Call Centre", "Farming advice in your language.", HelplineCategory.Farm, "6 AM – 10 PM"),
        Helpline("1098", "Childline", "Help for children in danger.", HelplineCategory.Women),
        Helpline("14448", "Banking Ombudsman", "When your bank did not fix your complaint.", HelplineCategory.Money, "9:30 AM – 5:15 PM"),
    )

    fun hoursLeft(deadline: Long, now: Long = System.currentTimeMillis()): Long =
        TimeUnit.MILLISECONDS.toHours((deadline - now).coerceAtLeast(0))
}
