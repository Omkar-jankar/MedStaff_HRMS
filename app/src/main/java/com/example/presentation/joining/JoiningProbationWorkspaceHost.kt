package com.example.presentation.joining

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.UiState
import com.example.models.ProbationRecord

@Composable
fun JoiningProbationWorkspaceHost(
    jpViewModel: JoiningProbationViewModel,
    jpScreen: JoiningProbationScreen,
    canManage: Boolean,
) {
    val joiningState by jpViewModel.joiningRecords.collectAsStateWithLifecycle()
    val filteredRecords by jpViewModel.filteredJoiningRecords.collectAsStateWithLifecycle()
    val probRecords by jpViewModel.probationRecords.collectAsStateWithLifecycle()
    val stats by jpViewModel.stats.collectAsStateWithLifecycle()
    val templates by jpViewModel.templates.collectAsStateWithLifecycle()
    val policy by jpViewModel.policy.collectAsStateWithLifecycle()
    val employees by jpViewModel.employees.collectAsStateWithLifecycle()
    val departments by jpViewModel.departments.collectAsStateWithLifecycle()
    val designations by jpViewModel.designations.collectAsStateWithLifecycle()
    val filter by jpViewModel.filter.collectAsStateWithLifecycle()
    val checklistState by jpViewModel.checklistItems.collectAsStateWithLifecycle()
    val empDocs by jpViewModel.employeeDocuments.collectAsStateWithLifecycle()
    val reviewsState by jpViewModel.reviews.collectAsStateWithLifecycle()
    val extensionsState by jpViewModel.extensions.collectAsStateWithLifecycle()
    val confirmationsState by jpViewModel.confirmations.collectAsStateWithLifecycle()
    val monthlySummaries by jpViewModel.monthlySummaries.collectAsStateWithLifecycle()
    val isBusy by jpViewModel.isBusy.collectAsStateWithLifecycle()

    val probMap = probRecords.associateBy { it.employeeId }
    val allJoinings = (joiningState as? UiState.Success)?.data.orEmpty()

    when (jpScreen) {
        JoiningProbationScreen.None -> Unit
        JoiningProbationScreen.Dashboard -> JoiningProbationDashboardScreen(
            joiningState = joiningState,
            filteredRecords = filteredRecords,
            probationMap = probMap,
            stats = stats,
            employees = employees,
            departments = departments,
            filter = filter,
            canManage = canManage,
            isHospitalAdmin = jpViewModel.isHospitalAdmin,
            onSearchChanged = { q -> jpViewModel.updateFilter { it.copy(searchQuery = q) } },
            onProbationFilterSelected = { ps -> jpViewModel.updateFilter { it.copy(probationStatus = ps) } },
            onDepartmentFilterSelected = { d -> jpViewModel.updateFilter { it.copy(departmentId = d) } },
            onCreateJoiningForEmployee = jpViewModel::openCreateJoining,
            onRecordClicked = { jr -> jpViewModel.openJoiningDetail(jr.id) },
            onOpenProbation = jpViewModel::openProbationDetail,
            onOpenChecklistTemplates = jpViewModel::openChecklistTemplates,
            onOpenProbationPolicy = jpViewModel::openProbationPolicyConfig,
            onOpenReports = jpViewModel::openReports,
            onBackClicked = jpViewModel::navigateBack,
        )
        is JoiningProbationScreen.JoiningForm -> if (canManage) {
            JoiningFormScreen(
                employee = jpScreen.employee,
                editingRecord = jpScreen.editingRecord,
                departments = departments,
                designations = designations,
                defaultProbationMonths = policy.defaultDurationMonths,
                isBusy = isBusy,
                onSubmit = { date, dept, desig, type, mgr, probApp, status, rem, dur ->
                    jpViewModel.submitJoiningForm(
                        employee = jpScreen.employee,
                        editingRecord = jpScreen.editingRecord,
                        joiningDateIso = date,
                        departmentId = dept,
                        designationId = desig,
                        employmentType = type,
                        reportingManagerName = mgr,
                        probationApplicable = probApp,
                        joiningStatus = status,
                        remarks = rem,
                        durationMonths = dur,
                    )
                },
                onBackClicked = jpViewModel::navigateBack,
            )
        }
        is JoiningProbationScreen.JoiningDetail -> {
            val rec = allJoinings.firstOrNull { it.id == jpScreen.recordId } ?: return
            val deptName = departments.firstOrNull { it.id == rec.departmentId }?.name ?: rec.departmentId.ifBlank { "—" }
            val desigName = designations.firstOrNull { it.id == rec.designationId }?.title ?: rec.designationId.ifBlank { "—" }
            JoiningDetailScreen(
                record = rec,
                checklistState = checklistState,
                employeeDocuments = empDocs,
                departmentName = deptName,
                designationName = desigName,
                canManage = canManage,
                onEditClicked = { jpViewModel.openEditJoining(rec) },
                onOpenProbationClicked = { jpViewModel.openProbationDetail(rec.employeeId) },
                onToggleItem = { item, completed, doc, rem ->
                    jpViewModel.toggleChecklistItem(rec.id, item, completed, doc, rem)
                },
                onAddCustomItem = { title, required, cat ->
                    jpViewModel.addCustomChecklistItem(rec, title, required, cat)
                },
                onBackClicked = jpViewModel::navigateBack,
            )
        }
        JoiningProbationScreen.ChecklistTemplates -> ChecklistTemplatesScreen(
            templates = templates,
            canManage = canManage,
            onInitializeSuggested = jpViewModel::initializeSuggestedTemplates,
            onSaveTemplate = { title, desc, req, cat -> jpViewModel.saveChecklistTemplate(title, desc, req, cat) },
            onToggleActive = jpViewModel::toggleTemplateActive,
            onBackClicked = jpViewModel::navigateBack,
        )
        JoiningProbationScreen.ProbationPolicyConfig -> if (jpViewModel.isHospitalAdmin) {
            ProbationPolicyScreen(
                policy = policy,
                isBusy = isBusy,
                onSave = jpViewModel::saveProbationPolicy,
                onBackClicked = jpViewModel::navigateBack,
            )
        }
        is JoiningProbationScreen.ProbationDetail -> {
            val prob = probMap[jpScreen.employeeId] ?: ProbationRecord(
                id = jpScreen.employeeId,
                employeeId = jpScreen.employeeId,
                employeeName = allJoinings.firstOrNull { it.employeeId == jpScreen.employeeId }?.employeeName.orEmpty(),
                employeeCode = allJoinings.firstOrNull { it.employeeId == jpScreen.employeeId }?.employeeCode.orEmpty(),
            )
            ProbationDetailScreen(
                record = prob,
                policy = policy,
                reviewsState = reviewsState,
                extensionsState = extensionsState,
                confirmationsState = confirmationsState,
                employeeDocuments = empDocs,
                canManage = canManage,
                isBusy = isBusy,
                onSubmitReview = { jpViewModel.submitProbationReview(prob, it) },
                onSubmitExtension = { jpViewModel.submitProbationExtension(prob, it) },
                onSubmitConfirmation = { jpViewModel.submitEmployeeConfirmation(prob, it) },
                onBackClicked = jpViewModel::navigateBack,
            )
        }
        JoiningProbationScreen.Reports -> JoiningProbationReportsScreen(
            filteredRecords = filteredRecords,
            probationMap = probMap,
            monthlySummaries = monthlySummaries,
            filter = filter,
            onUpdateFilter = jpViewModel::updateFilter,
            onResetFilters = jpViewModel::resetFilters,
            onBackClicked = jpViewModel::navigateBack,
        )
    }
}
