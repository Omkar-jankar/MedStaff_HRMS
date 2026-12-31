package com.example.presentation.documents

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FlipCameraAndroid
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.models.Employee
import com.example.models.EmployeeIdCard
import com.example.models.Hospital
import com.example.models.QrVerificationPreview
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgDetailRow
import com.example.services.IdCardPdfGenerator
import com.example.services.QrCodeGenerator
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
fun DigitalIdCardScreen(
    hospital: Hospital?,
    employee: Employee,
    departmentName: String,
    designationName: String,
    idCard: EmployeeIdCard?,
    canManage: Boolean,
    isBusy: Boolean,
    qrPreview: QrVerificationPreview,
    onGenerateOrRotateQr: (validUntilIso: String?) -> Unit,
    onStatusMessage: (String) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    val context = LocalContext.current
    var showBackSide by remember { mutableStateOf(false) }
    var showQrVerifyDialog by remember { mutableStateOf(false) }

    val qrBitmap = remember(idCard?.qrPayload) {
        idCard?.qrPayload?.takeIf { it.isNotBlank() }?.let { payload ->
            runCatching { QrCodeGenerator.generateBitmap(payload, 360) }.getOrNull()
        }
    }

    val renderData = remember(hospital, employee, departmentName, designationName, idCard) {
        if (hospital != null && idCard != null) {
            IdCardPdfGenerator.CardRenderData(
                hospital = hospital,
                employee = employee,
                departmentName = departmentName,
                designationName = designationName,
                idCard = idCard,
            )
        } else null
    }

    // Save PDF using zero-permission Android Storage Access Framework
    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri != null && renderData != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    IdCardPdfGenerator.writePdf(context, renderData, out)
                } ?: error("Unable to open destination file.")
            }.onSuccess {
                onStatusMessage("Digital ID Card PDF saved.")
            }.onFailure { err ->
                onStatusMessage("PDF export failed: ${err.message}")
            }
        }
    }

    if (showQrVerifyDialog) {
        AlertDialog(
            onDismissRequest = { showQrVerifyDialog = false },
            title = { Text(stringResource(R.string.id_qr_verify_preview_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(color = StatusWarningBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.id_qr_not_configured_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarningFg,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    OrgDetailRow(stringResource(R.string.emp_id_label), qrPreview.employeeCode)
                    HorizontalDivider()
                    OrgDetailRow(stringResource(R.string.emp_full_name_label), qrPreview.employeeName)
                    HorizontalDivider()
                    OrgDetailRow(stringResource(R.string.id_hospital_label), qrPreview.hospitalName)
                    HorizontalDivider()
                    OrgDetailRow(stringResource(R.string.id_employment_status_label), qrPreview.employmentStatus)
                    HorizontalDivider()
                    OrgDetailRow(stringResource(R.string.id_validity_status_label), qrPreview.cardValidityStatus)
                    HorizontalDivider()
                    OrgDetailRow(stringResource(R.string.id_backend_status_label), qrPreview.verificationBackendStatus)
                }
            },
            confirmButton = {
                TextButton(onClick = { showQrVerifyDialog = false }) {
                    Text(stringResource(R.string.hr_handoff_done))
                }
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("digital_id_card_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 580.dp)
                .testTag("id_card_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("id_card_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                    }
                    Text(stringResource(R.string.id_card_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }

            item {
                Surface(
                    color = StatusWarningBg,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("id_qr_not_configured_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = StatusWarningFg, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.id_qr_not_configured_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarningFg,
                        )
                    }
                }
            }

            item {
                if (!showBackSide) {
                    IdCardFrontPreview(
                        hospital = hospital,
                        employee = employee,
                        departmentName = departmentName,
                        designationName = designationName,
                    )
                } else {
                    IdCardBackPreview(
                        hospital = hospital,
                        idCard = idCard,
                        qrBitmap = qrBitmap,
                    )
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showBackSide = !showBackSide },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("id_card_flip_button"),
                    ) {
                        Icon(Icons.Outlined.FlipCameraAndroid, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(if (showBackSide) R.string.id_show_front else R.string.id_show_back))
                    }
                    OutlinedButton(
                        onClick = { showQrVerifyDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("id_qr_preview_button"),
                    ) {
                        Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.id_verify_preview_action))
                    }
                }
            }

            if (canManage) {
                item {
                    Button(
                        onClick = { onGenerateOrRotateQr(null) },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("id_generate_qr_button"),
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(if (idCard == null) R.string.id_generate_card_action else R.string.id_rotate_qr_action))
                    }
                }
            }

            if (renderData != null) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(stringResource(R.string.id_pdf_export_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Button(
                                onClick = {
                                    savePdfLauncher.launch(DocumentIdCardPolicy.buildIdCardPdfFilename(employee.employeeCode))
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("id_save_pdf_button"),
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.id_save_pdf_action))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val (_, uri) = IdCardPdfGenerator.writeCachePdfForShare(context, renderData)
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/pdf"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "Share ID Card PDF"))
                                        }.onFailure { err ->
                                            onStatusMessage("Share failed: ${err.message}")
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("id_share_pdf_button"),
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.id_share_action))
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            IdCardPdfGenerator.printIdCard(context, renderData)
                                        }.onFailure { err ->
                                            onStatusMessage("Print failed: ${err.message}")
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("id_print_pdf_button"),
                                ) {
                                    Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.id_print_action))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IdCardFrontPreview(
    hospital: Hospital?,
    employee: Employee,
    departmentName: String,
    designationName: String,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        color = PureWhite,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("id_card_front"),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NavyPrimary)
                    .padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!hospital?.logoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = hospital.logoUri,
                            contentDescription = "Hospital Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(PureWhite),
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(PureWhite.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.LocalHospital, contentDescription = null, tint = PureWhite)
                        }
                    }
                    Column {
                        Text(
                            text = hospital?.name?.ifBlank { hospital.hospitalCode } ?: stringResource(R.string.id_hospital_loading),
                            style = MaterialTheme.typography.titleMedium,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold,
                        )
                        val shortAddr = listOfNotNull(
                            hospital?.city?.takeIf { it.isNotBlank() },
                            hospital?.state?.takeIf { it.isNotBlank() },
                        ).joinToString(", ")
                        if (shortAddr.isNotBlank()) {
                            Text(shortAddr, style = MaterialTheme.typography.bodySmall, color = PureWhite.copy(alpha = 0.85f))
                        }
                    }
                }
            }
            Box(modifier = Modifier.fillMaxWidth().height(5.dp).background(MedicalTeal))
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                if (!employee.profilePhotoLocalUri.isNullOrBlank()) {
                    AsyncImage(
                        model = employee.profilePhotoLocalUri,
                        contentDescription = "Employee Photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(84.dp, 102.dp).clip(RoundedCornerShape(10.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(84.dp, 102.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(NavyPrimary.copy(alpha = 0.1f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val initials = employee.fullName.split(" ").filter { it.isNotBlank() }
                            .take(2).joinToString("") { it.first().uppercase() }.ifBlank { "ID" }
                        Text(initials, style = MaterialTheme.typography.headlineSmall, color = NavyPrimary, fontWeight = FontWeight.Bold)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(employee.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = NavyPrimary)
                    Text(
                        employee.employeeCode,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                        color = MedicalTeal,
                    )
                    Text("$departmentName • $designationName", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${employee.joiningDateIso.ifBlank { "—" }} • ${employee.parsedEmploymentType().label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().background(NavyPrimary).padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.id_card_footer_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                    )
                    StatusPillCustom(
                        label = if (employee.isRecordActive()) "ACTIVE" else "INACTIVE",
                        containerColor = if (employee.isRecordActive()) StatusVerifiedBg else StatusErrorBg,
                        contentColor = if (employee.isRecordActive()) StatusVerifiedFg else StatusErrorFg,
                    )
                }
            }
        }
    }
}

@Composable
private fun IdCardBackPreview(
    hospital: Hospital?,
    idCard: EmployeeIdCard?,
    qrBitmap: android.graphics.Bitmap?,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        color = PureWhite,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("id_card_back"),
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().background(NavyPrimary).padding(12.dp)) {
                Text(
                    text = stringResource(R.string.id_card_back_header),
                    style = MaterialTheme.typography.titleSmall,
                    color = PureWhite,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(modifier = Modifier.fillMaxWidth().height(4.dp).background(MedicalTeal))
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        hospital?.name?.ifBlank { hospital.hospitalCode }.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = NavyPrimary,
                    )
                    val addr = listOfNotNull(
                        hospital?.address?.takeIf { it.isNotBlank() },
                        hospital?.city?.takeIf { it.isNotBlank() },
                        hospital?.state?.takeIf { it.isNotBlank() },
                    ).joinToString(", ")
                    if (addr.isNotBlank()) Text(addr, style = MaterialTheme.typography.bodySmall)
                    hospital?.officialMobile?.takeIf { it.isNotBlank() }?.let {
                        Text("Tel: $it", style = MaterialTheme.typography.labelSmall)
                    }
                    hospital?.email?.takeIf { it.isNotBlank() }?.let {
                        Text("Email: $it", style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        "QR Verification: NOT_CONFIGURED",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusWarningFg,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Opaque Employee Verification QR Code",
                            modifier = Modifier.size(112.dp).background(Color.White).padding(4.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(112.dp).background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(48.dp))
                        }
                    }
                    Text(
                        text = idCard?.verificationToken?.take(14) ?: "No token",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
