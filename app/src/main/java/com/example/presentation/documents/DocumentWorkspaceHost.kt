package com.example.presentation.documents

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.Employee
import com.example.models.UserRole

@Composable
fun DocumentWorkspaceHost(
    docViewModel: DocumentIdCardViewModel,
    docScreen: DocumentWorkspaceScreen,
    callerRole: UserRole,
    canManage: Boolean,
) {
    val hospital by docViewModel.hospital.collectAsStateWithLifecycle()
    val employees by docViewModel.employees.collectAsStateWithLifecycle()
    val departments by docViewModel.departments.collectAsStateWithLifecycle()
    val designations by docViewModel.designations.collectAsStateWithLifecycle()
    val docsState by docViewModel.documentsState.collectAsStateWithLifecycle()
    val filteredDocs by docViewModel.filteredDocuments.collectAsStateWithLifecycle()
    val stats by docViewModel.stats.collectAsStateWithLifecycle()
    val search by docViewModel.searchQuery.collectAsStateWithLifecycle()
    val statusFilter by docViewModel.statusFilter.collectAsStateWithLifecycle()
    val categoryFilter by docViewModel.categoryFilter.collectAsStateWithLifecycle()
    val selectedDoc by docViewModel.selectedDocument.collectAsStateWithLifecycle()
    val historyState by docViewModel.verificationHistory.collectAsStateWithLifecycle()
    val currentIdCard by docViewModel.currentIdCard.collectAsStateWithLifecycle()
    val formState by docViewModel.formState.collectAsStateWithLifecycle()
    val isBusy by docViewModel.isBusy.collectAsStateWithLifecycle()

    val isEmployeeSelf = callerRole == UserRole.EMPLOYEE
    val effectiveCanManage = canManage && !isEmployeeSelf

    when (docScreen) {
        DocumentWorkspaceScreen.None -> Unit
        DocumentWorkspaceScreen.Dashboard -> DocumentDashboardScreen(
            title = "Employee Documents",
            documentsState = docsState,
            filteredDocuments = filteredDocs,
            stats = stats,
            searchQuery = search,
            selectedFilter = statusFilter,
            selectedCategory = categoryFilter,
            canManage = effectiveCanManage,
            showStats = true,
            employeesForAdd = employees,
            onSearchChanged = docViewModel::onSearchChanged,
            onFilterSelected = docViewModel::onStatusFilterSelected,
            onCategorySelected = docViewModel::onCategoryFilterSelected,
            onAddDocumentForEmployee = docViewModel::openCreateDocument,
            onDocumentClicked = docViewModel::openDocumentDetail,
            onRetryClicked = docViewModel::refreshHospitalDocuments,
            onBackClicked = docViewModel::navigateBack,
        )
        is DocumentWorkspaceScreen.EmployeeDocs -> DocumentDashboardScreen(
            title = if (isEmployeeSelf) "My Documents" else "${docScreen.employee.fullName} • Docs",
            documentsState = docsState,
            filteredDocuments = filteredDocs,
            stats = stats,
            searchQuery = search,
            selectedFilter = statusFilter,
            selectedCategory = categoryFilter,
            canManage = effectiveCanManage,
            showStats = !isEmployeeSelf,
            employeesForAdd = if (effectiveCanManage) listOf(docScreen.employee) else emptyList(),
            onSearchChanged = docViewModel::onSearchChanged,
            onFilterSelected = docViewModel::onStatusFilterSelected,
            onCategorySelected = docViewModel::onCategoryFilterSelected,
            onAddDocumentForEmployee = docViewModel::openCreateDocument,
            onDocumentClicked = docViewModel::openDocumentDetail,
            onRetryClicked = { docViewModel.openEmployeeDocuments(docScreen.employee) },
            onBackClicked = docViewModel::navigateBack,
        )
        is DocumentWorkspaceScreen.DocumentForm -> if (effectiveCanManage) {
            DocumentFormScreen(
                employee = docScreen.employee,
                editingDoc = docScreen.editingDoc,
                formState = formState,
                onUpdateForm = docViewModel::updateForm,
                onFileSelected = docViewModel::onFileSelected,
                onSubmit = { docViewModel.submitForm(docScreen.employee, docScreen.editingDoc) },
                onBackClicked = docViewModel::navigateBack,
            )
        }
        is DocumentWorkspaceScreen.DocumentDetail -> {
            val doc = selectedDoc ?: docScreen.document
            DocumentDetailScreen(
                document = doc,
                historyState = historyState,
                canManage = effectiveCanManage,
                isSelfEmployee = isEmployeeSelf,
                isBusy = isBusy,
                onEditClicked = docViewModel::openEditDocument,
                onReviewRequested = { targetStatus, remarks ->
                    docViewModel.reviewDocument(doc, targetStatus, remarks)
                },
                onBackClicked = docViewModel::navigateBack,
            )
        }
        is DocumentWorkspaceScreen.DigitalIdCard -> {
            val emp: Employee = docScreen.employee
            val deptName = departments.firstOrNull { it.id == emp.departmentId }?.name
                ?: emp.departmentId.ifBlank { "—" }
            val desigName = designations.firstOrNull { it.id == emp.designationId }?.title
                ?: emp.designationId.ifBlank { "—" }
            DigitalIdCardScreen(
                hospital = hospital,
                employee = emp,
                departmentName = deptName,
                designationName = desigName,
                idCard = currentIdCard,
                canManage = effectiveCanManage,
                isBusy = isBusy,
                qrPreview = docViewModel.buildQrPreview(emp),
                onGenerateOrRotateQr = { validUntil ->
                    docViewModel.generateOrRotateIdCard(emp, validUntil)
                },
                onStatusMessage = docViewModel::postStatusMessage,
                onBackClicked = docViewModel::navigateBack,
            )
        }
    }
}
