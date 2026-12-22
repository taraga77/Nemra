package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DriverRecord
import com.example.data.QueueEntry
import com.example.data.QueueMeta
import com.example.data.QueueStatus
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.QueueTableCard
import com.example.ui.components.StatSummaryCard

@Composable
fun SupervisorDashboardScreen(
    profile: UserProfile,
    queueState: UiState<List<QueueEntry>>,
    queueMeta: QueueMeta?,
    driversState: UiState<List<DriverRecord>>,
    isBusy: Boolean,
    onCallNext: () -> Unit,
    onConfirmDeparture: (driverId: String, rickshawNumber: String) -> Unit,
    onNavigateAddRickshaw: () -> Unit,
    onNavigateTrips: () -> Unit,
    onNavigateQueue: () -> Unit,
    onNavigateLogs: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCallConfirm by remember { mutableStateOf(false) }
    var showDepartConfirm by remember { mutableStateOf(false) }

    val queueEntries = (queueState as? UiState.Success)?.data.orEmpty()
    val drivers = (driversState as? UiState.Success)?.data.orEmpty()

    val activeEntry = remember(queueEntries) {
        queueEntries.firstOrNull { it.parsedStatus == QueueStatus.ACTIVE }
    }
    val waitingList = remember(queueEntries) {
        queueEntries.filter { it.parsedStatus == QueueStatus.WAITING }.sortedBy { it.position }
    }
    val nextInLine = waitingList.firstOrNull()
    val onTripCount = queueMeta?.onTripIds?.size ?: queueEntries.count { it.parsedStatus == QueueStatus.ON_TRIP }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header greeting
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "لوحة التحكم",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "مرحباً ${profile.fullName} — إدارة فورية لدور ركشات خط 61",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3 Stat Summary Cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatSummaryCard(
                    title = "إجمالي الركشات",
                    value = "${drivers.size}",
                    icon = Icons.Outlined.Groups,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                StatSummaryCard(
                    title = "في الانتظار",
                    value = "${waitingList.size}",
                    icon = Icons.Outlined.AccessTime,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                StatSummaryCard(
                    title = "في المشوار",
                    value = "$onTripCount",
                    icon = Icons.Outlined.DirectionsCar,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Active Rickshaw Card (Currently loading)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("active_rickshaw_card"),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = if (activeEntry != null) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ),
                border = BorderStroke(
                    width = if (activeEntry != null) 2.dp else 1.dp,
                    color = if (activeEntry != null) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayCircle,
                                contentDescription = null,
                                tint = if (activeEntry != null) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "الركشة النشطة حالياً (قيد التحميل)",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (activeEntry != null) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (activeEntry != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondary,
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = "تم الاستدعاء",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (activeEntry != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = activeEntry.driverName,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "ركشة رقم: ${activeEntry.rickshawNumber}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Button(
                            onClick = { showDepartConfirm = true },
                            enabled = !isBusy,
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("confirm_departure_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "تأكيد المغادرة (انطلق في المشوار)",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    } else {
                        Text(
                            text = "لا توجد ركشة نشطة للتحميل حالياً. اضغط على \"استدعاء الركشة التالية\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Next Rickshaw in Line
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "الركشة التالية في الدور",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (nextInLine != null) {
                            Text(
                                text = nextInLine.driverName,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "ركشة رقم: ${nextInLine.rickshawNumber}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Text(
                                text = "قائمة الانتظار فارغة حالياً",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (nextInLine != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Text(
                                text = "#1",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Primary Call Next Big Action Button
        item {
            Button(
                onClick = { showCallConfirm = true },
                enabled = nextInLine != null && activeEntry == null && !isBusy,
                shape = MaterialTheme.shapes.large,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("call_next_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.NotificationsActive,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "استدعاء الركشة التالية",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Remaining Supervisor Action Buttons Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DashboardActionTile(
                        label = "إضافة ركشة جديدة",
                        icon = Icons.Filled.AddCircle,
                        onClick = onNavigateAddRickshaw,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("action_add_rickshaw")
                    )
                    DashboardActionTile(
                        label = "الركشات في المشوار ($onTripCount)",
                        icon = Icons.Filled.DirectionsCar,
                        onClick = onNavigateTrips,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("action_active_trips")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DashboardActionTile(
                        label = "إعادة ركشة إلى الدور",
                        icon = Icons.Outlined.Replay,
                        onClick = onNavigateTrips,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("action_return_rickshaw")
                    )
                    DashboardActionTile(
                        label = "عرض قائمة الانتظار",
                        icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                        onClick = onNavigateQueue,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("action_view_queue")
                    )
                }
                OutlinedButton(
                    onClick = onNavigateLogs,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("action_activity_logs")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "سجل العمليات",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Complete Queue Section
        item {
            Text(
                text = "قائمة الدور الكاملة",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        item {
            when (queueState) {
                is UiState.Loading -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
                is UiState.Error -> ErrorRetryCard(
                    message = queueState.message,
                    onRetry = onRetry
                )
                is UiState.Success -> QueueTableCard(
                    activeEntry = activeEntry,
                    waitingList = waitingList
                )
            }
        }
    }

    // Confirmation Dialogs
    if (showCallConfirm && nextInLine != null) {
        ConfirmActionDialog(
            title = "تأكيد استدعاء الركشة التالية",
            message = "هل تريد استدعاء السائق (${nextInLine.driverName}) بركشة رقم (${nextInLine.rickshawNumber}) للتحميل الآن؟ سيتم إرسال تنبيه له وتقديم باقي السائقين تلقائياً.",
            confirmLabel = "نعم، استدعاء الآن",
            isLoading = isBusy,
            onConfirm = {
                onCallNext()
                showCallConfirm = false
            },
            onDismiss = { showCallConfirm = false }
        )
    }

    if (showDepartConfirm && activeEntry != null) {
        ConfirmActionDialog(
            title = "تأكيد مغادرة الركشة",
            message = "هل غادرت الركشة رقم (${activeEntry.rickshawNumber}) للسائق (${activeEntry.driverName}) في المشوار؟ ستنتقل إلى شاشة \"الركشات في المشوار\" ولن تعود للدور تلقائياً.",
            confirmLabel = "تأكيد المغادرة",
            confirmColor = MaterialTheme.colorScheme.secondary,
            isLoading = isBusy,
            onConfirm = {
                onConfirmDeparture(activeEntry.driverId, activeEntry.rickshawNumber)
                showDepartConfirm = false
            },
            onDismiss = { showDepartConfirm = false }
        )
    }
}

@Composable
private fun DashboardActionTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(74.dp),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
