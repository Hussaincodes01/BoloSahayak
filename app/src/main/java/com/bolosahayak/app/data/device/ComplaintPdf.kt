package com.bolosahayak.app.data.device

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.bolosahayak.app.data.model.CaseItem
import com.bolosahayak.app.data.model.CaseStatus
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 32 Complaint PDF: an A4 page with the case details, drawn with [PdfDocument] (no library).
 * Shared through FileProvider (`share_text` / save to phone).
 */
object ComplaintPdf {
    private const val W = 595
    private const val H = 842
    private const val M = 48f

    fun title(case: CaseItem) = "${case.type.label} complaint" + if (case.status == CaseStatus.Draft) " · draft" else ""

    fun prepared(case: CaseItem) =
        "Prepared ${SimpleDateFormat("d MMM yyyy, h:mm a", Locale.ENGLISH).format(Date(case.createdAt))} · Case ${case.referenceNo}"

    const val DISCLAIMER = "Prepared with BoloSahayak. This is not an official document."

    fun footer(case: CaseItem) = when (case.type.name) {
        "Fraud" -> "$DISCLAIMER File it on cybercrime.gov.in or call 1930."
        "Crop" -> "$DISCLAIMER Tell your insurer within 72 hours: call 14447 or use the Crop Insurance app."
        else -> "$DISCLAIMER Send it by SMS to 139 or use Rail Madad."
    }

    fun write(case: CaseItem, out: OutputStream) {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, 1).create())
        val c = page.canvas
        val brand = Color.rgb(0xF2, 0x6B, 0x3A)
        val ink = Color.rgb(0x1F, 0x1A, 0x17)
        val muted = Color.rgb(0x75, 0x6B, 0x66)
        val bold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; color = ink }
        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 11f }
        val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; textSize = 9.5f }

        var y = M + 8
        bold.textSize = 18f
        c.drawText("Bolo", M, y, bold)
        val boloW = bold.measureText("Bolo")
        c.drawText("Sahayak", M + boloW, y, TextPaint(bold).apply { color = brand })
        y += 14
        c.drawText("Bolo, hum sambhal lenge.", M, y, small)
        y += 12
        c.drawRect(M, y, W - M, y + 2f, Paint().apply { color = brand })
        y += 34

        bold.textSize = 16f
        c.drawText(title(case), M, y, bold)
        y += 18
        c.drawText(prepared(case), M, y, small)
        y += 26

        val labelX = M
        val valueX = M + 130
        val valueW = (W - M - valueX).toInt()
        case.fields.filter { it.value.isNotBlank() && it.key != "story" }.forEach { f ->
            c.drawText(f.label, labelX, y, TextPaint(body).apply { color = muted })
            y = drawWrapped(c, f.value.replace("  ", " "), body, valueX, y - 11f, valueW) + 10f
        }
        case.acknowledgementNo?.let {
            c.drawText("Acknowledgement no.", labelX, y, TextPaint(body).apply { color = muted })
            y = drawWrapped(c, it, body, valueX, y - 11f, valueW) + 10f
        }
        val story = case.fields.firstOrNull { it.key == "story" }?.value ?: case.summary
        if (story.isNotBlank()) {
            y += 10
            bold.textSize = 12f
            c.drawText("What happened", M, y, bold)
            y = drawWrapped(c, story, body, M, y + 6f, (W - 2 * M).toInt()) + 6f
        }
        y += 14
        c.drawRect(M, y, W - M, y + 0.8f, Paint().apply { color = Color.rgb(0xF0, 0xE3, 0xDB) })
        drawWrapped(c, footer(case), small, M, y + 10f, (W - 2 * M).toInt())
        c.drawText("Page 1 of 1", W - M - small.measureText("Page 1 of 1"), H - 28f, small)

        doc.finishPage(page)
        doc.writeTo(out)
        doc.close()
    }

    /** Draws [text] wrapped to [width] starting at top [y]; returns the bottom y. */
    private fun drawWrapped(c: android.graphics.Canvas, text: String, paint: TextPaint, x: Float, y: Float, width: Int): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1f).build()
        c.save()
        c.translate(x, y)
        layout.draw(c)
        c.restore()
        return y + layout.height + paint.textSize
    }

    /** Writes the PDF to the app cache and returns a shareable content URI. */
    fun file(context: Context, case: CaseItem): Uri {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val f = File(dir, "${case.referenceNo}.pdf")
        f.outputStream().use { write(case, it) }
        return FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    }

    fun share(context: Context, case: CaseItem) {
        val uri = file(context, case)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, title(case))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share complaint PDF").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
