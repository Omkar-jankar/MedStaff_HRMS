package com.example.services

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.GeneratedReportData
import com.example.models.ReportColumnType
import com.example.models.ReportConstants
import com.example.models.ReportExportFormat
import com.example.models.safeReportFileSlug
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Print-ready A4 PDF generator for Phase 28 centralized reports.
 *
 * - Uses StaticLayout for accurate wrapping of English, Marathi (Devanagari), and long names.
 * - Automatically picks A4 Landscape for wide tables (>= 5 cols) or Portrait for compact tables.
 * - Repeats table column headers on every page, renders summary metrics, INR formatting,
 *   pending/offline notices, SHA-256 footer checksum, and exact "Page X of Y" numbering.
 */
object ReportPdfExporter {

    private val NAVY = Color.rgb(19, 64, 116)
    private val TEAL = Color.rgb(15, 118, 110)
    private val TEXT_DARK = Color.rgb(17, 24, 39)
    private val TEXT_MUTED = Color.rgb(75, 85, 99)
    private val ZEBRA_BG = Color.rgb(245, 248, 252)
    private val SUMMARY_BG = Color.rgb(236, 244, 249)
    private val BORDER = Color.rgb(209, 213, 219)
    private val WARN_BG = Color.rgb(254, 243, 199)
    private val WARN_FG = Color.rgb(146, 64, 14)

    fun export(report: GeneratedReportData): GeneratedExportFile {
        val isLandscape = report.columns.size >= 5
        val pageWidth = if (isLandscape) 842 else 595
        val pageHeight = if (isLandscape) 595 else 842
        val pdf = PdfDocument()
        try {
            val renderResult = renderPages(report, pageWidth, pageHeight) { pNum, w, h ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, pNum).create())
                page.canvas to { pdf.finishPage(page) }
            }
            val baos = ByteArrayOutputStream()
            pdf.writeTo(baos)
            val bytes = baos.toByteArray()
            val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
            val dateSlug = report.generatedAtIso.replace("-", "").ifBlank { "export" }
            val fileName = "${report.reportType.title.safeReportFileSlug()}_$dateSlug.pdf"

            return GeneratedExportFile(
                bytes = bytes,
                fileName = fileName,
                mimeType = ReportConstants.MIME_PDF,
                format = ReportExportFormat.PDF,
                rowCount = renderResult.rowCount,
                sha256Checksum = sha256,
                truncated = renderResult.truncated,
            )
        } finally {
            pdf.close()
        }
    }

    internal data class PdfRenderStats(
        val pageCount: Int,
        val rowCount: Int,
        val truncated: Boolean,
        val isLandscape: Boolean,
    )

    internal fun renderPages(
        report: GeneratedReportData,
        pageWidth: Int = if (report.columns.size >= 5) 842 else 595,
        pageHeight: Int = if (report.columns.size >= 5) 595 else 842,
        startPage: (pageNumber: Int, width: Int, height: Int) -> Pair<android.graphics.Canvas, () -> Unit>,
    ): PdfRenderStats {
        val cappedRows = if (report.rows.size > ReportConstants.MAX_EXPORT_ROWS) {
            report.rows.take(ReportConstants.MAX_EXPORT_ROWS)
        } else {
            report.rows
        }
        val truncated = report.rows.size > cappedRows.size

        val isLandscape = report.columns.size >= 5
        val marginX = 28f
        val marginTop = 28f
        val footerHeight = 26f
        val contentWidth = pageWidth - (marginX * 2)
        val maxContentY = pageHeight - footerHeight - 10f

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 14f
            isFakeBoldText = true
        }
        val subWhitePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(219, 234, 254)
            textSize = 8.5f
        }
        val headerCellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.2f
            isFakeBoldText = true
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 8f
        }
        val bodyBoldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 8f
            isFakeBoldText = true
        }
        val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 7.5f
        }
        val warnPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = WARN_FG
            textSize = 7.8f
            isFakeBoldText = true
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = BORDER
            strokeWidth = 0.6f
        }

        val cols = report.columns
        val totalWeight = cols.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
        val colWidths = cols.map { (it.weight / totalWeight) * contentWidth }

        fun makeLayout(text: String, paint: TextPaint, width: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): StaticLayout {
            val w = width.toInt().coerceAtLeast(24)
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, w)
                .setAlignment(align)
                .setLineSpacing(1.2f, 1.0f)
                .setIncludePad(false)
                .build()
        }

        // Pre-compute table header height
        val headerLayouts = cols.mapIndexed { i, col ->
            val align = if (col.type in setOf(ReportColumnType.NUMBER, ReportColumnType.CURRENCY_INR, ReportColumnType.PERCENT)) {
                Layout.Alignment.ALIGN_OPPOSITE
            } else {
                Layout.Alignment.ALIGN_NORMAL
            }
            makeLayout(col.label, headerCellPaint, colWidths[i] - 8f, align)
        }
        val tableHeaderHeight = (headerLayouts.maxOfOrNull { it.height } ?: 12) + 10f

        // Pre-compute row pages so we can print exact "Page X of Y"
        data class PreparedRow(val layouts: List<StaticLayout>, val height: Float, val originalIndex: Int)
        val pages = mutableListOf<List<PreparedRow>>()
        var currentPageRows = mutableListOf<PreparedRow>()

        val firstPageIntroHeight = 64f +
            (if (report.isFromCache || report.hasPendingRecords || truncated) 20f else 0f) +
            (if (report.summaryMetrics.isNotEmpty()) 38f else 0f)
        val nextPageIntroHeight = 30f

        var cursorY = marginTop + firstPageIntroHeight + tableHeaderHeight

        cappedRows.forEachIndexed { rIdx, row ->
            val cellLayouts = cols.mapIndexed { cIdx, col ->
                val raw = row.cells.getOrElse(cIdx) { "" }
                val formatted = when (col.type) {
                    ReportColumnType.CURRENCY_INR -> SalarySlipFormatter.formatInrIndian(raw)
                    ReportColumnType.PERCENT -> if (raw.endsWith("%")) raw else "$raw%"
                    else -> raw
                }
                val align = if (col.type in setOf(ReportColumnType.NUMBER, ReportColumnType.CURRENCY_INR, ReportColumnType.PERCENT)) {
                    Layout.Alignment.ALIGN_OPPOSITE
                } else {
                    Layout.Alignment.ALIGN_NORMAL
                }
                makeLayout(formatted, bodyPaint, colWidths[cIdx] - 8f, align)
            }
            val rowH = (cellLayouts.maxOfOrNull { it.height } ?: 10) + 8f
            if (cursorY + rowH > maxContentY && currentPageRows.isNotEmpty()) {
                pages.add(currentPageRows)
                currentPageRows = mutableListOf()
                cursorY = marginTop + nextPageIntroHeight + tableHeaderHeight
            }
            currentPageRows.add(PreparedRow(cellLayouts, rowH, rIdx))
            cursorY += rowH
        }
        pages.add(currentPageRows)

        val totalPages = pages.size
        pages.forEachIndexed { pIdx, pageRows ->
            val (canvas, finishPage) = startPage(pIdx + 1, pageWidth, pageHeight)
            var y = marginTop

                if (pIdx == 0) {
                    // Full navy hero header
                    fillPaint.color = NAVY
                    canvas.drawRect(marginX, y, marginX + contentWidth, y + 58f, fillPaint)
                    fillPaint.color = TEAL
                    canvas.drawRect(marginX, y + 54f, marginX + contentWidth, y + 58f, fillPaint)

                    canvas.save()
                    canvas.translate(marginX + 12f, y + 8f)
                    makeLayout(report.hospitalName, titlePaint, contentWidth - 200f).draw(canvas)
                    canvas.restore()

                    canvas.save()
                    canvas.translate(marginX + 12f, y + 28f)
                    makeLayout(report.reportType.title, subWhitePaint, contentWidth - 200f).draw(canvas)
                    canvas.restore()

                    val rightMeta = "Generated: ${report.generatedAtIso}\n${if (report.isSelfOnlyScope) "Self-Only Scope" else "Authorized Scope"}"
                    canvas.save()
                    canvas.translate(pageWidth - marginX - 180f, y + 12f)
                    makeLayout(rightMeta, subWhitePaint, 168f, Layout.Alignment.ALIGN_OPPOSITE).draw(canvas)
                    canvas.restore()

                    canvas.save()
                    canvas.translate(marginX + 12f, y + 41f)
                    makeLayout("Filters: ${report.filtersSummary}", subWhitePaint, contentWidth - 24f).draw(canvas)
                    canvas.restore()
                    y += 62f

                    val notices = buildList {
                        if (report.isFromCache) add("OFFLINE CACHED SNAPSHOT")
                        if (report.hasPendingRecords) add("CONTAINS DRAFT / PENDING RECORDS")
                        if (truncated) add("TRUNCATED AT ${ReportConstants.MAX_EXPORT_ROWS} ROWS")
                    }
                    if (notices.isNotEmpty()) {
                        fillPaint.color = WARN_BG
                        canvas.drawRect(marginX, y, marginX + contentWidth, y + 16f, fillPaint)
                        canvas.save()
                        canvas.translate(marginX + 8f, y + 3.5f)
                        makeLayout(notices.joinToString("  •  "), warnPaint, contentWidth - 16f).draw(canvas)
                        canvas.restore()
                        y += 20f
                    }

                    if (report.summaryMetrics.isNotEmpty()) {
                        val metrics = report.summaryMetrics.take(5)
                        val boxW = contentWidth / metrics.size
                        fillPaint.color = SUMMARY_BG
                        canvas.drawRect(marginX, y, marginX + contentWidth, y + 32f, fillPaint)
                        canvas.drawRect(marginX, y, marginX + contentWidth, y + 32f, strokePaint)
                        metrics.forEachIndexed { idx, m ->
                            val bx = marginX + idx * boxW
                            if (idx > 0) canvas.drawLine(bx, y, bx, y + 32f, strokePaint)
                            canvas.save()
                            canvas.translate(bx + 6f, y + 4f)
                            makeLayout(m.label, mutedPaint, boxW - 12f).draw(canvas)
                            canvas.restore()
                            canvas.save()
                            canvas.translate(bx + 6f, y + 16f)
                            makeLayout(m.value, bodyBoldPaint, boxW - 12f).draw(canvas)
                            canvas.restore()
                        }
                        y += 38f
                    }
                } else {
                    // Compact continuation header
                    fillPaint.color = NAVY
                    canvas.drawRect(marginX, y, marginX + contentWidth, y + 24f, fillPaint)
                    canvas.save()
                    canvas.translate(marginX + 10f, y + 6f)
                    makeLayout("${report.hospitalName}  —  ${report.reportType.title} (cont.)", subWhitePaint, contentWidth - 20f).draw(canvas)
                    canvas.restore()
                    y += 30f
                }

                // Repeating table header
                if (cols.isNotEmpty()) {
                    fillPaint.color = NAVY
                    canvas.drawRect(marginX, y, marginX + contentWidth, y + tableHeaderHeight, fillPaint)
                    var x = marginX
                    cols.forEachIndexed { cIdx, _ ->
                        canvas.save()
                        canvas.translate(x + 4f, y + 5f)
                        headerLayouts[cIdx].draw(canvas)
                        canvas.restore()
                        x += colWidths[cIdx]
                    }
                    y += tableHeaderHeight
                }

                if (pageRows.isEmpty() && pIdx == 0) {
                    canvas.save()
                    canvas.translate(marginX + 12f, y + 18f)
                    makeLayout("No records match the selected filters.", mutedPaint, contentWidth - 24f).draw(canvas)
                    canvas.restore()
                } else {
                    pageRows.forEach { pRow ->
                        if (pRow.originalIndex % 2 == 1) {
                            fillPaint.color = ZEBRA_BG
                            canvas.drawRect(marginX, y, marginX + contentWidth, y + pRow.height, fillPaint)
                        }
                        var x = marginX
                        pRow.layouts.forEachIndexed { cIdx, layout ->
                            canvas.save()
                            canvas.translate(x + 4f, y + 4f)
                            layout.draw(canvas)
                            canvas.restore()
                            x += colWidths[cIdx]
                        }
                        canvas.drawLine(marginX, y + pRow.height, marginX + contentWidth, y + pRow.height, strokePaint)
                        y += pRow.height
                    }
                }

                // Footer
                val footY = pageHeight - footerHeight
                canvas.drawLine(marginX, footY, marginX + contentWidth, footY, strokePaint)
                canvas.save()
                canvas.translate(marginX, footY + 6f)
                makeLayout("Records: ${cappedRows.size}  |  MedStaff HRMS  |  Confidential", mutedPaint, contentWidth - 120f).draw(canvas)
                canvas.restore()
                canvas.save()
                canvas.translate(pageWidth - marginX - 110f, footY + 6f)
                makeLayout("Page ${pIdx + 1} of $totalPages", mutedPaint, 110f, Layout.Alignment.ALIGN_OPPOSITE).draw(canvas)
                canvas.restore()

                finishPage()
            }

            return PdfRenderStats(
                pageCount = totalPages,
                rowCount = cappedRows.size,
                truncated = truncated,
                isLandscape = isLandscape,
            )
    }
}

/**
 * Android PrintManager adapter for printing generated Phase 28 PDF reports directly.
 */
class ReportPrintAdapter(
    private val fileName: String,
    private val pdfBytes: ByteArray,
) : PrintDocumentAdapter() {

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(fileName)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onWriteCancelled()
            return
        }
        try {
            FileOutputStream(destination.fileDescriptor).use { it.write(pdfBytes) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message ?: "Unable to print report.")
        }
    }
}
