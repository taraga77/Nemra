package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ActivityLog
import com.example.data.SupervisorRecord
import com.example.data.TripRecord
import com.example.data.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.formatArabicTimestamp

private enum class LogsTab(val label: String) {
    LOGS("سجل العمليات"),
    TRIPS("سجل المشاوير"),
    SUPERVISORS("المشرفون")
}

@Composable
fun ActivityLogsScreen(
    logsState: UiState<List<ActivityLog>>,
    tripsState: UiState<List<TripRecord>>,
    supervisors: List<SupervisorRecord>,
    isBootstrappedSupervisor: Boolean,
    isBusy: Boolean,
    onAuthorizeSupervisor: (uid: String, email: String, name: String, onSuccess: () -> Unit) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(LogsTab.LOGS) }
    var filterQuery by remember { mutableStateOf("") }

    var newSupUid by remember { mutableStateOf("") }
    var newSupEmail by remember { mutableStateOf("") }
    var newSupName by remember { mutableStateOf("") }

    val availableTabs = if (isBootstrappedSupervisor) LogsTab.entries else listOf(LogsTab.LOGS, LogsTab.TRIPS)

    val q = filterQuery.trim().lowercase()
    val filteredLogs = remember(logsState, q) {
        val list = (logsState as? UiState.Success)?.data.orEmpty()
        if (q.isEmpty()) list else list.filter {
            it.rickshawNumber.lowercase().contains(q) ||
                it.driverName.lowercase().contains(q) ||
                it.supervisorName.lowercase().contains(q) ||
                it.details.lowercase().contains(q)
        }
    }
    val filteredTrips = remember(tripsState, q) {
        val list = (tripsState as? UiState.Success)?.data.orEmpty()
        if (q.isEmpty()) list else list.filter {
            it.rickshawNumber.lowercase().contains(q) ||
                it.driverName.lowercase().contains(q) ||
                it.calledByName.lowercase().contains(q) ||
                it.reAddedByName.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "سجل العمليات",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "سجل تدقيق كامل متاح للمشرفين المعتمدين فقط",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableTabs.forEach { tab ->
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = { Text(tab.label) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("logs_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        if (selectedTab != LogsTab.SUPERVISORS) {
            item {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "بحث") },
                    placeholder = { Text("بحث برقم الركشة أو السائق أو المشرف...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        when (selectedTab) {
            LogsTab.LOGS -> {
                when (logsState) {
                    is UiState.Loading -> item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalArrangement = Arrangement.Center
                        ) { CircularProgressIndicator() }
                    }
                    is UiState.Error -> item {
                        ErrorRetryCard(message = logsState.message, onRetry = onRetry)
                    }
                    is UiState.Success -> {
                        if (filteredLogs.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    icon = Icons.Outlined.History,
                                    title = "لا توجد عمليات مسجلة",
                                    subtitle = "ستُسجل هنا جميع عمليات الإضافة والاستدعاء والمغادرة والإعادة."
                                )
                            }
                        } else {
                            items(filteredLogs, key = { it.id }) { log ->
                                Card(
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = MaterialTheme.shapes.small,
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = log.parsedAction.arabicLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                            Text(
                                                text = formatArabicTimestamp(log.timestamp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = log.details,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "المشرف: ${log.supervisorName} • ركشة: ${log.rickshawNumber}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LogsTab.TRIPS -> {
                when (tripsState) {
                    is UiState.Loading -> item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalArrangement = Arrangement.Center
                        ) { CircularProgressIndicator() }
                    }
                    is UiState.Error -> item {
                        ErrorRetryCard(message = tripsState.message, onRetry = onRetry)
                    }
                    is UiState.Success -> {
                        if (filteredTrips.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    icon = Icons.Outlined.History,
                                    title = "لا توجد مشاوير مسجلة",
                                    subtitle = "ستظهر هنا أوقات المغادرة والعودة وأسماء المشرفين."
                                )
                            }
                        } else {
                            items(filteredTrips, key = { it.id }) { trip ->
                                Card(
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "${trip.driverName} — ركشة ${trip.rickshawNumber}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "المغادرة: ${formatArabicTimestamp(trip.departureTime)} (المشرف: ${trip.calledByName})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = if (trip.returnTime != null) {
                                                "العودة للدور: ${formatArabicTimestamp(trip.returnTime)} (أعادها: ${trip.reAddedByName})"
                                            } else {
                                                "لا تزال في المشوار حالياً"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LogsTab.SUPERVISORS -> {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = "اعتماد مشرف جديد (الحد الأقصى 3)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            OutlinedTextField(
                                value = newSupName,
                                onValueChange = { newSupName = it },
                                label = { Text("اسم المشرف") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newSupEmail,
                                onValueChange = { newSupEmail = it },
                                label = { Text("بريد Google للمشرف") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newSupUid,
                                onValueChange = { newSupUid = it },
                                label = { Text("معرّف حساب Google (UID)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    onAuthorizeSupervisor(newSupUid, newSupEmail, newSupName) {
                                        newSupUid = ""
                                        newSupEmail = ""
                                        newSupName = ""
                                    }
                                },
                                enabled = !isBusy && newSupUid.isNotBlank() && newSupEmail.isNotBlank() && newSupName.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            ) {
                                Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("اعتماد صلاحية مشرف")
                            }
                        }
                    }
                }

                items(supervisors, key = { it.id }) { sup ->
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(sup.fullName, style = MaterialTheme.typography.titleSmall)
                            Text(sup.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
