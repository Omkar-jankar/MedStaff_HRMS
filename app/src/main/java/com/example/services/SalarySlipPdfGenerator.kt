package com.example.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.PayrollLineBreakdown
import com.example.models.Phase22ReportResult
import com.example.models.SalarySlipConstants
import com.example.models.SalarySlipPdfSnapshot
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Local, offline, print-ready A4 PDF generator for Salary Slips and Payroll Reports.
 * Uses Android's built-in PdfDocument API and ZXing Core (no paid PDF service, no internet).
 * NEVER recalculates finalized payroll values; strictly renders snapshot data.
 */
object SalarySlipPdfGenerator {

    private const val PAGE_WIDTH = 595 // A4 points
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 32f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN * 2f)
    private const val FOOTER_RESERVED = 44f
    private const val MAX_Y = PAGE_HEIGHT - FOOTER_RESERVED

    private val COLOR_NAVY = Color.rgb(11, 31, 58)
    private val COLOR_CYAN = Color.rgb(0, 151, 167)
    private val COLOR_CYAN_TINT = Color.rgb(228, 245, 248)
    private val COLOR_SLATE_BG = Color.rgb(244, 247, 250)
    private val COLOR_BORDER = Color.rgb(203, 213, 225)
    private val COLOR_TEXT_PRIMARY = Color.rgb(15, 23, 42)
    private val COLOR_TEXT_MUTED = Color.rgb(71, 85, 105)
    private val COLOR_ERROR = Color.rgb(185, 28, 28)

    data class GeneratedPdfResult(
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

        fun startPage(isContinuation: Boolean = false) {
            if (hasOpenPage) onFinishPage()
            pageNumber++
            canvas = onStartPage(pageNumber)
            hasOpenPage = true
            y = MARGIN
            if (isContinuation) {
                val pBar = Paint().apply { color = COLOR_NAVY }
                canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 4f, pBar)
                y += 14f
            }
        }

        fun ensureSpace(needed: Float, onNewPage: (() -> Unit)? = null) {
            if (y + needed > MAX_Y) {
                startPage(isContinuation = true)
                onNewPage?.invoke()
            }
        }

        fun finishCurrent() {
            if (hasOpenPage) {
                onFinishPage()
                hasOpenPage = false
            }
        }
    }

    private fun renderSalarySlip(
        context: Context?,
        snapshot: SalarySlipPdfSnapshot,
        pc: PagedCanvas,
    ) {
        pc.startPage()
        val logo = if (context != null) loadOptionalLocalLogo(context, snapshot.hospitalLogoPath) else null
        try {
            drawHospitalHeader(pc, snapshot, logo)
            drawEmployeeInfoBox(pc, snapshot)
            drawSalarySummaryCards(pc, snapshot)
            drawComponentSection(pc, "EARNINGS BREAKDOWN", snapshot.earnings, snapshot.currency, false, snapshot.slipNumber)
            drawComponentSection(pc, "DEDUCTIONS BREAKDOWN", snapshot.deductions, snapshot.currency, true, snapshot.slipNumber)
            drawAttendanceSummary(pc, snapshot)
            drawSalaryInWordsAndMeta(pc, snapshot)

            // Draw optional non-sensitive QR code
            if (!snapshot.qrPayload.isNullOrBlank()) {
                drawQrBlock(pc, snapshot.qrPayload, snapshot.qrStatusLabel)
            }

            // Finish and write footer with page number on last page
            drawFooter(pc.canvas, snapshot.slipNumber, snapshot.slipVersion, pc.pageNumber)
            pc.finishCurrent()
        } finally {
            logo?.recycle()
        }
    }

    fun generateSalarySlipPdf(
        context: Context? = null,
        snapshot: SalarySlipPdfSnapshot,
    ): GeneratedPdfResult {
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
            renderSalarySlip(context, snapshot, pc)
            doc.writeTo(out)
        } finally {
            doc.close()
        }
        val bytes = out.toByteArray()
        val safeCode = snapshot.employeeCode.ifBlank { "EMP" }.replace(Regex("[^A-Za-z0-9_-]"), "")
        val safePeriod = snapshot.periodCode.ifBlank { "PERIOD" }.replace(Regex("[^A-Za-z0-9_-]"), "")
        return GeneratedPdfResult(
            bytes = bytes,
            sha256Checksum = SalarySlipFormatter.computeSha256Hex(bytes),
            pageCount = pc.pageNumber,
            suggestedFileName = "SalarySlip_${safeCode}_${safePeriod}_v${snapshot.slipVersion}.pdf",
        )
    }

    internal fun renderSalarySlipPagesToBitmaps(
        context: Context? = null,
        snapshot: SalarySlipPdfSnapshot,
    ): List<Bitmap> {
        val bitmaps = mutableListOf<Bitmap>()
        val pc = PagedCanvas(
            onStartPage = {
                val bmp = Bitmap.createBitmap(PAGE_WIDTH, PAGE_HEIGHT, Bitmap.Config.ARGB_8888)
                bitmaps += bmp
                Canvas(bmp).also { it.drawColor(Color.WHITE) }
            },
            onFinishPage = {},
        )
        renderSalarySlip(context, snapshot, pc)
        return bitmaps
    }

    private fun renderPayrollReport(
        hospitalName: String,
        hospitalSubtitle: String,
        report: Phase22ReportResult,
        generatedAtIso: String,
        pc: PagedCanvas,
    ) {
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 15f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(207, 250, 254); textSize = 9.5f }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_PRIMARY; textSize = 8.2f }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY; textSize = 8.2f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val hdrFill = Paint().apply { color = COLOR_CYAN_TINT }
        val stripeFill = Paint().apply { color = COLOR_SLATE_BG }
        val borderPaint = Paint().apply { color = COLOR_BORDER; style = Paint.Style.STROKE; strokeWidth = 0.7f }
        val colCount = report.headers.size.coerceAtLeast(1)
        val colW = CONTENT_WIDTH / colCount

        fun drawTableHeader() {
            pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + 20f, hdrFill)
            pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + 20f, borderPaint)
            report.headers.forEachIndexed { idx, h ->
                drawClippedText(pc.canvas, h, MARGIN + idx * colW + 4f, pc.y + 13f, colW - 8f, boldPaint)
            }
            pc.y += 20f
        }

        pc.startPage()
        // Header banner
        val banner = RectF(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + 62f)
        pc.canvas.drawRoundRect(banner, 6f, 6f, Paint().apply { color = COLOR_NAVY })
        drawWrappedText(pc.canvas, hospitalName, MARGIN + 14f, pc.y + 20f, CONTENT_WIDTH - 28f, titlePaint, 16f)
        drawClippedText(pc.canvas, hospitalSubtitle.ifBlank { report.title }, MARGIN + 14f, pc.y + 38f, CONTENT_WIDTH - 28f, subPaint)
        drawClippedText(pc.canvas, "Period: ${report.periodLabel} | Generated: $generatedAtIso", MARGIN + 14f, pc.y + 52f, CONTENT_WIDTH - 28f, subPaint)
        pc.y += 72f

        // Meta strip
        val statusColor = if (report.isOfficialFinalized) COLOR_CYAN else COLOR_ERROR
        pc.canvas.drawText(
            if (report.isOfficialFinalized) "OFFICIAL FINALIZED PAYROLL REPORT" else "DRAFT / PREVIEW REPORT — NOT FOR OFFICIAL DISTRIBUTION",
            MARGIN, pc.y + 10f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = statusColor; textSize = 9f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) },
        )
        pc.y += 16f
        pc.y = drawWrappedText(pc.canvas, "Report: ${report.title} | Filters: ${report.filtersSummary}", MARGIN, pc.y + 8f, CONTENT_WIDTH, textPaint, 11f) + 6f

        // Summary row
        pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + 26f, stripeFill)
        pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + 26f, borderPaint)
        val sW = CONTENT_WIDTH / report.summaryTotals.size.coerceAtLeast(1)
        report.summaryTotals.forEachIndexed { i, (k, v) ->
            val x = MARGIN + i * sW + 6f
            drawClippedText(pc.canvas, k, x, pc.y + 10f, sW - 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_MUTED; textSize = 7.5f })
            drawClippedText(pc.canvas, v, x, pc.y + 21f, sW - 10f, boldPaint)
        }
        pc.y += 34f

        drawTableHeader()
        report.rows.forEachIndexed { rIdx, row ->
            val needed = 18f
            if (pc.y + needed > MAX_Y) {
                drawReportFooter(pc.canvas, report.title, pc.pageNumber)
                pc.startPage(isContinuation = true)
                drawTableHeader()
            }
            if (rIdx % 2 == 1) {
                pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + needed, stripeFill)
            }
            pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + needed, borderPaint)
            row.cols.forEachIndexed { cIdx, cell ->
                drawClippedText(pc.canvas, cell, MARGIN + cIdx * colW + 4f, pc.y + 12f, colW - 8f, textPaint)
            }
            pc.y += needed
        }
        if (report.rows.isEmpty()) {
            pc.y += 14f
            pc.canvas.drawText("No records matched the selected filters.", MARGIN + 6f, pc.y, textPaint)
            pc.y += 12f
        }

        pc.y += 14f
        pc.ensureSpace(28f)
        pc.y = drawWrappedText(
            pc.canvas,
            SalarySlipConstants.DEFAULT_CONFIDENTIALITY_NOTICE,
            MARGIN, pc.y + 8f, CONTENT_WIDTH,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_MUTED; textSize = 7.5f },
            10f,
        )
        drawReportFooter(pc.canvas, report.title, pc.pageNumber)
        pc.finishCurrent()
    }

    fun generatePayrollReportPdf(
        hospitalName: String,
        hospitalSubtitle: String,
        report: Phase22ReportResult,
        generatedAtIso: String,
    ): GeneratedPdfResult {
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
            renderPayrollReport(hospitalName, hospitalSubtitle, report, generatedAtIso, pc)
            doc.writeTo(out)
        } finally {
            doc.close()
        }
        val bytes = out.toByteArray()
        return GeneratedPdfResult(
            bytes = bytes,
            sha256Checksum = SalarySlipFormatter.computeSha256Hex(bytes),
            pageCount = pc.pageNumber,
            suggestedFileName = "PayrollReport_${report.category.name}_${report.periodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_")}.pdf",
        )
    }

    internal fun renderPayrollReportPagesToBitmaps(
        hospitalName: String,
        hospitalSubtitle: String,
        report: Phase22ReportResult,
        generatedAtIso: String,
    ): List<Bitmap> {
        val bitmaps = mutableListOf<Bitmap>()
        val pc = PagedCanvas(
            onStartPage = {
                val bmp = Bitmap.createBitmap(PAGE_WIDTH, PAGE_HEIGHT, Bitmap.Config.ARGB_8888)
                bitmaps += bmp
                Canvas(bmp).also { it.drawColor(Color.WHITE) }
            },
            onFinishPage = {},
        )
        renderPayrollReport(hospitalName, hospitalSubtitle, report, generatedAtIso, pc)
        return bitmaps
    }

    private fun drawHospitalHeader(pc: PagedCanvas, s: SalarySlipPdfSnapshot, logo: Bitmap?) {
        val headerTop = pc.y
        val bannerHeight = 84f
        pc.canvas.drawRoundRect(
            RectF(MARGIN, headerTop, PAGE_WIDTH - MARGIN, headerTop + bannerHeight),
            6f, 6f, Paint().apply { color = COLOR_NAVY },
        )
        // Cyan accent stripe
        pc.canvas.drawRect(MARGIN, headerTop + bannerHeight - 4f, PAGE_WIDTH - MARGIN, headerTop + bannerHeight, Paint().apply { color = COLOR_CYAN })

        var textLeft = MARGIN + 14f
        if (logo != null) {
            val dest = RectF(MARGIN + 12f, headerTop + 14f, MARGIN + 60f, headerTop + 62f)
            pc.canvas.drawBitmap(logo, null, dest, Paint(Paint.FILTER_BITMAP_FLAG))
            textLeft = MARGIN + 70f
        }
        val textWidth = (PAGE_WIDTH - MARGIN) - textLeft - 115f
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 14.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(226, 232, 240); textSize = 8.2f }
        var ty = headerTop + 21f
        ty = drawWrappedText(pc.canvas, s.hospitalName, textLeft, ty, textWidth, namePaint, 15f)
        if (s.hospitalAddress.isNotBlank()) {
            ty = drawWrappedText(pc.canvas, s.hospitalAddress, textLeft, ty + 1f, textWidth, infoPaint, 10f)
        }
        val contactReg = listOfNotNull(
            s.hospitalContact.takeIf { it.isNotBlank() },
            s.hospitalRegistration.takeIf { it.isNotBlank() }?.let { "Reg: $it" },
        ).joinToString("  |  ")
        if (contactReg.isNotBlank() && ty < headerTop + bannerHeight - 10f) {
            drawClippedText(pc.canvas, contactReg, textLeft, ty + 1f, textWidth, infoPaint)
        }

        // Right-aligned title badge
        val badgeRight = PAGE_WIDTH - MARGIN - 12f
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(165, 243, 252); textSize = 12f; textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 8f; textAlign = Paint.Align.RIGHT }
        pc.canvas.drawText("SALARY SLIP", badgeRight, headerTop + 26f, titlePaint)
        pc.canvas.drawText(s.periodLabel, badgeRight, headerTop + 40f, metaPaint)
        pc.canvas.drawText("No: ${s.slipNumber}", badgeRight, headerTop + 53f, metaPaint)
        pc.canvas.drawText("Version: v${s.slipVersion} (Finalized)", badgeRight, headerTop + 65f, metaPaint)

        pc.y = headerTop + bannerHeight + 12f
    }

    private fun drawEmployeeInfoBox(pc: PagedCanvas, s: SalarySlipPdfSnapshot) {
        val boxTop = pc.y
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_MUTED; textSize = 7.6f }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_PRIMARY; textSize = 9f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pairsLeft = listOf(
            "Employee Name" to s.employeeName,
            "Employee ID" to s.employeeCode,
            "Department" to s.departmentName,
            "Designation" to s.designationName,
        )
        val pairsRight = listOf(
            "Employment Type" to s.employmentType,
            "Joining Date" to s.joiningDateIso,
            "Payroll Period" to s.periodCode,
            "Slip Number" to s.slipNumber,
        )
        val rowH = 22f
        val height = (pairsLeft.size * rowH) + 12f
        pc.ensureSpace(height)
        val boxRect = RectF(MARGIN, boxTop, PAGE_WIDTH - MARGIN, boxTop + height)
        pc.canvas.drawRoundRect(boxRect, 4f, 4f, Paint().apply { color = COLOR_SLATE_BG })
        pc.canvas.drawRoundRect(boxRect, 4f, 4f, Paint().apply { color = COLOR_BORDER; style = Paint.Style.STROKE; strokeWidth = 0.8f })

        val midX = MARGIN + (CONTENT_WIDTH / 2f)
        val colW = (CONTENT_WIDTH / 2f) - 16f
        for (i in pairsLeft.indices) {
            val ry = boxTop + 14f + (i * rowH)
            pc.canvas.drawText(pairsLeft[i].first, MARGIN + 10f, ry, labelPaint)
            drawClippedText(pc.canvas, pairsLeft[i].second.ifBlank { "—" }, MARGIN + 10f, ry + 11f, colW, valuePaint)
            pc.canvas.drawText(pairsRight[i].first, midX + 8f, ry, labelPaint)
            drawClippedText(pc.canvas, pairsRight[i].second.ifBlank { "—" }, midX + 8f, ry + 11f, colW, valuePaint)
        }
        pc.y = boxTop + height + 10f
    }

    private fun drawSalarySummaryCards(pc: PagedCanvas, s: SalarySlipPdfSnapshot) {
        val height = 46f
        pc.ensureSpace(height + 6f)
        val items = listOf(
            "Basic Salary" to SalarySlipFormatter.formatInrIndian(s.basicSalary, s.currency),
            "Total Earnings" to SalarySlipFormatter.formatInrIndian(s.totalEarnings, s.currency),
            "Gross Salary" to SalarySlipFormatter.formatInrIndian(s.grossSalary, s.currency),
            "Total Deductions" to SalarySlipFormatter.formatInrIndian(s.totalDeductions, s.currency),
            "NET SALARY" to SalarySlipFormatter.formatInrIndian(s.netSalary, s.currency),
        )
        val gap = 6f
        val cardW = (CONTENT_WIDTH - gap * (items.size - 1)) / items.size
        items.forEachIndexed { i, (label, value) ->
            val left = MARGIN + i * (cardW + gap)
            val rect = RectF(left, pc.y, left + cardW, pc.y + height)
            val isNet = i == items.lastIndex
            pc.canvas.drawRoundRect(rect, 4f, 4f, Paint().apply { color = if (isNet) COLOR_NAVY else COLOR_CYAN_TINT })
            pc.canvas.drawText(
                label, left + 7f, pc.y + 15f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (isNet) Color.rgb(165, 243, 252) else COLOR_TEXT_MUTED; textSize = 7f },
            )
            drawClippedText(
                pc.canvas, value, left + 7f, pc.y + 32f, cardW - 12f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isNet) Color.WHITE else COLOR_TEXT_PRIMARY
                    textSize = 9.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                },
            )
        }
        pc.y += height + 6f
        val payInfo = buildString {
            append("Payment Status: ").append(s.paymentStatus)
            if (!s.paidDateIso.isNullOrBlank()) append("  |  Payment Date: ").append(s.paidDateIso)
        }
        pc.canvas.drawText(
            payInfo, MARGIN, pc.y + 9f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (s.paymentStatus == "ON_HOLD") COLOR_ERROR else COLOR_CYAN
                textSize = 8.4f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            },
        )
        pc.y += 18f
    }

    private fun drawComponentSection(
        pc: PagedCanvas,
        title: String,
        lines: List<PayrollLineBreakdown>,
        currency: String,
        isDeduction: Boolean,
        slipNumber: String,
    ) {
        if (lines.isEmpty()) return // Do not display empty component rows unnecessarily
        val secPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_NAVY; textSize = 9.2f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val hdrBg = Paint().apply { color = COLOR_CYAN_TINT }
        val rowBorder = Paint().apply { color = COLOR_BORDER; style = Paint.Style.STROKE; strokeWidth = 0.6f }
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_PRIMARY; textSize = 8.4f }
        val txtRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDeduction) COLOR_ERROR else COLOR_TEXT_PRIMARY; textSize = 8.4f; textAlign = Paint.Align.RIGHT
        }

        fun drawHdr() {
            pc.canvas.drawText(title, MARGIN, pc.y + 10f, secPaint)
            pc.y += 14f
            pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + 18f, hdrBg)
            pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + 18f, rowBorder)
            val b = Paint(txt).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            pc.canvas.drawText("Component Name", MARGIN + 8f, pc.y + 12f, b)
            pc.canvas.drawText("Code", MARGIN + CONTENT_WIDTH * 0.56f, pc.y + 12f, b)
            pc.canvas.drawText("Amount", PAGE_WIDTH - MARGIN - 8f, pc.y + 12f, Paint(b).apply { textAlign = Paint.Align.RIGHT })
            pc.y += 18f
        }

        pc.ensureSpace(44f) { drawReportFooter(pc.canvas, slipNumber, pc.pageNumber) }
        drawHdr()
        lines.forEachIndexed { idx, line ->
            val needed = 18f
            if (pc.y + needed > MAX_Y) {
                drawFooter(pc.canvas, slipNumber, 0, pc.pageNumber)
                pc.startPage(isContinuation = true)
                drawHdr()
            }
            if (idx % 2 == 1) {
                pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + needed, Paint().apply { color = COLOR_SLATE_BG })
            }
            pc.canvas.drawRect(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + needed, rowBorder)
            drawClippedText(pc.canvas, line.componentName.ifBlank { line.componentCode }, MARGIN + 8f, pc.y + 12f, CONTENT_WIDTH * 0.52f, txt)
            drawClippedText(pc.canvas, line.componentCode.ifBlank { "—" }, MARGIN + CONTENT_WIDTH * 0.56f, pc.y + 12f, CONTENT_WIDTH * 0.22f, txt)
            val formatted = SalarySlipFormatter.formatInrIndian(line.amount, currency)
            pc.canvas.drawText(formatted, PAGE_WIDTH - MARGIN - 8f, pc.y + 12f, txtRight)
            pc.y += needed
        }
        pc.y += 10f
    }

    private fun drawAttendanceSummary(pc: PagedCanvas, s: SalarySlipPdfSnapshot) {
        val height = 56f
        pc.ensureSpace(height + 16f)
        pc.canvas.drawText(
            "ATTENDANCE & LEAVE SUMMARY", MARGIN, pc.y + 10f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_NAVY; textSize = 9.2f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) },
        )
        pc.y += 14f
        val rect = RectF(MARGIN, pc.y, PAGE_WIDTH - MARGIN, pc.y + height)
        pc.canvas.drawRoundRect(rect, 4f, 4f, Paint().apply { color = COLOR_SLATE_BG })
        pc.canvas.drawRoundRect(rect, 4f, 4f, Paint().apply { color = COLOR_BORDER; style = Paint.Style.STROKE; strokeWidth = 0.7f })

        val metrics = listOf(
            "Working Days" to s.totalWorkingDays,
            "Present Days" to s.presentDays,
            "Absent Days" to s.absentDays,
            "Paid Leave" to s.paidLeaveDays,
            "Unpaid Leave" to s.unpaidLeaveDays,
            "Half Days" to s.halfDays.toString(),
            "Outdoor Duty" to "${s.outdoorDutyDays} d",
            "Approved OT" to "${s.approvedOtHours} hrs",
        )
        val colW = CONTENT_WIDTH / 4f
        val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_MUTED; textSize = 7.4f }
        val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_PRIMARY; textSize = 9f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        metrics.forEachIndexed { i, (k, v) ->
            val col = i % 4
            val row = i / 4
            val x = MARGIN + col * colW + 10f
            val y = pc.y + 15f + row * 26f
            pc.canvas.drawText(k, x, y, lblP)
            pc.canvas.drawText(v, x, y + 11f, valP)
        }
        pc.y += height + 12f
    }

    private fun drawSalaryInWordsAndMeta(pc: PagedCanvas, s: SalarySlipPdfSnapshot) {
        pc.ensureSpace(64f)
        val words = SalarySlipFormatter.amountToWordsIndian(s.netSalary, s.currency)
        val boxTop = pc.y
        val boxPaint = Paint().apply { color = COLOR_CYAN_TINT }
        val wordsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_NAVY; textSize = 9f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_MUTED; textSize = 7.8f }
        pc.canvas.drawRoundRect(RectF(MARGIN, boxTop, PAGE_WIDTH - MARGIN, boxTop + 34f), 4f, 4f, boxPaint)
        pc.canvas.drawText("Net Salary in Words:", MARGIN + 10f, boxTop + 12f, labelPaint)
        pc.y = drawWrappedText(pc.canvas, words, MARGIN + 10f, boxTop + 24f, CONTENT_WIDTH - 20f, wordsPaint, 11f) + 12f
        val metaLine = "Period: ${s.periodLabel}  |  Generated: ${s.generatedDateIso}  |  Slip Version: v${s.slipVersion}  |  Source: Finalized Payroll Snapshot"
        pc.y = drawWrappedText(pc.canvas, metaLine, MARGIN, pc.y + 4f, CONTENT_WIDTH, labelPaint, 10f) + 4f
        pc.y = drawWrappedText(pc.canvas, s.confidentialityNotice, MARGIN, pc.y + 2f, CONTENT_WIDTH, Paint(labelPaint).apply { textSize = 7.2f }, 9.5f) + 8f
    }

    private fun drawQrBlock(pc: PagedCanvas, payload: String, label: String) {
        val qrSize = 74f
        pc.ensureSpace(qrSize + 18f)
        val qrBmp = createQrBitmap(payload, 160)
        if (qrBmp != null) {
            val top = pc.y
            val rect = RectF(MARGIN, top, PAGE_WIDTH - MARGIN, top + qrSize + 12f)
            pc.canvas.drawRoundRect(rect, 4f, 4f, Paint().apply { color = COLOR_SLATE_BG })
            pc.canvas.drawRoundRect(rect, 4f, 4f, Paint().apply { color = COLOR_BORDER; style = Paint.Style.STROKE; strokeWidth = 0.7f })
            pc.canvas.drawBitmap(qrBmp, null, RectF(MARGIN + 8f, top + 6f, MARGIN + 8f + qrSize, top + 6f + qrSize), null)
            qrBmp.recycle()
            val tx = MARGIN + qrSize + 20f
            val tw = CONTENT_WIDTH - qrSize - 28f
            pc.canvas.drawText(
                "OPTIONAL REFERENCE QR (NO SENSITIVE DATA ENCODED)", tx, top + 20f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_NAVY; textSize = 8f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) },
            )
            drawWrappedText(
                pc.canvas,
                "$label\nPublic verification server: NOT_CONFIGURED",
                tx, top + 34f, tw,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ERROR; textSize = 7.6f },
                11f,
            )
            pc.y = top + qrSize + 18f
        }
    }

    private fun createQrBitmap(payload: String, sizePx: Int): Bitmap? = try {
        val hints = mapOf(EncodeHintType.MARGIN to 1)
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) COLOR_NAVY else Color.WHITE)
            }
        }
        bmp
    } catch (_: Exception) {
        null
    }

    private fun loadOptionalLocalLogo(context: Context, logoPath: String?): Bitmap? {
        if (logoPath.isNullOrBlank()) return null
        return try {
            when {
                logoPath.startsWith("content://") -> context.contentResolver.openInputStream(Uri.parse(logoPath))?.use {
                    BitmapFactory.decodeStream(it)
                }
                else -> {
                    val f = File(logoPath)
                    if (f.exists() && f.canRead()) BitmapFactory.decodeFile(f.absolutePath) else null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun drawFooter(canvas: Canvas, slipNumber: String, version: Int, pageNum: Int) {
        val fy = PAGE_HEIGHT - 20f
        canvas.drawLine(MARGIN, fy - 12f, PAGE_WIDTH - MARGIN, fy - 12f, Paint().apply { color = COLOR_BORDER; strokeWidth = 0.6f })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_MUTED; textSize = 7.5f }
        val vText = if (version > 0) " | v$version" else ""
        canvas.drawText("Slip: $slipNumber$vText | Finalized Payroll Snapshot", MARGIN, fy, p)
        canvas.drawText("Page $pageNum", PAGE_WIDTH - MARGIN, fy, Paint(p).apply { textAlign = Paint.Align.RIGHT })
    }

    private fun drawReportFooter(canvas: Canvas, title: String, pageNum: Int) {
        val fy = PAGE_HEIGHT - 20f
        canvas.drawLine(MARGIN, fy - 12f, PAGE_WIDTH - MARGIN, fy - 12f, Paint().apply { color = COLOR_BORDER; strokeWidth = 0.6f })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_MUTED; textSize = 7.5f }
        drawClippedText(canvas, title, MARGIN, fy, CONTENT_WIDTH - 70f, p)
        canvas.drawText("Page $pageNum", PAGE_WIDTH - MARGIN, fy, Paint(p).apply { textAlign = Paint.Align.RIGHT })
    }

    private fun drawClippedText(canvas: Canvas, text: String, x: Float, y: Float, maxWidth: Float, paint: Paint) {
        var display = text
        if (paint.measureText(display) > maxWidth && maxWidth > 12f) {
            while (display.length > 1 && paint.measureText("$display…") > maxWidth) {
                display = display.dropLast(1)
            }
            display = "$display…"
        }
        canvas.drawText(display, x, y, paint)
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        lineHeight: Float,
    ): Float {
        var cy = startY
        text.split("\n").forEach { paragraph ->
            val words = paragraph.split(" ")
            var line = ""
            words.forEach { word ->
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(candidate) <= maxWidth || line.isEmpty()) {
                    line = candidate
                } else {
                    canvas.drawText(line, x, cy, paint)
                    cy += lineHeight
                    line = word
                }
            }
            if (line.isNotEmpty()) {
                canvas.drawText(line, x, cy, paint)
                cy += lineHeight
            }
        }
        return cy
    }
}
