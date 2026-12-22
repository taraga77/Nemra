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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.DriverRecord
import com.example.data.QueueEntry
import com.example.data.QueueStatus
import com.example.data.UiState
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.StatusPill

@Composable
fun AddRickshawScreen(
    driversState: UiState<List<DriverRecord>>,
    queueState: UiState<List<QueueEntry>>,
    isBusy: Boolean,
    onRegisterDriver: (
        fullName: String,
        rickshawNumber: String,
        phoneNumber: String,
        ownerUserId: String,
        ownerEmail: String,
        addToQueue: Boolean,
        onSuccess: () -> Unit
    ) -> Unit,
    onAddExistingToQueue: (DriverRecord) -> Unit,
    onToggleDriverActive: (DriverRecord) -> Unit,
    onLinkDriverAccount: (DriverRecord, String, String, () -> Unit) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    var fullName by remember { mutableStateOf("") }
    var rickshawNumber by remember { mutableStateOf("") }
    var phoneNumber by remember { mutableStateOf("") }
    var ownerEmail by remember { mutableStateOf("") }
    var ownerUserId by remember { mutableStateOf("") }
    var addToQueue by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }

    var driverToAdd by remember { mutableStateOf<DriverRecord?>(null) }
    var driverToLink by remember { mutableStateOf<DriverRecord?>(null) }
    var linkUidInput by remember { mutableStateOf("") }
    var linkEmailInput by remember { mutableStateOf("") }

    val drivers = (driversState as? UiState.Success)?.data.orEmpty()
    val queueMap = remember(queueState) {
        (queueState as? UiState.Success)?.data.orEmpty().associateBy { it.driverId }
    }
    val filteredDrivers = remember(drivers, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) drivers
        else drivers.filter {
            it.fullName.lowercase().contains(q) ||
                it.rickshawNumber.lowercase().contains(q) ||
                it.phoneNumber.contains(q)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "إضافة ركشة",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "تسجيل سائق جديد برقم ركشة فريد أو إدراج سائق مسجل في نهاية الدور",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Registration Form Card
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PersonAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "تسجيل سائق وركشة جديدة",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("الاسم الكامل للسائق") },
                        placeholder = { Text("مثال: أحمد محمد علي") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("driver_name_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = rickshawNumber,
                            onValueChange = { rickshawNumber = it },
                            label = { Text("رقم الركشة (فريد)") },
                            placeholder = { Text("1001") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("rickshaw_number_input")
                        )
                        OutlinedTextField(
                            value = phoneNumber,
                            onValueChange = { phoneNumber = it },
                            label = { Text("رقم الهاتف") },
                            placeholder = { Text("0912345678") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("driver_phone_input")
                        )
                    }

                    OutlinedTextField(
                        value = ownerEmail,
                        onValueChange = { ownerEmail = it },
                        label = { Text("بريد حساب Google للسائق (اختياري)") },
                        placeholder = { Text("driver@gmail.com") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("driver_email_input")
                    )

                    OutlinedTextField(
                        value = ownerUserId,
                        onValueChange = { ownerUserId = it },
                        label = { Text("معرّف حساب السائق UID (اختياري لربط التنبيهات)") },
                        placeholder = { Text("ينسخه السائق من لوحته") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("driver_uid_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = addToQueue,
                            onCheckedChange = { addToQueue = it },
                            modifier = Modifier.testTag("auto_add_queue_checkbox")
                        )
                        Text(
                            text = "إضافة الركشة إلى قائمة الدور فوراً بعد التسجيل",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Button(
                        onClick = {
                            onRegisterDriver(
                                fullName,
                                rickshawNumber,
                                phoneNumber,
                                ownerUserId,
                                ownerEmail,
                                addToQueue
                            ) {
                                fullName = ""
                                rickshawNumber = ""
                                phoneNumber = ""
                                ownerEmail = ""
                                ownerUserId = ""
                            }
                        },
                        enabled = !isBusy && fullName.isNotBlank() && rickshawNumber.isNotBlank() && phoneNumber.isNotBlank(),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("submit_register_driver_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("حفظ وتسجيل السائق")
                        }
                    }
                }
            }
        }

        // Registered Drivers Header + Search
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "السائقون المسجلون (${drivers.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "بحث") },
                    placeholder = { Text("بحث بالاسم أو رقم الركشة أو الهاتف...") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_drivers_input")
                )
            }
        }

        when (driversState) {
            is UiState.Loading -> item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> item {
                ErrorRetryCard(message = driversState.message, onRetry = onRetry)
            }
            is UiState.Success -> {
                if (filteredDrivers.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.People,
                            title = "لا يوجد سائقون مطابقون",
                            subtitle = "استخدم النموذج بالأعلى لتسجيل أول سائق في خط 61."
                        )
                    }
                } else {
                    items(filteredDrivers, key = { it.id }) { driver ->
                        val qEntry = queueMap[driver.id]
                        val qStatus = qEntry?.parsedStatus
                        val canAdd = driver.active && (qStatus == null || qStatus == QueueStatus.IDLE)

                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = driver.fullName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "ركشة ${driver.rickshawNumber} • هاتف: ${driver.phoneNumber}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (driver.ownerEmail.isNotBlank()) {
                                            Text(
                                                text = "الحساب: ${driver.ownerEmail}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }

                                    if (!driver.active) {
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = MaterialTheme.colorScheme.errorContainer
                                        ) {
                                            Text(
                                                text = "معطّل",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    } else if (qStatus != null) {
                                        StatusPill(status = qStatus)
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (canAdd) {
                                        Button(
                                            onClick = { driverToAdd = driver },
                                            enabled = !isBusy,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("add_driver_queue_${driver.rickshawNumber}")
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("إضافة للدور")
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            driverToLink = driver
                                            linkUidInput = driver.ownerUserId
                                            linkEmailInput = driver.ownerEmail
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Link, contentDescription = "ربط حساب", modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("ربط")
                                    }

                                    OutlinedButton(
                                        onClick = { onToggleDriverActive(driver) },
                                        enabled = !isBusy,
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = if (driver.active) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (driver.active) "تعطيل" else "تفعيل")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    driverToAdd?.let { driver ->
        ConfirmActionDialog(
            title = "إضافة ركشة إلى الدور",
            message = "هل تريد إضافة الركشة (${driver.rickshawNumber}) للسائق (${driver.fullName}) إلى نهاية قائمة الانتظار؟",
            confirmLabel = "نعم، إضافة للدور",
            isLoading = isBusy,
            onConfirm = {
                onAddExistingToQueue(driver)
                driverToAdd = null
            },
            onDismiss = { driverToAdd = null }
        )
    }

    driverToLink?.let { driver ->
        AlertDialog(
            onDismissRequest = { if (!isBusy) driverToLink = null },
            title = { Text("ربط حساب Google للسائق") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${driver.fullName} — ركشة ${driver.rickshawNumber}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = linkUidInput,
                        onValueChange = { linkUidInput = it },
                        label = { Text("معرّف حساب السائق (UID)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = linkEmailInput,
                        onValueChange = { linkEmailInput = it },
                        label = { Text("البريد الإلكتروني (اختياري)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onLinkDriverAccount(driver, linkUidInput, linkEmailInput) {
                            driverToLink = null
                        }
                    },
                    enabled = !isBusy && linkUidInput.isNotBlank(),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("حفظ الربط")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { driverToLink = null },
                    enabled = !isBusy,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("إلغاء")
                }
            }
        )
    }
}
