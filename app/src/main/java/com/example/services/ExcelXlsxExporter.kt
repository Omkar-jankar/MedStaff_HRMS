package com.example.services

import com.example.domain.usecase.SalaryCalculationEngine
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.GeneratedReportData
import com.example.models.ReportColumnType
import com.example.models.ReportConstants
import com.example.models.ReportExportFormat
import com.example.models.safeReportFileSlug
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class GeneratedExportFile(
    val bytes: ByteArray,
    val fileName: String,
    val mimeType: String,
    val format: ReportExportFormat,
    val rowCount: Int,
    val sha256Checksum: String,
    val truncated: Boolean = false,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is GeneratedExportFile && fileName == other.fileName && sha256Checksum == other.sha256Checksum)

    override fun hashCode(): Int = 31 * fileName.hashCode() + sha256Checksum.hashCode()
}

/**
 * Pure-JVM genuine OOXML Excel (.xlsx) generator using zero third-party dependencies.
 *
 * Produces a valid standards-compliant ZIP archive with:
 * - [Content_Types].xml, _rels/.rels, xl/workbook.xml, xl/_rels/workbook.xml.rels, xl/styles.xml
 * - Sheet 1: "Summary" (metadata, filters, KPI totals)
 * - Sheet 2: "Data" (styled headers, auto-sized column widths, exact BigDecimal numeric cells,
 *   INR number format "₹"#,##0.00, Marathi Devanagari UTF-8 support)
 * - Strict CWE-1236 formula injection neutralization via SalaryCalculationEngine.sanitizeCsvCell logic.
 */
object ExcelXlsxExporter {

    private const val STYLE_DEFAULT = 0
    private const val STYLE_TITLE = 1
    private const val STYLE_HEADER = 2
    private const val STYLE_TEXT_WRAP = 3
    private const val STYLE_NUMBER_INT = 4
    private const val STYLE_CURRENCY_INR = 5
    private const val STYLE_PERCENT = 6
    private const val STYLE_BOLD_LABEL = 7

    fun export(report: GeneratedReportData): GeneratedExportFile {
        val cappedRows = if (report.rows.size > ReportConstants.MAX_EXPORT_ROWS) {
            report.rows.take(ReportConstants.MAX_EXPORT_ROWS)
        } else {
            report.rows
        }
        val truncated = report.rows.size > cappedRows.size

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun putXml(path: String, xml: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(xml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            putXml("[Content_Types].xml", contentTypesXml())
            putXml("_rels/.rels", rootRelsXml())
            putXml("xl/workbook.xml", workbookXml())
            putXml("xl/_rels/workbook.xml.rels", workbookRelsXml())
            putXml("xl/styles.xml", stylesXml())
            putXml("xl/worksheets/sheet1.xml", buildSummarySheetXml(report, cappedRows.size, truncated))
            putXml("xl/worksheets/sheet2.xml", buildDataSheetXml(report, cappedRows))
        }

        val bytes = baos.toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val dateSlug = report.generatedAtIso.replace("-", "").ifBlank { "export" }
        val fileName = "${report.reportType.title.safeReportFileSlug()}_$dateSlug.xlsx"

        return GeneratedExportFile(
            bytes = bytes,
            fileName = fileName,
            mimeType = ReportConstants.MIME_XLSX,
            format = ReportExportFormat.XLSX,
            rowCount = cappedRows.size,
            sha256Checksum = digest,
            truncated = truncated,
        )
    }

    /**
     * Neutralizes spreadsheet formula injection (CWE-1236) for text cells in OOXML sheets.
     */
    fun sanitizeFormulaText(raw: String): String {
        val trimmed = raw.replace("\r", " ").replace("\n", " ")
        if (trimmed.isEmpty()) return ""
        val first = trimmed.first()
        return if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t') {
            "'$trimmed"
        } else {
            // Also reuse Phase 21 sanitization check on leading control characters
            val check = SalaryCalculationEngine.sanitizeCsvCell(trimmed)
            if (check.startsWith("\"'")) "'$trimmed" else trimmed
        }
    }

    private fun xmlEscape(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        raw.forEach { ch ->
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\t') sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun colLetters(indexZeroBased: Int): String {
        var idx = indexZeroBased
        val sb = StringBuilder()
        while (idx >= 0) {
            sb.insert(0, ('A' + (idx % 26)))
            idx = (idx / 26) - 1
        }
        return sb.toString()
    }

    private fun inlineTextCell(ref: String, raw: String, styleId: Int): String {
        val safe = xmlEscape(sanitizeFormulaText(raw))
        return """<c r="$ref" s="$styleId" t="inlineStr"><is><t xml:space="preserve">$safe</t></is></c>"""
    }

    private fun numericCell(ref: String, value: BigDecimal, styleId: Int): String =
        """<c r="$ref" s="$styleId" t="n"><v>${value.toPlainString()}</v></c>"""

    private fun buildSummarySheetXml(
        report: GeneratedReportData,
        exportedRowCount: Int,
        truncated: Boolean,
    ): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        append("""<cols><col min="1" max="1" width="28" customWidth="1"/><col min="2" max="2" width="54" customWidth="1"/></cols>""")
        append("""<sheetData>""")
        var rowNum = 1
        fun kvRow(label: String, value: String, labelStyle: Int = STYLE_BOLD_LABEL, valueStyle: Int = STYLE_TEXT_WRAP) {
            append("""<row r="$rowNum">""")
            append(inlineTextCell("A$rowNum", label, labelStyle))
            append(inlineTextCell("B$rowNum", value, valueStyle))
            append("""</row>""")
            rowNum++
        }
        kvRow("Hospital", report.hospitalName, STYLE_TITLE, STYLE_TITLE)
        kvRow("Report Title", report.reportType.title, STYLE_BOLD_LABEL, STYLE_TEXT_WRAP)
        kvRow("Category", report.reportType.category.label)
        kvRow("Generated On", report.generatedAtIso)
        kvRow("Filters Applied", report.filtersSummary)
        kvRow("Scope", if (report.isSelfOnlyScope) "Employee Self-Only" else "Authorized Tenant Scope")
        kvRow("Data Source", if (report.isFromCache) "Offline Cached Snapshot" else "Live Firestore Snapshot")
        if (report.hasPendingRecords) {
            kvRow("Notice", "Contains draft/pending records. Not all rows are finalized.")
        }
        kvRow("Total Records", exportedRowCount.toString())
        if (truncated) {
            kvRow("Truncation Notice", "Export capped at ${ReportConstants.MAX_EXPORT_ROWS} rows for device memory safety.")
        }
        rowNum++
        append("""<row r="$rowNum">""")
        append(inlineTextCell("A$rowNum", "Summary Metric", STYLE_HEADER))
        append(inlineTextCell("B$rowNum", "Value", STYLE_HEADER))
        append("""</row>""")
        rowNum++
        report.summaryMetrics.forEach { metric ->
            kvRow(metric.label, metric.value)
        }
        append("""</sheetData></worksheet>""")
    }

    private fun buildDataSheetXml(
        report: GeneratedReportData,
        rows: List<com.example.models.ReportRowData>,
    ): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        val cols = report.columns
        if (cols.isNotEmpty()) {
            append("""<cols>""")
            cols.forEachIndexed { idx, col ->
                val maxSample = rows.take(100).maxOfOrNull { it.cells.getOrElse(idx) { "" }.length } ?: 10
                val width = maxOf(col.label.length + 4, maxSample + 3, 12).coerceAtMost(48)
                append("""<col min="${idx + 1}" max="${idx + 1}" width="$width" customWidth="1"/>""")
            }
            append("""</cols>""")
        }
        append("""<sheetData>""")
        if (cols.isNotEmpty()) {
            append("""<row r="1" ht="22" customHeight="1">""")
            cols.forEachIndexed { idx, col ->
                append(inlineTextCell("${colLetters(idx)}1", col.label, STYLE_HEADER))
            }
            append("""</row>""")
        }
        rows.forEachIndexed { rIdx, row ->
            val excelRow = rIdx + 2
            append("""<row r="$excelRow">""")
            cols.forEachIndexed { cIdx, col ->
                val ref = "${colLetters(cIdx)}$excelRow"
                val raw = row.cells.getOrElse(cIdx) { "" }
                when (col.type) {
                    ReportColumnType.CURRENCY_INR -> {
                        val bd = parseStrictNumber(raw)
                        if (bd != null) append(numericCell(ref, bd, STYLE_CURRENCY_INR))
                        else append(inlineTextCell(ref, raw, STYLE_TEXT_WRAP))
                    }
                    ReportColumnType.NUMBER -> {
                        val bd = parseStrictNumber(raw)
                        if (bd != null) append(numericCell(ref, bd, STYLE_NUMBER_INT))
                        else append(inlineTextCell(ref, raw, STYLE_TEXT_WRAP))
                    }
                    ReportColumnType.PERCENT -> {
                        val bd = parseStrictNumber(raw.removeSuffix("%"))
                        if (bd != null) append(numericCell(ref, bd, STYLE_PERCENT))
                        else append(inlineTextCell(ref, raw, STYLE_TEXT_WRAP))
                    }
                    ReportColumnType.DATE, ReportColumnType.TEXT -> {
                        append(inlineTextCell(ref, raw, STYLE_TEXT_WRAP))
                    }
                }
            }
            append("""</row>""")
        }
        append("""</sheetData>""")
        if (cols.isNotEmpty() && rows.isNotEmpty()) {
            val lastCol = colLetters(cols.lastIndex)
            append("""<autoFilter ref="A1:${lastCol}${rows.size + 1}"/>""")
        }
        append("""</worksheet>""")
    }

    private fun parseStrictNumber(raw: String): BigDecimal? {
        val cleaned = raw.trim().replace(",", "").removePrefix("₹").trim()
        if (cleaned.isEmpty()) return null
        return try {
            SalarySlipFormatter.parseExact(cleaned).takeIf {
                cleaned.matches(Regex("-?\\d+(\\.\\d+)?"))
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun contentTypesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""

    private fun rootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun workbookXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Summary" sheetId="1" r:id="rId1"/>
    <sheet name="Data" sheetId="2" r:id="rId2"/>
  </sheets>
</workbook>"""

    private fun workbookRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="3">
    <numFmt numFmtId="164" formatCode="&quot;₹&quot;#,##0.00"/>
    <numFmt numFmtId="165" formatCode="0.00&quot;%&quot;"/>
    <numFmt numFmtId="166" formatCode="#,##0.##"/>
  </numFmts>
  <fonts count="3">
    <font><sz val="10"/><name val="Calibri"/><color rgb="FF111827"/></font>
    <font><b/><sz val="12"/><name val="Calibri"/><color rgb="FF134074"/></font>
    <font><b/><sz val="10"/><name val="Calibri"/><color rgb="FFFFFFFF"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF134074"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFD1D5DB"/></left>
      <right style="thin"><color rgb="FFD1D5DB"/></right>
      <top style="thin"><color rgb="FFD1D5DB"/></top>
      <bottom style="thin"><color rgb="FFD1D5DB"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="8">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1"/>
    <xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>
    <xf numFmtId="166" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>
  </cellXfs>
</styleSheet>"""
}
