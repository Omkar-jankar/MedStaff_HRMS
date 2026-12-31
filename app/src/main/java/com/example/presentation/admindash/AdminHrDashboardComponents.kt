package com.example.presentation.admindash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Cake
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.AdminActivityItem
import com.example.models.AdminQuickActionKey
import com.example.models.UpcomingBirthdayItem
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class QuickActionMeta(
    val key: AdminQuickActionKey,
    val labelRes: Int,
    val icon: ImageVector,
    val tint: Color,
)

fun primaryQuickActions(): List<QuickActionMeta> = listOf(
    QuickActionMeta(AdminQuickActionKey.EMPLOYEES, R.string.ad_qa_employees, Icons.Rounded.Groups, Color(0xFF0E7490)),
    QuickActionMeta(AdminQuickActionKey.ATTENDANCE, R.string.ad_qa_attendance, Icons.Rounded.Fingerprint, Color(0xFF0F766E)),
    QuickActionMeta(AdminQuickActionKey.LEAVE, R.string.ad_qa_leave, Icons.Rounded.EventBusy, Color(0xFF1D4ED8)),
    QuickActionMeta(AdminQuickActionKey.SHIFTS, R.string.ad_qa_shifts, Icons.Rounded.Schedule, Color(0xFF134074)),
    QuickActionMeta(AdminQuickActionKey.OVERTIME, R.string.ad_qa_overtime, Icons.Rounded.History, Color(0xFFB45309)),
    QuickActionMeta(AdminQuickActionKey.OUTDOOR_DUTY, R.string.ad_qa_outdoor_duty, Icons.Rounded.WorkOutline, Color(0xFF0E7490)),
    QuickActionMeta(AdminQuickActionKey.PAYROLL, R.string.ad_qa_payroll, Icons.Rounded.Payments, Color(0xFF0F766E)),
    QuickActionMeta(AdminQuickActionKey.LOANS, R.string.ad_qa_loans, Icons.Rounded.AccountBalanceWallet, Color(0xFF1D4ED8)),
    QuickActionMeta(AdminQuickActionKey.EXIT, R.string.ad_qa_exit, Icons.AutoMirrored.Rounded.ExitToApp, Color(0xFFB91C1C)),
    QuickActionMeta(AdminQuickActionKey.REPORTS, R.string.ad_qa_reports, Icons.Rounded.Assessment, Color(0xFF134074)),
    QuickActionMeta(AdminQuickActionKey.NOTIFICATIONS, R.string.ad_qa_notifications, Icons.Rounded.Notifications, Color(0xFFB45309)),
)

fun secondaryQuickActions(): List<QuickActionMeta> = listOf(
    QuickActionMeta(AdminQuickActionKey.HR_ACCOUNTS, R.string.ad_qa_hr_accounts, Icons.Rounded.AdminPanelSettings, Color(0xFF0B2545)),
    QuickActionMeta(AdminQuickActionKey.DEPARTMENTS, R.string.ad_qa_departments, Icons.Rounded.Apartment, Color(0xFF0E7490)),
    QuickActionMeta(AdminQuickActionKey.DESIGNATIONS, R.string.ad_qa_designations, Icons.Rounded.Badge, Color(0xFF134074)),
    QuickActionMeta(AdminQuickActionKey.DOCUMENTS, R.string.ad_qa_documents, Icons.Rounded.Description, Color(0xFF0F766E)),
    QuickActionMeta(AdminQuickActionKey.JOINING_PROBATION, R.string.ad_qa_joining, Icons.Rounded.HowToReg, Color(0xFF1D4ED8)),
    QuickActionMeta(AdminQuickActionKey.SHIFT_ASSIGNMENTS, R.string.ad_qa_shift_assignments, Icons.Rounded.SwapHoriz, Color(0xFF0E7490)),
    QuickActionMeta(AdminQuickActionKey.CALENDAR, R.string.ad_qa_calendar, Icons.Rounded.CalendarMonth, Color(0xFF134074)),
    QuickActionMeta(AdminQuickActionKey.DUTY_ROSTER, R.string.ad_qa_duty_roster, Icons.AutoMirrored.Rounded.Assignment, Color(0xFF0F766E)),
    QuickActionMeta(AdminQuickActionKey.STAFFING, R.string.ad_qa_staffing, Icons.Rounded.WarningAmber, Color(0xFFB45309)),
    QuickActionMeta(AdminQuickActionKey.CORRECTIONS, R.string.ad_qa_corrections, Icons.Rounded.EditCalendar, Color(0xFF1D4ED8)),
    QuickActionMeta(AdminQuickActionKey.SALARY_SLIPS, R.string.ad_qa_salary_slips, Icons.AutoMirrored.Rounded.ReceiptLong, Color(0xFF0F766E)),
    QuickActionMeta(AdminQuickActionKey.ESS_ADMIN, R.string.ad_qa_ess_admin, Icons.Rounded.Settings, Color(0xFF0B2545)),
)

@Composable
fun SectionHeader(
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
fun AdminKpiCard(
    label: String,
    value: String,
    subtitle: String? = null,
    icon: ImageVector,
    accent: Color,
    accentBg: Color,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .defaultMinSize(minHeight = 96.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun PendingApprovalRow(
    label: String,
    count: Int,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasPending = count > 0
    val badgeBg = if (hasPending) StatusWarningBg else MaterialTheme.colorScheme.surfaceVariant
    val badgeFg = if (hasPending) StatusWarningFg else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(8.dp))
        Surface(
            color = badgeBg,
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = badgeFg,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun QuickActionTile(
    meta: QuickActionMeta,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(meta.labelRes)
    Card(
        modifier = modifier
            .defaultMinSize(minHeight = 76.dp)
            .clickable(onClick = onClick)
            .testTag("ad_quick_action_${meta.key.name.lowercase(Locale.US)}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(meta.tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = meta.icon,
                    contentDescription = label,
                    tint = meta.tint,
                    modifier = Modifier.size(19.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun BirthdayRow(
    item: UpcomingBirthdayItem,
    modifier: Modifier = Modifier,
) {
    val badgeText = when (item.daysUntil) {
        0 -> stringResource(R.string.ad_birthday_today)
        1 -> stringResource(R.string.ad_birthday_tomorrow)
        else -> stringResource(R.string.ad_birthday_in_days, item.daysUntil)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(StatusReadyBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Cake,
                contentDescription = null,
                tint = StatusReadyFg,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.fullName,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                item.departmentName.takeIf { it.isNotBlank() },
                item.birthdayDateIso.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            color = if (item.daysUntil == 0) StatusWarningBg else StatusReadyBg,
            shape = RoundedCornerShape(10.dp),
        ) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (item.daysUntil == 0) StatusWarningFg else StatusReadyFg,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun ActivityRow(
    item: AdminActivityItem,
    modifier: Modifier = Modifier,
) {
    val timeLabel = if (item.timestampEpochMs > 0L) {
        SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(item.timestampEpochMs))
    } else {
        "—"
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.summary,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = listOfNotNull(item.entityType.takeIf { it.isNotBlank() }, timeLabel).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
