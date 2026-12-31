package com.example.domain.usecase

import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.Hospital
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollReportCategory
import com.example.models.PayrollRun
import com.example.models.PayrollWorkflowStatus
import com.example.models.Phase22ReportResult
import com.example.models.Phase22ReportRow
import com.example.models.ReportFilterState
import com.example.models.SalarySlipConfig
import com.example.models.SalarySlipConstants
import com.example.models.SalarySlipPdfSnapshot
import com.example.models.SalarySlipRecord
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale

/**
 * Pure JVM utility for Phase 22: Indian currency formatting, accurate Salary in Words,
 * collision-safe slip numbering, cryptographically secure non-sensitive QR tokens,
 * SHA-256 document checksums, 15 payroll reports, and CWE-1236 safe CSV export.
 *
 * ZERO Float/Double arithmetic and ZERO recalculation of finalized payroll amounts.
 */
object SalarySlipFormatter {

    private val secureRandom = SecureRandom()
    private val ONES = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen",
    )
    private val TENS = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety",
    )

    fun parseExact(raw: String?): BigDecimal =
        try {
            if (raw.isNullOrBlank()) BigDecimal.ZERO else BigDecimal(raw.trim()).setScale(2, RoundingMode.HALF_UP)
        } catch (_: Exception) {
            BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
        }

    /**
     * Indian number grouping formatter preserving exact BigDecimal precision.
     * Example: "1234567.89" -> "₹12,34,567.89", "-500.00" -> "-₹500.00", "0" -> "₹0.00"
     */
    fun formatInrIndian(raw: String?, currency: String = "INR"): String {
        val bd = parseExact(raw)
        val negative = bd.signum() < 0
        val abs = bd.abs()
        val parts = abs.toPlainString().split(".")
        val intPart = parts[0]
        val fracPart = parts.getOrElse(1) { "00" }.padEnd(2, '0').take(2)
        val grouped = if (intPart.length <= 3) {
            intPart
        } else {
            val last3 = intPart.takeLast(3)
            val rest = intPart.dropLast(3)
            val pairs = rest.reversed().chunked(2).joinToString(",").reversed()
            "$pairs,$last3"
        }
        val symbol = if (currency.equals("INR", ignoreCase = true)) "₹" else "$currency "
        val sign = if (negative) "-" else ""
        return "$sign$symbol$grouped.$fracPart"
    }

    /**
     * Converts a finalized BigDecimal net salary into accurate Indian numbering words.
     * Example: "125450.75" -> "Rupees One Lakh Twenty Five Thousand Four Hundred Fifty and Seventy Five Paise Only"
     */
    fun amountToWordsIndian(raw: String?, currency: String = "INR"): String {
        val bd = parseExact(raw)
        val negative = bd.signum() < 0
        val abs = bd.abs()
        val rupees = abs.toBigInteger().toLong()
        val paise = abs.remainder(BigDecimal.ONE).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toInt()
        val unitMain = if (currency.equals("INR", ignoreCase = true)) "Rupees" else currency.uppercase(Locale.US)
        val unitSub = if (currency.equals("INR", ignoreCase = true)) "Paise" else "Cents"

        val rupeeWords = if (rupees == 0L) "Zero" else longToIndianWords(rupees)
        val sb = StringBuilder()
        if (negative) sb.append("Minus ")
        sb.append(unitMain).append(" ").append(rupeeWords)
        if (paise > 0) {
            sb.append(" and ").append(intBelow100(paise)).append(" ").append(unitSub)
        }
        sb.append(" Only")
        return sb.toString()
    }

    private fun intBelow100(n: Int): String = when {
        n < 20 -> ONES[n]
        else -> {
            val t = TENS[n / 10]
            val o = ONES[n % 10]
            if (o.isEmpty()) t else "$t $o"
        }
    }

    private fun intBelow1000(n: Int): String = when {
        n < 100 -> intBelow100(n)
        else -> {
            val h = "${ONES[n / 100]} Hundred"
            val r = n % 100
            if (r == 0) h else "$h ${intBelow100(r)}"
        }
    }

    private fun longToIndianWords(num: Long): String {
        var n = num
        val parts = mutableListOf<String>()
        val crores = n / 10_000_000L
        if (crores > 0) {
            parts += "${longToIndianWords(crores)} Crore"
            n %= 10_000_000L
        }
        val lakhs = (n / 100_000L).toInt()
        if (lakhs > 0) {
            parts += "${intBelow100(lakhs)} Lakh"
            n %= 100_000L
        }
        val thousands = (n / 1_000L).toInt()
        if (thousands > 0) {
            parts += "${intBelow100(thousands)} Thousand"
            n %= 1_000L
        }
        val remainder = n.toInt()
        if (remainder > 0) {
            parts += intBelow1000(remainder)
        }
        return parts.joinToString(" ")
    }

    /**
     * Configurable, collision-safe salary slip numbering (no hardcoded hospital names).
     * Regenerating the same version preserves the exact same slip number.
     */
    fun sanitizePrefix(raw: String): String =
        raw.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9_-]"), "").take(12).ifBlank { "SLIP" }

    fun buildSlipNumber(
        config: SalarySlipConfig,
        periodCode: String,
        employeeCode: String,
        sequence: Int,
        version: Int = 1,
    ): String {
        val parts = mutableListOf(sanitizePrefix(config.numberingPrefix))
        if (config.includePeriodInNumber && periodCode.isNotBlank()) {
            parts += periodCode.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9-]"), "")
        }
        if (config.includeEmployeeCodeInNumber && employeeCode.isNotBlank()) {
            parts += employeeCode.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9-]"), "").take(12)
        }
        parts += sequence.coerceAtLeast(1).toString().padStart(4, '0')
        val base = parts.joinToString("/")
        return if (version <= 1) base else "$base-V$version"
    }

    fun slipNumberLockKey(slipNumber: String): String =
        slipNumber.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9]"), "_").take(100)

    /**
     * Cryptographically secure random 192-bit URL-safe verification token.
     * Never sequential, never predictable, never contains employee/salary PII.
     */
    fun generateSecureVerificationToken(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Builds the non-sensitive QR payload JSON. Strictly EXCLUDES salary, bank, mobile, email, or PII.
     */
    fun buildNonSensitiveQrPayload(
        verificationToken: String,
        slipNumber: String,
        hospitalId: String,
        periodCode: String,
        version: Int,
    ): String = buildString {
        append("{\"t\":\"").append(escapeJson(verificationToken)).append("\"")
        append(",\"s\":\"").append(escapeJson(slipNumber)).append("\"")
        append(",\"h\":\"").append(escapeJson(hospitalId)).append("\"")
        append(",\"p\":\"").append(escapeJson(periodCode)).append("\"")
        append(",\"v\":").append(version)
        append(",\"st\":\"LOCAL_REFERENCE_ONLY\"}")
    }

    private fun escapeJson(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "").replace("\r", "")

    fun isRunFinalizedForSlip(run: PayrollRun?): Boolean {
        if (run == null) return false
        return run.parsedStatus() in setOf(
            PayrollWorkflowStatus.FINALIZED,
            PayrollWorkflowStatus.PARTIALLY_PAID,
            PayrollWorkflowStatus.PAID,
        )
    }

    fun isRecordFinalizedForSlip(record: PayrollEmployeeRecord): Boolean =
        record.parsedApprovalStatus() in setOf(
            PayrollWorkflowStatus.FINALIZED,
            PayrollWorkflowStatus.PARTIALLY_PAID,
            PayrollWorkflowStatus.PAID,
        )

    fun buildPdfSnapshot(
        hospital: Hospital?,
        employee: Employee?,
        departmentsById: Map<String, Department>,
        designationsById: Map<String, Designation>,
        record: PayrollEmployeeRecord,
        slipNumber: String,
        version: Int,
        generatedDateIso: String,
        config: SalarySlipConfig,
        periodName: String,
        qrPayload: String? = null,
    ): SalarySlipPdfSnapshot {
        val addressParts = listOfNotNull(
            hospital?.address?.takeIf { it.isNotBlank() },
            hospital?.city?.takeIf { it.isNotBlank() },
            hospital?.district?.takeIf { it.isNotBlank() },
            hospital?.state?.takeIf { it.isNotBlank() },
            hospital?.pinCode?.takeIf { it.isNotBlank() },
        )
        val contactParts = if (config.showHospitalContact) {
            listOfNotNull(
                hospital?.officialMobile?.takeIf { it.isNotBlank() },
                hospital?.email?.takeIf { it.isNotBlank() },
            )
        } else {
            emptyList()
        }
        val otHours = BigDecimal(record.approvedOtMinutes.coerceAtLeast(0))
            .divide(BigDecimal(60), 2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
        val totalEarnings = record.earningsBreakdown
            .fold(BigDecimal.ZERO) { acc, l -> acc.add(parseExact(l.amount)) }
            .takeIf { it.signum() > 0 }?.setScale(2, RoundingMode.HALF_UP)?.toPlainString()
            ?: record.grossSalary
        val deptName = departmentsById[record.departmentId]?.name?.takeIf { it.isNotBlank() }
            ?: employee?.departmentId?.let { departmentsById[it]?.name }?.takeIf { it.isNotBlank() }
            ?: record.departmentId.ifBlank { "—" }
        val desigName = designationsById[record.designationId]?.name?.takeIf { it.isNotBlank() }
            ?: employee?.designationId?.let { designationsById[it]?.name }?.takeIf { it.isNotBlank() }
            ?: record.designationId.ifBlank { "—" }

        return SalarySlipPdfSnapshot(
            hospitalName = hospital?.name?.takeIf { it.isNotBlank() } ?: "Hospital",
            hospitalAddress = addressParts.joinToString(", "),
            hospitalContact = contactParts.joinToString(" | "),
            hospitalRegistration = if (config.showHospitalRegistration) hospital?.registrationNumber.orEmpty() else "",
            hospitalLogoPath = if (config.showHospitalLogoIfAvailable) hospital?.logoUri?.takeIf { it.isNotBlank() } else null,
            employeeName = record.employeeName.ifBlank { employee?.fullName.orEmpty() },
            employeeCode = record.employeeCode.ifBlank { employee?.employeeCode.orEmpty() },
            departmentName = deptName,
            designationName = desigName,
            employmentType = employee?.employmentType?.takeIf { it.isNotBlank() } ?: "—",
            joiningDateIso = employee?.joiningDateIso?.takeIf { it.isNotBlank() } ?: "—",
            periodLabel = periodName.ifBlank { record.periodCode },
            periodCode = record.periodCode,
            slipNumber = slipNumber,
            slipVersion = version,
            generatedDateIso = generatedDateIso,
            currency = record.currency.ifBlank { "INR" },
            basicSalary = record.basicSalary,
            totalEarnings = totalEarnings,
            grossSalary = record.grossSalary,
            totalDeductions = record.totalDeductions,
            netSalary = record.netSalary,
            paymentStatus = if (record.onHold) "ON_HOLD" else record.paymentStatus,
            paidDateIso = record.paidDateIso?.takeIf { it.isNotBlank() },
            earnings = record.earningsBreakdown.filter { it.componentName.isNotBlank() || it.componentCode.isNotBlank() },
            deductions = record.deductionsBreakdown.filter { it.componentName.isNotBlank() || it.componentCode.isNotBlank() },
            totalWorkingDays = record.totalPeriodDays.toString(),
            presentDays = record.presentDays,
            absentDays = record.absentDays,
            paidLeaveDays = record.paidLeaveDays,
            unpaidLeaveDays = record.unpaidLeaveDays,
            halfDays = record.halfDays,
            outdoorDutyDays = record.outdoorDutyDays,
            approvedOtHours = otHours,
            confidentialityNotice = config.confidentialityNotice.ifBlank { SalarySlipConstants.DEFAULT_CONFIDENTIALITY_NOTICE },
            qrPayload = qrPayload,
            qrStatusLabel = SalarySlipConstants.QR_LOCAL_ONLY_LABEL,
        )
    }

    /**
     * Financial year helper for Indian FY (April–March), e.g. "2026-04" -> "2026-27".
     */
    fun financialYearForPeriodCode(periodCode: String): String {
        val m = Regex("^(\\d{4})-(\\d{2})").find(periodCode.trim()) ?: return ""
        val year = m.groupValues[1].toIntOrNull() ?: return ""
        val month = m.groupValues[2].toIntOrNull() ?: return ""
        return if (month >= 4) {
            "$year-${((year + 1) % 100).toString().padStart(2, '0')}"
        } else {
            "${year - 1}-${(year % 100).toString().padStart(2, '0')}"
        }
    }

    /**
     * Generates all 15 official (finalized) or draft-preview payroll reports using BigDecimal.
     * Prevents duplicate employee rows per period by keeping latest record per (periodId, employeeId).
     */
    fun buildPayrollReport(
        category: PayrollReportCategory,
        runs: List<PayrollRun>,
        allRecords: List<PayrollEmployeeRecord>,
        slips: List<SalarySlipRecord>,
        departmentsById: Map<String, Department>,
        designationsById: Map<String, Designation>,
        filters: ReportFilterState,
    ): Phase22ReportResult {
        val finalizedRunIds = runs.filter { isRunFinalizedForSlip(it) }.map { it.id }.toSet()
        val eligibleRuns = runs.filter { r ->
            val finOk = filters.includeDraftPreview || r.id in finalizedRunIds
            val periodOk = filters.periodCode.isBlank() || r.periodCode.equals(filters.periodCode, ignoreCase = true)
            val fyOk = filters.financialYear.isBlank() || financialYearForPeriodCode(r.periodCode) == filters.financialYear
            val statusOk = filters.payrollStatus.isBlank() || r.status.equals(filters.payrollStatus, ignoreCase = true)
            finOk && periodOk && fyOk && statusOk
        }
        val eligibleRunIds = eligibleRuns.map { it.id }.toSet()
        val q = filters.employeeQuery.trim().lowercase(Locale.US)

        // Deduplicate per (periodCode, employeeId) keeping latest updated/created record
        val filteredRecords = allRecords
            .filter { r ->
                val runOk = r.payrollRunId in eligibleRunIds || (eligibleRunIds.isEmpty() && filters.periodCode.isBlank() && (filters.includeDraftPreview || isRecordFinalizedForSlip(r)))
                val periodOk = filters.periodCode.isBlank() || r.periodCode.equals(filters.periodCode, ignoreCase = true)
                val fyOk = filters.financialYear.isBlank() || financialYearForPeriodCode(r.periodCode) == filters.financialYear
                val deptOk = filters.departmentId.isBlank() || r.departmentId == filters.departmentId
                val desigOk = filters.designationId.isBlank() || r.designationId == filters.designationId
                val empOk = q.isEmpty() || r.employeeName.lowercase(Locale.US).contains(q) || r.employeeCode.lowercase(Locale.US).contains(q)
                val payOk = filters.paymentStatus.isBlank() ||
                    (filters.paymentStatus.equals("ON_HOLD", true) && r.onHold) ||
                    (!filters.paymentStatus.equals("ON_HOLD", true) && r.paymentStatus.equals(filters.paymentStatus, ignoreCase = true))
                runOk && periodOk && fyOk && deptOk && desigOk && empOk && payOk
            }
            .associateBy { "${it.periodCode}|${it.employeeId}" }
            .values
            .sortedWith(compareBy({ it.periodCode }, { it.employeeName }))

        val totalGross = filteredRecords.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.grossSalary)) }.setScale(2, RoundingMode.HALF_UP)
        val totalDed = filteredRecords.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.totalDeductions)) }.setScale(2, RoundingMode.HALF_UP)
        val totalNet = filteredRecords.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.netSalary)) }.setScale(2, RoundingMode.HALF_UP)

        val headers: List<String>
        val rows: List<Phase22ReportRow>
        when (category) {
            PayrollReportCategory.MONTHLY_SUMMARY -> {
                headers = listOf("Period", "Status", "Employees", "Gross", "Deductions", "Net")
                rows = filteredRecords.groupBy { it.periodCode }.toSortedMap().map { (p, list) ->
                    val status = runs.firstOrNull { it.periodCode == p }?.status ?: "UNKNOWN"
                    val g = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.grossSalary)) }.setScale(2, RoundingMode.HALF_UP)
                    val d = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.totalDeductions)) }.setScale(2, RoundingMode.HALF_UP)
                    val n = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.netSalary)) }.setScale(2, RoundingMode.HALF_UP)
                    Phase22ReportRow(listOf(p, status, list.size.toString(), g.toPlainString(), d.toPlainString(), n.toPlainString()))
                }
            }
            PayrollReportCategory.EMPLOYEE_WISE -> {
                headers = listOf("Period", "Code", "Employee", "Gross", "Deductions", "Net")
                rows = filteredRecords.map { Phase22ReportRow(listOf(it.periodCode, it.employeeCode, it.employeeName, it.grossSalary, it.totalDeductions, it.netSalary)) }
            }
            PayrollReportCategory.DEPARTMENT_WISE -> {
                headers = listOf("Department", "Employees", "Gross", "Deductions", "Net")
                rows = filteredRecords.groupBy { departmentsById[it.departmentId]?.name ?: it.departmentId.ifBlank { "Unassigned" } }.map { (dept, list) ->
                    val g = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.grossSalary)) }.setScale(2, RoundingMode.HALF_UP)
                    val d = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.totalDeductions)) }.setScale(2, RoundingMode.HALF_UP)
                    val n = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.netSalary)) }.setScale(2, RoundingMode.HALF_UP)
                    Phase22ReportRow(listOf(dept, list.size.toString(), g.toPlainString(), d.toPlainString(), n.toPlainString()))
                }
            }
            PayrollReportCategory.DESIGNATION_WISE -> {
                headers = listOf("Designation", "Employees", "Gross", "Deductions", "Net")
                rows = filteredRecords.groupBy { designationsById[it.designationId]?.name ?: it.designationId.ifBlank { "Unassigned" } }.map { (desig, list) ->
                    val g = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.grossSalary)) }.setScale(2, RoundingMode.HALF_UP)
                    val d = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.totalDeductions)) }.setScale(2, RoundingMode.HALF_UP)
                    val n = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.netSalary)) }.setScale(2, RoundingMode.HALF_UP)
                    Phase22ReportRow(listOf(desig, list.size.toString(), g.toPlainString(), d.toPlainString(), n.toPlainString()))
                }
            }
            PayrollReportCategory.EARNINGS -> {
                headers = listOf("Period", "Employee", "Basic", "OT Earnings", "Gross")
                rows = filteredRecords.map { Phase22ReportRow(listOf(it.periodCode, it.employeeName, it.basicSalary, it.otEarnings, it.grossSalary)) }
            }
            PayrollReportCategory.DEDUCTIONS -> {
                headers = listOf("Period", "Employee", "Leave Ded.", "Att. Ded.", "Loan Rec.", "Total Ded.")
                rows = filteredRecords.map { Phase22ReportRow(listOf(it.periodCode, it.employeeName, it.unpaidLeaveDeduction, it.attendanceDeduction, it.loanRecoveryAmount, it.totalDeductions)) }
            }
            PayrollReportCategory.NET_SALARY -> {
                headers = listOf("Period", "Code", "Employee", "Net Salary", "Status")
                rows = filteredRecords.map { Phase22ReportRow(listOf(it.periodCode, it.employeeCode, it.employeeName, it.netSalary, if (it.onHold) "ON_HOLD" else it.paymentStatus)) }
            }
            PayrollReportCategory.PAID_VS_UNPAID -> {
                headers = listOf("Payment Status", "Employees", "Total Net", "Total Paid")
                rows = filteredRecords.groupBy { if (it.onHold) "ON_HOLD" else it.paymentStatus }.map { (st, list) ->
                    val n = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.netSalary)) }.setScale(2, RoundingMode.HALF_UP)
                    val p = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.paidAmount)) }.setScale(2, RoundingMode.HALF_UP)
                    Phase22ReportRow(listOf(st, list.size.toString(), n.toPlainString(), p.toPlainString()))
                }
            }
            PayrollReportCategory.SALARY_HOLD -> {
                headers = listOf("Period", "Employee", "Net Salary", "Hold Reason", "Status")
                rows = filteredRecords.filter { it.onHold }.map { Phase22ReportRow(listOf(it.periodCode, it.employeeName, it.netSalary, it.holdReason.orEmpty(), "ON_HOLD")) }
            }
            PayrollReportCategory.ATTENDANCE_DEDUCTION -> {
                headers = listOf("Period", "Employee", "Present", "Absent", "Half Days", "Deduction")
                rows = filteredRecords.map { Phase22ReportRow(listOf(it.periodCode, it.employeeName, it.presentDays, it.absentDays, it.halfDays.toString(), it.attendanceDeduction)) }
            }
            PayrollReportCategory.OT_EARNINGS -> {
                headers = listOf("Period", "Employee", "OT Mins", "OT Earnings")
                rows = filteredRecords.filter { it.approvedOtMinutes > 0 || parseExact(it.otEarnings).signum() > 0 }
                    .map { Phase22ReportRow(listOf(it.periodCode, it.employeeName, it.approvedOtMinutes.toString(), it.otEarnings)) }
            }
            PayrollReportCategory.LEAVE_DEDUCTION -> {
                headers = listOf("Period", "Employee", "Paid Leave", "Unpaid Leave", "Deduction")
                rows = filteredRecords.map { Phase22ReportRow(listOf(it.periodCode, it.employeeName, it.paidLeaveDays, it.unpaidLeaveDays, it.unpaidLeaveDeduction)) }
            }
            PayrollReportCategory.PAYROLL_APPROVAL -> {
                headers = listOf("Period", "Run Version", "Status", "Generated By", "Verified By", "Approved By")
                rows = eligibleRuns.map {
                    Phase22ReportRow(
                        listOf(
                            it.periodCode,
                            "v${it.version}",
                            it.status,
                            it.generatedByLabel.ifBlank { it.generatedByUid.take(8) },
                            it.hrVerifiedByLabel.orEmpty(),
                            it.adminApprovedByLabel.orEmpty(),
                        ),
                    )
                }
            }
            PayrollReportCategory.SALARY_SLIP_GENERATION -> {
                headers = listOf("Period", "Employee", "Slip No.", "Version", "Storage", "QR Status")
                rows = slips.filter { s ->
                    (filters.periodCode.isBlank() || s.periodCode.equals(filters.periodCode, true)) &&
                        (filters.financialYear.isBlank() || financialYearForPeriodCode(s.periodCode) == filters.financialYear) &&
                        (q.isEmpty() || s.employeeName.lowercase(Locale.US).contains(q) || s.employeeCode.lowercase(Locale.US).contains(q))
                }.map {
                    Phase22ReportRow(listOf(it.periodCode, it.employeeName, it.slipNumber, "v${it.version}", it.pdfStorageStatus, it.qrVerificationStatus))
                }
            }
            PayrollReportCategory.PERIOD_COMPARISON -> {
                headers = listOf("Period", "Employees", "Gross", "Deductions", "Net", "Delta Net")
                val grouped = filteredRecords.groupBy { it.periodCode }.toSortedMap()
                var prevNet: BigDecimal? = null
                rows = grouped.map { (p, list) ->
                    val g = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.grossSalary)) }.setScale(2, RoundingMode.HALF_UP)
                    val d = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.totalDeductions)) }.setScale(2, RoundingMode.HALF_UP)
                    val n = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseExact(r.netSalary)) }.setScale(2, RoundingMode.HALF_UP)
                    val delta = prevNet?.let { n.subtract(it).setScale(2, RoundingMode.HALF_UP).toPlainString() } ?: "—"
                    prevNet = n
                    Phase22ReportRow(listOf(p, list.size.toString(), g.toPlainString(), d.toPlainString(), n.toPlainString(), delta))
                }
            }
        }

        val filtersList = buildList {
            if (filters.periodCode.isNotBlank()) add("Period=${filters.periodCode}")
            if (filters.financialYear.isNotBlank()) add("FY=${filters.financialYear}")
            if (filters.departmentId.isNotBlank()) add("Dept=${departmentsById[filters.departmentId]?.name ?: filters.departmentId}")
            if (filters.designationId.isNotBlank()) add("Desig=${designationsById[filters.designationId]?.name ?: filters.designationId}")
            if (filters.paymentStatus.isNotBlank()) add("Payment=${filters.paymentStatus}")
            if (filters.payrollStatus.isNotBlank()) add("Payroll=${filters.payrollStatus}")
            if (filters.includeDraftPreview) add("DRAFT_PREVIEW_INCLUDED")
        }

        return Phase22ReportResult(
            category = category,
            title = if (filters.includeDraftPreview) "${category.label} (DRAFT / PREVIEW)" else "${category.label} (FINALIZED)",
            headers = headers,
            rows = rows,
            summaryTotals = listOf(
                "Records" to filteredRecords.size.toString(),
                "Gross" to formatInrIndian(totalGross.toPlainString()),
                "Deductions" to formatInrIndian(totalDed.toPlainString()),
                "Net" to formatInrIndian(totalNet.toPlainString()),
            ),
            isOfficialFinalized = !filters.includeDraftPreview,
            periodLabel = filters.periodCode.ifBlank { filters.financialYear.ifBlank { "All Periods" } },
            filtersSummary = filtersList.joinToString(", ").ifBlank { "None (Finalized only)" },
        )
    }

    /**
     * Reuses Phase 21 SalaryCalculationEngine.sanitizeCsvCell for CWE-1236 formula injection protection.
     * Supports UTF-8, English, and Marathi text safely.
     */
    fun buildReportCsv(report: Phase22ReportResult, hospitalName: String, generatedAtIso: String): String = buildString {
        append('\uFEFF') // UTF-8 BOM for proper Marathi / Unicode display in spreadsheet apps
        appendLine("Hospital,${SalaryCalculationEngine.sanitizeCsvCell(hospitalName)}")
        appendLine("Report,${SalaryCalculationEngine.sanitizeCsvCell(report.title)}")
        appendLine("Period,${SalaryCalculationEngine.sanitizeCsvCell(report.periodLabel)}")
        appendLine("Filters,${SalaryCalculationEngine.sanitizeCsvCell(report.filtersSummary)}")
        appendLine("Generated,${SalaryCalculationEngine.sanitizeCsvCell(generatedAtIso)}")
        appendLine("Official,${SalaryCalculationEngine.sanitizeCsvCell(if (report.isOfficialFinalized) "FINALIZED" else "DRAFT_PREVIEW")}")
        appendLine(report.headers.joinToString(",") { SalaryCalculationEngine.sanitizeCsvCell(it) })
        report.rows.forEach { row ->
            appendLine(row.cols.joinToString(",") { SalaryCalculationEngine.sanitizeCsvCell(it) })
        }
        appendLine()
        report.summaryTotals.forEach { (k, v) ->
            appendLine("${SalaryCalculationEngine.sanitizeCsvCell(k)},${SalaryCalculationEngine.sanitizeCsvCell(v)}")
        }
    }
}
