package com.example.presentation.admindash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.AttendanceSummaryStats
import com.example.models.DailyAttendancePoint
import com.example.models.DepartmentSummaryItem
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningFg

@Composable
fun SegmentedAttendanceBar(
    stats: AttendanceSummaryStats,
    modifier: Modifier = Modifier,
) {
    val total = (stats.present + stats.late + stats.halfDay + stats.absent + stats.onLeave)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp)),
        ) {
            drawRect(color = trackColor, size = size)
            if (total <= 0) return@Canvas
            val segments = listOf(
                stats.present to StatusVerifiedFg,
                (stats.late + stats.halfDay) to StatusWarningFg,
                stats.onLeave to StatusReadyFg,
                stats.absent to StatusErrorFg,
            )
            var x = 0f
            for ((count, color) in segments) {
                if (count <= 0) continue
                val segW = (count.toFloat() / total.toFloat()) * size.width
                drawRect(
                    color = color,
                    topLeft = Offset(x, 0f),
                    size = Size(segW, size.height),
                )
                x += segW
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LegendChip(color = StatusVerifiedFg, label = stringResource(R.string.ad_att_present), value = stats.present)
            LegendChip(color = StatusWarningFg, label = stringResource(R.string.ad_att_late), value = stats.late + stats.halfDay)
            LegendChip(color = StatusReadyFg, label = stringResource(R.string.ad_att_on_leave), value = stats.onLeave)
            LegendChip(color = StatusErrorFg, label = stringResource(R.string.ad_att_absent), value = stats.absent)
        }
    }
}

@Composable
fun WeeklyAttendanceStackedChart(
    points: List<DailyAttendancePoint>,
    modifier: Modifier = Modifier,
) {
    val maxTotal = points.maxOfOrNull { it.total }?.coerceAtLeast(1) ?: 1
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp),
        ) {
            if (points.isEmpty()) return@Canvas
            val slotWidth = size.width / points.size
            val barWidth = (slotWidth * 0.56f).coerceIn(10.dp.toPx(), 34.dp.toPx())
            val chartHeight = size.height - 8.dp.toPx()

            points.forEachIndexed { idx, p ->
                val x = idx * slotWidth + (slotWidth - barWidth) / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, chartHeight),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                )

                val segments = listOf(
                    p.present to StatusVerifiedFg,
                    p.late to StatusWarningFg,
                    p.onLeave to StatusReadyFg,
                    p.absent to StatusErrorFg,
                )
                var bottomY = chartHeight
                segments.forEach { (count, color) ->
                    if (count <= 0) return@forEach
                    val h = (count.toFloat() / maxTotal.toFloat()) * chartHeight
                    val topY = (bottomY - h).coerceAtLeast(0f)
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, topY),
                        size = Size(barWidth, (bottomY - topY).coerceAtLeast(2f)),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )
                    bottomY = topY
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            points.forEach { p ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = p.shortLabel.take(3),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = p.total.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LegendDot(color = StatusVerifiedFg, label = stringResource(R.string.ad_att_present))
            LegendDot(color = StatusWarningFg, label = stringResource(R.string.ad_att_late))
            LegendDot(color = StatusReadyFg, label = stringResource(R.string.ad_att_on_leave))
            LegendDot(color = StatusErrorFg, label = stringResource(R.string.ad_att_absent))
        }
    }
}

@Composable
fun DepartmentBarRow(
    item: DepartmentSummaryItem,
    maxCount: Int,
    modifier: Modifier = Modifier,
) {
    val safeMax = maxCount.coerceAtLeast(1)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeFraction = (item.activeEmployees.toFloat() / safeMax.toFloat()).coerceIn(0f, 1f)
    val totalFraction = (item.totalEmployees.toFloat() / safeMax.toFloat()).coerceIn(0f, 1f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.departmentName,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.ad_department_active_meta, item.activeEmployees, item.totalEmployees),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
        ) {
            drawRect(color = trackColor, size = size)
            if (totalFraction > 0f) {
                drawRect(
                    color = MedicalTeal.copy(alpha = 0.28f),
                    size = Size(size.width * totalFraction, size.height),
                )
            }
            if (activeFraction > 0f) {
                drawRect(
                    color = MedicalTeal,
                    size = Size(size.width * activeFraction, size.height),
                )
            }
        }
    }
}

@Composable
private fun LegendChip(
    color: Color,
    label: String,
    value: Int,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "$label $value",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LegendDot(
    color: Color,
    label: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
