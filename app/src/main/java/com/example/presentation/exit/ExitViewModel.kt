package com.example.presentation.exit

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.ExitCalculationEngine
import com.example.models.AssetReturnRecord
import com.example.models.AssetReturnStatus
import com.example.models.ClearanceStatus
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeExitRecord
import com.example.models.ExitAttendanceLeaveSnapshot
import com.example.models.ExitAuditEntry
import com.example.models.ExitClearanceItem
import com.example.models.ExitDocumentRecord
import com.example.models.ExitDocumentType
import com.example.models.ExitInterviewConfig
import com.example.models.ExitInterviewResponse
import com.example.models.ExitKpiMetrics
import com.example.models.ExitPolicyFormInput
import com.example.models.ExitReportResult
import com.example.models.ExitReportType
import com.example.models.FinalSettlementRecord
import com.example.models.FinalSettlementStatus
import com.example.models.HandoverTask
import com.example.models.HandoverTaskStatus
import com.example.models.HolidayRecord
import com.example.models.LoanAccount
import com.example.models.NoticePeriodRecord
import com.example.models.NoticePeriodStatus
import com.example.models.ResignationApplication
import com.example.models.ResignationPolicy
import com.example.models.ResignationSubmitInput
import com.example.models.RotationPattern
import com.example.models.SalaryStructure
import com.example.models.SettlementLineItem
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.repositories.AttendanceCorrectionRepository
import com.example.repositories.AttendanceRepository
import com.example.repositories.CalendarOffRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.ExitCallerAccess
import com.example.repositories.ExitManagementRepository
import com.example.repositories.LeaveManagementRepository
import com.example.repositories.LoanManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.OvertimeManagementRepository
import com.example.repositories.PayrollManagementRepository
import com.example.services.ExitDocumentPdfGenerator
import com.example.services.PdfShareHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ExitUiState(
    val isLoading: Boolean = false,
    val isEmployeeMode: Boolean = false,
    val hospitalName: String = "",
    val hospitalAddress: String = "",
    val currentEmployee: Employee? = null,
    val employees: List<Employee> = emptyList(),
    val departments: List<Department> = emptyList(),
    val designations: List<Designation> = emptyList(),
    val policies: List<ResignationPolicy> = emptyList(),
    val applications: List<ResignationApplication> = emptyList(),
    val exits: List<EmployeeExitRecord> = emptyList(),
    val noticePeriods: List<NoticePeriodRecord> = emptyList(),
    val handovers: List<HandoverTask> = emptyList(),
    val assets: List<AssetReturnRecord> = emptyList(),
    val interviewConfig: ExitInterviewConfig? = null,
    val interviews: List<ExitInterviewResponse> = emptyList(),
    val clearances: List<ExitClearanceItem> = emptyList(),
    val settlements: List<FinalSettlementRecord> = emptyList(),
    val documents: List<ExitDocumentRecord> = emptyList(),
    val auditEntries: List<ExitAuditEntry> = emptyList(),
    val salaryStructures: List<SalaryStructure> = emptyList(),
    val loanAccounts: List<LoanAccount> = emptyList(),
    val holidays: List<HolidayRecord> = emptyList(),
    val weeklyOffPolicies: List<WeeklyOffPolicy> = emptyList(),
    val rotations: List<RotationPattern> = emptyList(),
    val exceptions: List<WeeklyOffException> = emptyList(),
    val attendanceSnapshot: ExitAttendanceLeaveSnapshot = ExitAttendanceLeaveSnapshot(),
    val kpis: ExitKpiMetrics = ExitKpiMetrics(),
    val selectedReport: ExitReportResult? = null,
    val searchQuery: String = "",
    val statusFilter: String = "",
    val message: String? = null,
    val error: String? = null,
)

class ExitViewModel(
    private val exitRepo: ExitManagementRepository,
    private val empRepo: EmployeeManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val calRepo: CalendarOffRepository,
    private val attRepo: AttendanceRepository,
    private val corrRepo: AttendanceCorrectionRepository,
    private val leaveRepo: LeaveManagementRepository,
    private val otRepo: OvertimeManagementRepository,
    private val payrollRepo: PayrollManagementRepository,
    private val loanRepo: LoanManagementRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ExitUiState())
    val state: StateFlow<ExitUiState> = _state.asStateFlow()

    private var activeAccess: ExitCallerAccess? = null
    private val streamJobs = mutableListOf<Job>()

    private var rawPresent = 0
    private var rawAbsent = 0
    private var rawHalf = 0
    private var rawLate = 0
    private var rawPendCorr = 0
    private var rawPendLeave = 0
    private var rawAppLeave = BigDecimal.ZERO
    private var rawOtMins = 0

    fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("Asia/Kolkata")
    }.format(Date())

    fun start(
        access: ExitCallerAccess,
        employeeMode: Boolean,
        hospitalName: String = "",
        hospitalAddress: String = "",
    ) {
        activeAccess = access
        streamJobs.forEach { it.cancel() }
        streamJobs.clear()
        val hId = access.hospitalId
        _state.update {
            it.copy(
                isEmployeeMode = employeeMode,
                hospitalName = hospitalName,
                hospitalAddress = hospitalAddress,
                isLoading = false,
            )
        }

        // Common streams
        streamJobs += viewModelScope.launch {
            exitRepo.observePolicies(hId).collect { list -> _state.update { it.copy(policies = list) } }
        }
        streamJobs += viewModelScope.launch {
            exitRepo.observeInterviewConfig(hId).collect { cfg -> _state.update { it.copy(interviewConfig = cfg) } }
        }
        streamJobs += viewModelScope.launch {
            orgRepo.observeDepartments(hId).collect { list -> _state.update { it.copy(departments = list) } }
        }
        streamJobs += viewModelScope.launch {
            orgRepo.observeDesignations(hId).collect { list -> _state.update { it.copy(designations = list) } }
        }
        streamJobs += viewModelScope.launch {
            calRepo.observeHolidays(hId).collect { list -> _state.update { it.copy(holidays = list) } }
        }
        streamJobs += viewModelScope.launch {
            calRepo.observeWeeklyOffPolicies(hId).collect { list -> _state.update { it.copy(weeklyOffPolicies = list) } }
        }
        streamJobs += viewModelScope.launch {
            calRepo.observeRotationPatterns(hId).collect { list -> _state.update { it.copy(rotations = list) } }
        }

        if (employeeMode) {
            val uid = access.uid
            streamJobs += viewModelScope.launch {
                empRepo.observeEmployees(hId, 200).collect { list ->
                    val me = list.firstOrNull { it.userId == uid }
                    _state.update { it.copy(currentEmployee = me, employees = list) }
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeMyApplications(hId, uid).collect { list ->
                    _state.update { it.copy(applications = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeMyExits(hId, uid).collect { list ->
                    _state.update { it.copy(exits = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeMyNoticePeriods(hId, uid).collect { list ->
                    _state.update { it.copy(noticePeriods = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeMyHandovers(hId, uid).collect { list ->
                    _state.update { it.copy(handovers = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeMyAssets(hId, uid).collect { list ->
                    _state.update { it.copy(assets = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeMyInterviews(hId, uid).collect { list -> _state.update { it.copy(interviews = list) } }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeMyClearances(hId, uid).collect { list ->
                    _state.update { it.copy(clearances = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeMySettlements(hId, uid).collect { list ->
                    _state.update { it.copy(settlements = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeMyDocuments(hId, uid).collect { list -> _state.update { it.copy(documents = list) } }
            }
            streamJobs += viewModelScope.launch {
                payrollRepo.observeMyStructures(hId, uid).collect { list -> _state.update { it.copy(salaryStructures = list) } }
            }
            streamJobs += viewModelScope.launch {
                loanRepo.observeMyAccounts(hId, uid).collect { list -> _state.update { it.copy(loanAccounts = list) } }
            }
            streamJobs += viewModelScope.launch {
                attRepo.observeMyAttendance(hId, uid).collect { list ->
                    rawPresent = list.count { it.attendanceStatus == "PRESENT" }
                    rawAbsent = list.count { it.attendanceStatus == "ABSENT" }
                    rawHalf = list.count { it.attendanceStatus == "HALF_DAY" }
                    rawLate = list.count { it.lateMinutes > 0 }
                    syncAttendanceSnapshot()
                }
            }
            streamJobs += viewModelScope.launch {
                corrRepo.observeMyRequests(hId, uid).collect { list ->
                    rawPendCorr = list.count { it.requestStatus.contains("PENDING") }
                    syncAttendanceSnapshot()
                }
            }
            streamJobs += viewModelScope.launch {
                leaveRepo.observeMyRequests(hId, uid).collect { list ->
                    rawPendLeave = list.count { it.requestStatus.contains("PENDING") }
                    rawAppLeave = list.filter { it.requestStatus == "APPROVED" }
                        .fold(BigDecimal.ZERO) { acc, r -> acc + BigDecimal.valueOf(r.applicableLeaveDays) }
                    syncAttendanceSnapshot()
                }
            }
            streamJobs += viewModelScope.launch {
                otRepo.observeMyRequests(hId, uid).collect { list ->
                    rawOtMins = list.filter { it.requestStatus == "APPROVED" }.sumOf { it.approvedMinutes }
                    syncAttendanceSnapshot()
                }
            }
        } else {
            streamJobs += viewModelScope.launch {
                empRepo.observeEmployees(hId, 250).collect { list -> _state.update { it.copy(employees = list) } }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeAllApplications(hId).collect { list ->
                    _state.update { it.copy(applications = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeAllExits(hId).collect { list ->
                    _state.update { it.copy(exits = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeAllNoticePeriods(hId).collect { list ->
                    _state.update { it.copy(noticePeriods = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeAllHandovers(hId).collect { list ->
                    _state.update { it.copy(handovers = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeAllAssets(hId).collect { list ->
                    _state.update { it.copy(assets = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeAllInterviews(hId).collect { list -> _state.update { it.copy(interviews = list) } }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeAllClearances(hId).collect { list ->
                    _state.update { it.copy(clearances = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeAllSettlements(hId).collect { list ->
                    _state.update { it.copy(settlements = list) }; recomputeKpis()
                }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeAllDocuments(hId).collect { list -> _state.update { it.copy(documents = list) } }
            }
            streamJobs += viewModelScope.launch {
                exitRepo.observeAudit(hId).collect { list -> _state.update { it.copy(auditEntries = list) } }
            }
            streamJobs += viewModelScope.launch {
                payrollRepo.observeStructures(hId).collect { list -> _state.update { it.copy(salaryStructures = list) } }
            }
            streamJobs += viewModelScope.launch {
                loanRepo.observeAllAccounts(hId).collect { list -> _state.update { it.copy(loanAccounts = list) } }
            }
            streamJobs += viewModelScope.launch {
                attRepo.observeHospitalAttendance(hId).collect { list ->
                    rawPresent = list.count { it.attendanceStatus == "PRESENT" }
                    rawAbsent = list.count { it.attendanceStatus == "ABSENT" }
                    rawHalf = list.count { it.attendanceStatus == "HALF_DAY" }
                    rawLate = list.count { it.lateMinutes > 0 }
                    syncAttendanceSnapshot()
                }
            }
            streamJobs += viewModelScope.launch {
                corrRepo.observeAllRequests(hId).collect { list ->
                    rawPendCorr = list.count { it.requestStatus.contains("PENDING") }
                    syncAttendanceSnapshot()
                }
            }
            streamJobs += viewModelScope.launch {
                leaveRepo.observeAllRequests(hId).collect { list ->
                    rawPendLeave = list.count { it.requestStatus.contains("PENDING") }
                    rawAppLeave = list.filter { it.requestStatus == "APPROVED" }
                        .fold(BigDecimal.ZERO) { acc, r -> acc + BigDecimal.valueOf(r.applicableLeaveDays) }
                    syncAttendanceSnapshot()
                }
            }
            streamJobs += viewModelScope.launch {
                otRepo.observeAllRequests(hId).collect { list ->
                    rawOtMins = list.filter { it.requestStatus == "APPROVED" }.sumOf { it.approvedMinutes }
                    syncAttendanceSnapshot()
                }
            }
        }
    }

    private fun syncAttendanceSnapshot() {
        _state.update {
            it.copy(
                attendanceSnapshot = ExitAttendanceLeaveSnapshot(
                    presentDays = rawPresent,
                    absentDays = rawAbsent,
                    halfDays = rawHalf,
                    lateCount = rawLate,
                    pendingRegularizations = rawPendCorr,
                    pendingLeaveRequests = rawPendLeave,
                    approvedLeaveDaysUpToLwd = ExitCalculationEngine.moneyString(rawAppLeave),
                    approvedOtMinutes = rawOtMins,
                ),
            )
        }
    }

    private fun recomputeKpis() {
        val s = _state.value
        _state.update {
            it.copy(
                kpis = ExitCalculationEngine.computeKpis(
                    applications = s.applications,
                    exits = s.exits,
                    notices = s.noticePeriods,
                    handovers = s.handovers,
                    assets = s.assets,
                    clearances = s.clearances,
                    settlements = s.settlements,
                    todayIso = todayIso(),
                ),
            )
        }
    }

    fun setSearch(q: String) = _state.update { it.copy(searchQuery = q) }
    fun setStatusFilter(s: String) = _state.update { it.copy(statusFilter = s) }
    fun clearMessages() = _state.update { it.copy(message = null, error = null) }

    fun savePolicy(input: ExitPolicyFormInput) = launchAction("Resignation policy saved.") { access ->
        exitRepo.savePolicy(access, input).getOrThrow()
    }

    fun setPolicyEnabled(policyId: String, enabled: Boolean) = launchAction(if (enabled) "Policy enabled." else "Policy disabled.") { access ->
        exitRepo.setPolicyEnabled(access, policyId, enabled).getOrThrow()
    }

    fun saveInterviewConfig(enabled: Boolean, mandatory: Boolean, questions: List<String>) = launchAction("Exit interview configuration saved.") { access ->
        exitRepo.saveInterviewConfig(access, enabled, mandatory, questions).getOrThrow()
    }

    fun submitResignation(input: ResignationSubmitInput) = launchAction("Resignation application submitted.") { access ->
        val s = _state.value
        val emp = s.employees.firstOrNull { it.id == input.employeeId } ?: s.currentEmployee
            ?: error("Employee profile not found.")
        val policy = s.policies.firstOrNull { it.id == input.policyId }
            ?: error("Select a valid resignation policy.")
        val calc = ExitCalculationEngine.calculateNoticePeriod(
            startDateIso = input.resignationDateIso,
            requiredValue = policy.standardNoticeValue,
            unit = policy.parsedNoticeUnit(),
            calcMode = policy.parsedCalcMode(),
            todayIso = todayIso(),
            employeeId = emp.id,
            departmentId = emp.departmentId,
            holidays = s.holidays,
            weeklyOffPolicies = s.weeklyOffPolicies,
            rotations = s.rotations,
            exceptions = s.exceptions,
        )
        exitRepo.submitResignation(access, input, emp, policy, s.applications, calc.requiredDays, calc.expectedLastWorkingDateIso).getOrThrow()
    }

    fun hrReview(appId: String, approve: Boolean, remarks: String) = launchAction(if (approve) "HR review completed." else "Resignation rejected.") { access ->
        exitRepo.hrReviewResignation(access, appId, approve, remarks).getOrThrow()
    }

    fun adminDecide(app: ResignationApplication, approve: Boolean, remarks: String, confirmedLwdIso: String) =
        launchAction(if (approve) "Resignation approved & exit workflow created." else "Resignation rejected.") { access ->
            val s = _state.value
            val policy = s.policies.firstOrNull { it.id == app.policyId }
            val emp = s.employees.firstOrNull { it.id == app.employeeId }
            exitRepo.adminDecideResignation(access, app.id, approve, remarks, confirmedLwdIso, policy, emp).getOrThrow()
        }

    fun requestWithdrawal(appId: String, reason: String) = launchAction("Withdrawal requested.") { access ->
        exitRepo.requestWithdrawal(access, appId, reason).getOrThrow()
    }

    fun decideWithdrawal(appId: String, approve: Boolean, remarks: String) = launchAction(if (approve) "Withdrawal approved." else "Withdrawal rejected.") { access ->
        exitRepo.decideWithdrawal(access, appId, approve, remarks).getOrThrow()
    }

    fun updateNotice(
        notice: NoticePeriodRecord,
        status: NoticePeriodStatus,
        waivedDays: Int,
        extendedDays: Int,
        confirmedLwdIso: String,
        earlyRelease: Boolean,
        buyoutApproved: Boolean,
        reason: String,
    ) = launchAction("Notice period updated.") { access ->
        val s = _state.value
        val exit = s.exits.firstOrNull { it.id == notice.exitId }
        val structure = s.salaryStructures.firstOrNull { it.employeeId == notice.employeeId }
        val unserved = maxOf(0, notice.requiredDays - notice.servedDays - waivedDays)
        val buyoutRes = if (buyoutApproved && exit != null) {
            ExitCalculationEngine.calculateNoticeBuyout(
                policySnapshot = exit.policySnapshot,
                unservedDays = unserved,
                salaryStructure = structure,
                partialWaiverDays = 0,
            )
        } else null
        exitRepo.updateNoticePeriod(
            access = access,
            noticeId = notice.id,
            status = status,
            waivedDays = waivedDays,
            extendedDays = extendedDays,
            confirmedLwdIso = confirmedLwdIso,
            earlyReleaseApproved = earlyRelease,
            buyoutApproved = buyoutApproved,
            buyoutUnservedDays = buyoutRes?.unservedDays ?: unserved,
            buyoutDailyRate = buyoutRes?.let { ExitCalculationEngine.moneyString(it.dailyRate) } ?: notice.buyoutDailyRate,
            buyoutAmount = buyoutRes?.let { ExitCalculationEngine.moneyString(it.finalAmount) } ?: notice.buyoutAmount,
            buyoutFormula = buyoutRes?.formulaSnapshot ?: notice.buyoutFormulaSnapshot,
            reason = reason,
        ).getOrThrow()
    }

    fun addHandoverTask(exit: EmployeeExitRecord, title: String, desc: String, respName: String, dueIso: String, mandatory: Boolean) =
        launchAction("Handover task created.") { access ->
            exitRepo.createHandoverTask(access, exit, title, desc, "", respName, dueIso, mandatory).getOrThrow()
        }

    fun submitHandover(taskId: String, note: String, attachmentMeta: String) =
        launchAction("Handover task submitted for review.") { access ->
            exitRepo.submitHandoverTask(access, taskId, note, attachmentMeta).getOrThrow()
        }

    fun reviewHandover(taskId: String, status: HandoverTaskStatus, remarks: String) =
        launchAction("Handover task updated.") { access ->
            exitRepo.reviewHandoverTask(access, taskId, status, remarks).getOrThrow()
        }

    fun addAssetReturn(exit: EmployeeExitRecord, category: String, name: String, serial: String, dueIso: String, mandatory: Boolean) =
        launchAction("Asset return record added.") { access ->
            exitRepo.createAssetReturn(access, exit, category, name, serial, "", "", dueIso, mandatory).getOrThrow()
        }

    fun verifyAsset(assetId: String, status: AssetReturnStatus, condition: String, remarks: String, recoveryAmt: String) =
        launchAction("Asset return verified.") { access ->
            exitRepo.verifyAssetReturn(access, assetId, status, todayIso(), condition, remarks, recoveryAmt).getOrThrow()
        }

    fun submitInterview(exit: EmployeeExitRecord, primaryReason: String, recommend: String, answers: Map<String, String>, comments: String) =
        launchAction("Confidential exit interview submitted.") { access ->
            exitRepo.submitExitInterview(access, exit, primaryReason, recommend, answers, comments).getOrThrow()
        }

    fun addClearance(exit: EmployeeExitRecord, deptName: String, desc: String, mandatory: Boolean) =
        launchAction("No-dues clearance item added.") { access ->
            exitRepo.createClearanceItem(access, exit, deptName, desc, mandatory).getOrThrow()
        }

    fun updateClearance(clearanceId: String, status: ClearanceStatus, remarks: String, dues: String) =
        launchAction("No-dues clearance updated.") { access ->
            exitRepo.updateClearanceItem(access, clearanceId, status, remarks, dues).getOrThrow()
        }

    fun calculateAndSaveSettlementDraft(
        exit: EmployeeExitRecord,
        pendingSalary: String,
        approvedOt: String,
        eligibleLeaveDays: String,
        leaveDailyBase: String,
        manualLoanRecoveryAmt: String,
        remarks: String,
    ) = launchAction("Full & Final settlement draft calculated.") { access ->
        val s = _state.value
        val empLoans = s.loanAccounts.filter { it.employeeId == exit.employeeId && it.closureStatus == "OPEN" }
        val notice = s.noticePeriods.firstOrNull { it.exitId == exit.id }
        val buyout = if (notice?.buyoutApproved == true) ExitCalculationEngine.parseMoney(notice.buyoutAmount) else BigDecimal.ZERO
        val manualMap = if (ExitCalculationEngine.parseMoney(manualLoanRecoveryAmt) > BigDecimal.ZERO && empLoans.isNotEmpty()) {
            mapOf(empLoans.first().id to ExitCalculationEngine.parseMoney(manualLoanRecoveryAmt))
        } else emptyMap()
        val calc = ExitCalculationEngine.calculateFinalSettlement(
            ExitCalculationEngine.SettlementCalculationInput(
                policySnapshot = exit.policySnapshot,
                pendingSalaryAmount = ExitCalculationEngine.parseMoney(pendingSalary),
                approvedOtAmount = ExitCalculationEngine.parseMoney(approvedOt),
                eligibleLeaveDays = ExitCalculationEngine.parseDecimal(eligibleLeaveDays),
                leaveEncashmentDailyBase = ExitCalculationEngine.parseMoney(leaveDailyBase),
                noticeBuyoutAmount = buyout,
                loans = empLoans,
                manuallyApprovedLoanRecoveries = manualMap,
            ),
        )
        val existing = s.settlements.firstOrNull { it.exitId == exit.id && !it.parsedStatus().isImmutableSnapshot }
        exitRepo.saveFinalSettlementDraft(
            access = access,
            exit = exit,
            earnings = calc.earnings,
            deductions = calc.deductions,
            pendingSalary = ExitCalculationEngine.moneyString(ExitCalculationEngine.parseMoney(pendingSalary)),
            approvedOt = ExitCalculationEngine.moneyString(ExitCalculationEngine.parseMoney(approvedOt)),
            leaveDays = eligibleLeaveDays.ifBlank { "0.00" },
            leaveAmount = ExitCalculationEngine.moneyString(calc.leaveEncashmentAmount),
            loanRecovery = ExitCalculationEngine.moneyString(calc.loanRecoveryAmount),
            advanceRecovery = ExitCalculationEngine.moneyString(calc.advanceRecoveryAmount),
            buyoutAmount = ExitCalculationEngine.moneyString(buyout),
            recoveredLoanIds = calc.recoveredLoanIds,
            remarks = remarks,
            existingSettlementId = existing?.id,
        ).getOrThrow()
    }

    fun transitionSettlement(settlementId: String, target: FinalSettlementStatus, remarks: String, paidAmt: String = "", payRef: String = "") =
        launchAction("Settlement updated to ${target.label}.") { access ->
            exitRepo.transitionSettlementStatus(access, settlementId, target, remarks, paidAmt, payRef).getOrThrow()
        }

    fun completeExit(exit: EmployeeExitRecord, actualLwdIso: String) =
        launchAction("Employee exit completed and status marked EXITED.") { access ->
            val s = _state.value
            val interview = s.interviews.firstOrNull { it.exitId == exit.id }
            exitRepo.completeEmployeeExit(
                access, exit.id, actualLwdIso, todayIso(), s.handovers, s.assets, interview, s.clearances,
            ).getOrThrow()
        }

    fun reinstateEmployee(exitId: String, reason: String) =
        launchAction("Employee reinstated to ACTIVE.") { access ->
            exitRepo.reinstateEmployee(access, exitId, reason).getOrThrow()
        }

    fun generateAndShareExitDocument(
        context: Context,
        exit: EmployeeExitRecord,
        docType: ExitDocumentType,
        signatoryLabel: String = "Authorized Signatory",
        shareImmediately: Boolean = true,
    ) {
        val access = activeAccess ?: return
        viewModelScope.launch {
            runCatching {
                val s = _state.value
                val dept = s.departments.firstOrNull { it.id == exit.departmentId }?.name.orEmpty()
                val desig = s.designations.firstOrNull { it.id == exit.designationId }?.title.orEmpty()
                val emp = s.employees.firstOrNull { it.id == exit.employeeId }
                val settlement = s.settlements.firstOrNull { it.exitId == exit.id && it.parsedStatus().isImmutableSnapshot }
                val docNum = "${docType.name.take(4)}-${todayIso().replace("-", "")}-${exit.exitNumber.takeLast(5)}"
                val payload = ExitDocumentPdfGenerator.ExitDocumentPdfPayload(
                    hospitalName = s.hospitalName.ifBlank { "Hospital HRMS" },
                    hospitalAddress = s.hospitalAddress,
                    documentType = docType,
                    documentNumber = docNum,
                    issuedDateIso = todayIso(),
                    employeeName = exit.employeeName,
                    employeeCode = exit.employeeCode,
                    departmentName = dept,
                    designationTitle = desig,
                    joiningDateIso = emp?.joiningDateIso.orEmpty(),
                    resignationDateIso = exit.resignationDateIso,
                    lastWorkingDateIso = exit.actualLastWorkingDateIso.ifBlank { exit.expectedLastWorkingDateIso },
                    bodyParagraphs = listOf(
                        "This is to certify the official record for ${exit.employeeName} (${exit.employeeCode}) in respect of ${docType.label}.",
                        "All amounts and statuses reflect approved system records as of ${todayIso()}. This PDF is generated locally offline without fabricated signatures.",
                    ),
                    settlement = if (docType == ExitDocumentType.FULL_FINAL_SETTLEMENT_STATEMENT) settlement else null,
                    signatoryLabel = signatoryLabel,
                )
                val pdf = ExitDocumentPdfGenerator.generateExitDocumentPdf(payload)
                val file = PdfShareHelper.writeSecureCacheFile(context, pdf.bytes, pdf.suggestedFileName, isReport = true)
                if (!s.isEmployeeMode) {
                    exitRepo.recordExitDocument(
                        access, exit, docType, docNum, signatoryLabel, pdf.sha256Checksum, pdf.suggestedFileName,
                        mapOf("exitStatus" to exit.exitStatus, "lwd" to payload.lastWorkingDateIso),
                    ).getOrThrow()
                }
                if (shareImmediately) {
                    PdfShareHelper.shareFileViaSharesheet(context, file, "application/pdf", docType.label)
                }
            }.onSuccess {
                _state.update { it.copy(message = "${docType.label} PDF generated locally.") }
            }.onFailure { err ->
                _state.update { it.copy(error = err.message ?: "Failed to generate document PDF.") }
            }
        }
    }

    fun generateReport(type: ExitReportType) {
        val s = _state.value
        val deptMap = s.departments.associate { it.id to it.name }
        val report = ExitCalculationEngine.buildReport(
            type = type,
            periodLabel = todayIso().take(7),
            statusFilter = s.statusFilter,
            applications = s.applications,
            exits = s.exits,
            notices = s.noticePeriods,
            handovers = s.handovers,
            assets = s.assets,
            clearances = s.clearances,
            settlements = s.settlements,
            interviews = s.interviews,
            departmentNames = deptMap,
        )
        _state.update { it.copy(selectedReport = report) }
    }

    fun exportReportCsv(context: Context, report: ExitReportResult): Result<File> = runCatching {
        val csv = ExitCalculationEngine.buildReportCsv(report, _state.value.hospitalName.ifBlank { "Hospital" }, todayIso())
        val file = PdfShareHelper.writeSecureCacheFile(context, csv.toByteArray(Charsets.UTF_8), "ExitReport_${report.type.name}.csv", isReport = true)
        PdfShareHelper.shareFileViaSharesheet(context, file, "text/csv", report.title)
        file
    }.onSuccess { _state.update { it.copy(message = "Report CSV exported & ready to share.") } }
        .onFailure { err -> _state.update { it.copy(error = err.message ?: "CSV export failed.") } }

    fun exportReportPdf(context: Context, report: ExitReportResult): Result<File> = runCatching {
        val pdf = ExitDocumentPdfGenerator.generateReportPdf(_state.value.hospitalName.ifBlank { "Hospital" }, report)
        val file = PdfShareHelper.writeSecureCacheFile(context, pdf.bytes, pdf.suggestedFileName, isReport = true)
        PdfShareHelper.shareFileViaSharesheet(context, file, "application/pdf", report.title)
        file
    }.onSuccess { _state.update { it.copy(message = "Report PDF exported & ready to share.") } }
        .onFailure { err -> _state.update { it.copy(error = err.message ?: "PDF export failed.") } }

    private fun launchAction(successMsg: String, block: suspend (ExitCallerAccess) -> Unit) {
        val access = activeAccess ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            runCatching { block(access) }
                .onSuccess { _state.update { it.copy(isLoading = false, message = successMsg) } }
                .onFailure { err -> _state.update { it.copy(isLoading = false, error = err.message ?: "Operation failed.") } }
        }
    }

    override fun onCleared() {
        super.onCleared()
        streamJobs.forEach { it.cancel() }
    }
}

class ExitViewModelFactory(
    private val exitRepo: ExitManagementRepository,
    private val empRepo: EmployeeManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val calRepo: CalendarOffRepository,
    private val attRepo: AttendanceRepository,
    private val corrRepo: AttendanceCorrectionRepository,
    private val leaveRepo: LeaveManagementRepository,
    private val otRepo: OvertimeManagementRepository,
    private val payrollRepo: PayrollManagementRepository,
    private val loanRepo: LoanManagementRepository,
) : androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        ExitViewModel(
            exitRepo = exitRepo,
            empRepo = empRepo,
            orgRepo = orgRepo,
            calRepo = calRepo,
            attRepo = attRepo,
            corrRepo = corrRepo,
            leaveRepo = leaveRepo,
            otRepo = otRepo,
            payrollRepo = payrollRepo,
            loanRepo = loanRepo,
        ) as T
}
