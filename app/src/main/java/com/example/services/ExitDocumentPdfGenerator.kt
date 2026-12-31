package com.example.services

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.ExitDocumentType
import com.example.models.ExitReportResult
import com.example.models.FinalSettlementRecord
import java.io.ByteArrayOutputStream

/**
 * Local offline Android PdfDocument generator for all 10 Phase 24 Exit Documents and 15 Exit Reports.
 * Zero Firebase Storage or paid cloud PDF services.
 * Never fabricates signatures; renders authorized signatory text placeholder only.
 */
object ExitDocumentPdfGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN * 2f)
    private const val MAX_Y = PAGE_HEIGHT - 56f

    private val COLOR_NAVY = Color.rgb(11, 31, 58)
    private val COLOR_TEAL = Color.rgb(0, 131, 143)
    private val COLOR_TINT = Color.rgb(232, 244, 246)
    private val COLOR_BORDER = Color.rgb(203, 213, 225)
    private val COLOR_TEXT = Color.rgb(15, 23, 42)
    private val COLOR_MUTED = Color.rgb(71, 85, 105)

    data class ExitDocumentPdfPayload(
        val hospitalName: String,
        val hospitalAddress: String,
        val documentType: ExitDocumentType,
        val documentNumber: String,
        val issuedDateIso: String,
        val employeeName: String,
        val employeeCode: String,
        val departmentName: String,
        val designationTitle: String,
        val joiningDateIso: String,
        val resignationDateIso: String,
        val lastWorkingDateIso: String,
        val bodyParagraphs: List<String>,
        val keyValues: List<Pair<String, String>> = emptyList(),
        val settlement: FinalSettlementRecord? = null,
        val signatoryLabel: String = "Authorized Signatory",
    )

    data class GeneratedExitPdf(
        val bytes: ByteArray,
        val sha256Checksum: String,
        val pageCount: Int,
        val suggestedFileName: String,
    )

    private class PagedCanvas(
        private val onStartPage: (Int) -> Canvas,
        private val onFinishPage: () -> Unit,
    ) {
        var pageNumber = 0
        var hasOpenPage = false
        var canvas: Canvas = Canvas()
        var y = MARGIN

        fun startPage() {
            if (hasOpenPage) onFinishPage()
            pageNumber++
            canvas = onStartPage(pageNumber)
            hasOpenPage = true
            y = MARGIN
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > MAX_Y) {
                startPage()
            }
        }

        fun finishCurrent() {
            if (hasOpenPage) {
                onFinishPage()
                hasOpenPage = false
            }
        }
    }

    private fun renderExitDocument(payload: ExitDocumentPdfPayload, pc: PagedCanvas) {
        pc.startPage()
        val pHeader = Paint().apply { color = COLOR_NAVY }
        pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + 6f, pHeader)
        pc.y += 22f

        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_NAVY
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 10f
        }
        val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = 11f
        }
        val pBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pTeal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEAL
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        pc.canvas.drawText(payload.hospitalName.ifBlank { "Hospital HRMS" }, MARGIN, pc.y, pTitle)
        pc.y += 14f
        if (payload.hospitalAddress.isNotBlank()) {
            pc.canvas.drawText(payload.hospitalAddress.take(90), MARGIN, pc.y, pMuted)
            pc.y += 14f
        }
        pc.y += 6f
        val badgeRect = RectF(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + 28f)
        pc.canvas.drawRoundRect(badgeRect, 4f, 4f, Paint().apply { color = COLOR_TINT })
        pc.canvas.drawText(payload.documentType.label.uppercase(), MARGIN + 10f, pc.y + 18f, pTeal)
        pc.y += 40f

        pc.canvas.drawText("Ref: ${payload.documentNumber}", MARGIN, pc.y, pBold)
        pc.canvas.drawText("Date: ${payload.issuedDateIso}", PAGE_WIDTH - MARGIN - 120f, pc.y, pBold)
        pc.y += 22f

        val infoRows = listOf(
            "Employee" to "${payload.employeeName} (${payload.employeeCode})",
            "Department / Designation" to "${payload.departmentName.ifBlank { "-" }} / ${payload.designationTitle.ifBlank { "-" }}",
            "Date of Joining" to payload.joiningDateIso.ifBlank { "-" },
            "Resignation Date" to payload.resignationDateIso.ifBlank { "-" },
            "Last Working Date" to payload.lastWorkingDateIso.ifBlank { "-" },
        ) + payload.keyValues

        val boxTop = pc.y
        val rowHeight = 18f
        val boxHeight = infoRows.size * rowHeight + 12f
        pc.canvas.drawRect(MARGIN, boxTop, PAGE_WIDTH - MARGIN, boxTop + boxHeight, Paint().apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 1f
        })
        pc.y += 16f
        infoRows.forEach { (k, v) ->
            pc.canvas.drawText(k, MARGIN + 8f, pc.y, pMuted)
            pc.canvas.drawText(v.take(64), MARGIN + 165f, pc.y, pBold)
            pc.y += rowHeight
        }
        pc.y += 18f

        payload.bodyParagraphs.forEach { para ->
            val lines = wrapText(para, pBody, CONTENT_WIDTH)
            lines.forEach { line ->
                pc.ensureSpace(16f)
                pc.canvas.drawText(line, MARGIN, pc.y, pBody)
                pc.y += 15f
            }
            pc.y += 8f
        }

        payload.settlement?.let { st ->
            pc.ensureSpace(110f)
            pc.y += 6f
            pc.canvas.drawText("FINALIZED SETTLEMENT BREAKDOWN (${st.currency})", MARGIN, pc.y, pTeal)
            pc.y += 16f
            st.earnings.forEach { line ->
                pc.ensureSpace(16f)
                pc.canvas.drawText("[+] ${line.label}", MARGIN + 4f, pc.y, pBody)
                pc.canvas.drawText(line.amount, PAGE_WIDTH - MARGIN - 80f, pc.y, pBold)
                pc.y += 15f
            }
            st.deductions.forEach { line ->
                pc.ensureSpace(16f)
                pc.canvas.drawText("[-] ${line.label}", MARGIN + 4f, pc.y, pBody)
                pc.canvas.drawText(line.amount, PAGE_WIDTH - MARGIN - 80f, pc.y, pBold)
                pc.y += 15f
            }
            pc.y += 4f
            pc.canvas.drawLine(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y, Paint().apply { color = COLOR_BORDER })
            pc.y += 16f
            pc.canvas.drawText("Total Earnings: ${st.totalEarnings}   |   Total Deductions: ${st.totalDeductions}", MARGIN, pc.y, pMuted)
            pc.y += 18f
            pc.canvas.drawText("NET PAYABLE: ${st.currency} ${st.netPayable}", MARGIN, pc.y, pTitle)
            pc.y += 22f
        }

        pc.ensureSpace(70f)
        pc.y += 26f
        pc.canvas.drawLine(MARGIN, pc.y, MARGIN + 180f, pc.y, Paint().apply { color = COLOR_MUTED })
        pc.y += 14f
        pc.canvas.drawText(payload.signatoryLabel, MARGIN, pc.y, pBold)
        pc.y += 12f
        pc.canvas.drawText("System-generated document (no fabricated signature). Local offline copy.", MARGIN, pc.y, pMuted)

        drawFooter(pc.canvas, payload.documentNumber, pc.pageNumber)
        pc.finishCurrent()
    }

    private fun renderReport(hospitalName: String, report: ExitReportResult, pc: PagedCanvas) {
        pc.startPage()
        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_NAVY
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 9f
        }
        val pCell = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = 8.5f
        }
        val pHeader = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        pc.canvas.drawText("$hospitalName — ${report.title}", MARGIN, pc.y + 12f, pTitle)
        pc.y += 22f
        pc.canvas.drawText("Period: ${report.periodLabel}   |   ${report.filtersSummary}", MARGIN, pc.y, pMuted)
        pc.y += 16f

        val colCount = maxOf(1, report.headers.size)
        val colWidth = CONTENT_WIDTH / colCount
        fun drawHeader() {
            pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + 18f, Paint().apply { color = COLOR_NAVY })
            report.headers.forEachIndexed { idx, h ->
                pc.canvas.drawText(h.take(18), MARGIN + idx * colWidth + 3f, pc.y + 12f, pHeader)
            }
            pc.y += 20f
        }
        drawHeader()
        report.rows.forEachIndexed { rIdx, row ->
            if (pc.y + 16f > MAX_Y) {
                drawFooter(pc.canvas, report.type.name, pc.pageNumber)
                pc.startPage()
                drawHeader()
            }
            if (rIdx % 2 == 1) {
                pc.canvas.drawRect(MARGIN, pc.y - 2f, PAGE_WIDTH - MARGIN, pc.y + 13f, Paint().apply { color = COLOR_TINT })
            }
            row.cols.forEachIndexed { cIdx, v ->
                pc.canvas.drawText(v.take(20), MARGIN + cIdx * colWidth + 3f, pc.y + 9f, pCell)
            }
            pc.y += 15f
        }
        pc.y += 10f
        report.summaryTotals.forEach { (k, v) ->
            pc.ensureSpace(16f)
            pc.canvas.drawText("$k: $v", MARGIN, pc.y, Paint(pCell).apply { typeface = Typeface.DEFAULT_BOLD })
            pc.y += 14f
        }
        drawFooter(pc.canvas, report.type.name, pc.pageNumber)
        pc.finishCurrent()
    }

    fun generateExitDocumentPdf(payload: ExitDocumentPdfPayload): GeneratedExitPdf {
        val doc = PdfDocument()
        var currentPage: PdfDocument.Page? = null
        val pc = PagedCanvas(
            onStartPage = { num ->
                val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, num).create()
                doc.startPage(info).also { currentPage = it }.canvas
            },
            onFinishPage = {
                currentPage?.let { doc.finishPage(it) }
                currentPage = null
            },
        )
        val out = ByteArrayOutputStream()
        try {
            renderExitDocument(payload, pc)
            doc.writeTo(out)
        } finally {
            doc.close()
        }
        val bytes = out.toByteArray()
        val safeEmp = payload.employeeCode.ifBlank { "EMP" }.replace(Regex("[^A-Za-z0-9_-]"), "")
        return GeneratedExitPdf(
            bytes = bytes,
            sha256Checksum = SalarySlipFormatter.computeSha256Hex(bytes),
            pageCount = pc.pageNumber,
            suggestedFileName = "${payload.documentType.name}_${safeEmp}.pdf",
        )
    }

    fun generateReportPdf(hospitalName: String, report: ExitReportResult): GeneratedExitPdf {
        val doc = PdfDocument()
        var currentPage: PdfDocument.Page? = null
        val pc = PagedCanvas(
            onStartPage = { num ->
                val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, num).create()
                doc.startPage(info).also { currentPage = it }.canvas
            },
            onFinishPage = {
                currentPage?.let { doc.finishPage(it) }
                currentPage = null
            },
        )
        val out = ByteArrayOutputStream()
        try {
            renderReport(hospitalName, report, pc)
            doc.writeTo(out)
        } finally {
            doc.close()
        }
        val bytes = out.toByteArray()
        return GeneratedExitPdf(
            bytes = bytes,
            sha256Checksum = SalarySlipFormatter.computeSha256Hex(bytes),
            pageCount = pc.pageNumber,
            suggestedFileName = "ExitReport_${report.type.name}.pdf",
        )
    }

    internal fun renderExitDocumentPagesToBitmaps(payload: ExitDocumentPdfPayload): List<Bitmap> {
        val bitmaps = mutableListOf<Bitmap>()
        val pc = PagedCanvas(
            onStartPage = {
                val bmp = Bitmap.createBitmap(PAGE_WIDTH, PAGE_HEIGHT, Bitmap.Config.ARGB_8888)
                bitmaps += bmp
                Canvas(bmp).also { it.drawColor(Color.WHITE) }
            },
            onFinishPage = {},
        )
        renderExitDocument(payload, pc)
        return bitmaps
    }

    internal fun renderReportPagesToBitmaps(hospitalName: String, report: ExitReportResult): List<Bitmap> {
        val bitmaps = mutableListOf<Bitmap>()
        val pc = PagedCanvas(
            onStartPage = {
                val bmp = Bitmap.createBitmap(PAGE_WIDTH, PAGE_HEIGHT, Bitmap.Config.ARGB_8888)
                bitmaps += bmp
                Canvas(bmp).also { it.drawColor(Color.WHITE) }
            },
            onFinishPage = {},
        )
        renderReport(hospitalName, report, pc)
        return bitmaps
    }

    private fun drawFooter(canvas: Canvas, ref: String, pageNumber: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 8.5f }
        canvas.drawLine(MARGIN, PAGE_HEIGHT - 36f, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 36f, Paint().apply { color = COLOR_BORDER })
        canvas.drawText("MedStaff Exit Management | Ref: $ref | Offline Local Copy", MARGIN, PAGE_HEIGHT - 22f, p)
        canvas.drawText("Page $pageNumber", PAGE_WIDTH - MARGIN - 38f, PAGE_HEIGHT - 22f, p)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val words = text.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""
        for (w in words) {
            val candidate = if (current.isEmpty()) w else "$current $w"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines += current
                current = w
            }
        }
        if (current.isNotEmpty()) lines += current
        return lines
    }
}
