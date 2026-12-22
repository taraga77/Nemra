package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.DriverRecord
import com.example.data.NotificationRecord
import com.example.data.QueueEntry
import com.example.data.QueueStatus
import com.example.data.TripRecord
import com.example.data.TripStatus
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.notifications.TurnNotifier
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.QueueTableCard
import com.example.ui.components.TurnAlertBanner
import com.example.ui.components.formatArabicTimestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DriverDashboardScreen(
    profile: UserProfile,
    myDriver: DriverRecord?,
    queueState: UiState<List<QueueEntry>>,
    myTrips: List<TripRecord>,
    myNotifications: List<NotificationRecord>,
    onMarkNotificationRead: (String) -> Unit,
    onRetry: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var hasNotifPerm by remember { mutableStateOf(TurnNotifier.hasNotificationPermission(context)) }
    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
        onShowMessage(
            if (granted) "تم تفعيل تنبيهات الدور على هذا الهاتف."
            else "يمكنك متابعة التنبيهات مباشرة داخل التطبيق."
        )
    }

    val queueEntries = (queueState as? UiState.Success)?.data.orEmpty()
    val activeEntry = remember(queueEntries) {
        queueEntries.firstOrNull { it.parsedStatus == QueueStatus.ACTIVE }
    }
    val waitingList = remember(queueEntries) {
        queueEntries.filter { it.parsedStatus == QueueStatus.WAITING }.sortedBy { it.position }
    }
    val myQueueEntry = remember(queueEntries, myDriver, profile.userId) {
        queueEntries.firstOrNull { entry ->
            (myDriver != null && entry.driverId == myDriver.id) ||
                (entry.ownerUserId.isNotBlank() && entry.ownerUserId == profile.userId)
        }
    }

    // Trigger local Android notification when driver's turn arrives (once per call timestamp)
    var lastNotifiedCalledKey by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(myQueueEntry?.status, myQueueEntry?.calledAt?.seconds) {
        if (myQueueEntry?.parsedStatus == QueueStatus.ACTIVE) {
            val key = "${myQueueEntry.driverId}_${myQueueEntry.calledAt?.seconds ?: 0L}"
            if (key != lastNotifiedCalledKey) {
                lastNotifiedCalledKey = key
                TurnNotifier.showTurnArrivedNotification(context)
            }
        }
    }

    val lastUpdateText = remember(queueEntries) {
        SimpleDateFormat("hh:mm:ss a", Locale.forLanguageTag("ar")).format(Date())
    }

    val isMyTurn = myQueueEntry?.parsedStatus == QueueStatus.ACTIVE
    val isWaiting = myQueueEntry?.parsedStatus == QueueStatus.WAITING
    val isOnTrip = myQueueEntry?.parsedStatus == QueueStatus.ON_TRIP
    val myPosition = if (isWaiting) myQueueEntry?.position else null
    val aheadCount = myPosition?.let { (it - 1L).coerceAtLeast(0L) }

    val rickshawNumber = myDriver?.rickshawNumber?.ifBlank { null }
        ?: myQueueEntry?.rickshawNumber?.ifBlank { null }
        ?: profile.rickshawNumber.ifBlank { "غير مرتبط بعد" }

    val statusText = when {
        isMyTurn -> "دورك الآن للتحميل!"
        isWaiting -> "في قائمة الانتظار"
        isOnTrip -> "أنت في المشوار حالياً"
        myDriver == null -> "لم يتم ربط رقم الركشة بعد"
        else -> "غير مدرج في الدور حالياً"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Giant Turn Arrival Alert Banner
        if (isMyTurn) {
            item {
                TurnAlertBanner(rickshawNumber = rickshawNumber)
            }
        }

        // Welcome & Metrics Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "مرحباً بك، ${myDriver?.fullName ?: profile.fullName}",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "رقم الركشة: $rickshawNumber",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        // Notification Permission Control
                        if (hasNotifPerm) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Notifications,
                                        contentDescription = "التنبيهات مفعلة",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "مفعّلة",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Button(
                                onClick = {
                                    permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("enable_notifications_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.NotificationsOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("تفعيل التنبيهات")
                            }
                        }
                    }

                    // 2x2 Metric Grid
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DriverMetricBox(
                            label = "ترتيبك الحالي",
                            value = when {
                                isMyTurn -> "الآن!"
                                myPosition != null -> "#$myPosition"
                                else -> "—"
                            },
                            highlight = true,
                            modifier = Modifier.weight(1f)
                        )
                        DriverMetricBox(
                            label = "الركشات أمامك",
                            value = when {
                                isMyTurn -> "0"
                                aheadCount != null -> "$aheadCount"
                                else -> "—"
                            },
                            highlight = false,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DriverMetricBox(
                            label = "حالة الدور",
                            value = statusText,
                            highlight = false,
                            modifier = Modifier.weight(1f)
                        )
                        DriverMetricBox(
                            label = "آخر تحديث",
                            value = lastUpdateText,
                            highlight = false,
                            icon = Icons.Outlined.Refresh,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Prompt driver to share UID for linking if not linked yet
                    if (myDriver == null) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "لربط حسابك بركشتك",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = "أرسل معرّف حسابك للمشرف ليربطه برقم ركشتك وتصلك إشعارات دورك.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(profile.userId))
                                        onShowMessage("تم نسخ معرّف الحساب (UID) بنجاح.")
                                    },
                                    modifier = Modifier.testTag("copy_uid_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = "نسخ معرّف الحساب",
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                    }

                    if (isOnTrip) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "أنت مسجل حالياً في مشوار. عند عودتك للموقف سيقوم المشرف بإعادتك يدوياً إلى نهاية الدور.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // Current Active Rickshaw (if not this driver)
        if (activeEntry != null && !isMyTurn) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccessTime,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "الركشة النشطة للتحميل الآن",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "${activeEntry.driverName} — ركشة ${activeEntry.rickshawNumber}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Full Queue View
        item {
            Text(
                text = "قائمة الدور الكاملة (خط 61)",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        item {
            when (queueState) {
                is UiState.Loading -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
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
                    waitingList = waitingList,
                    highlightDriverId = myDriver?.id,
                    highlightOwnerUserId = profile.userId
                )
            }
        }

        // My Notifications History
        item {
            Text(
                text = "سجل إشعاراتي (${myNotifications.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (myNotifications.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Notifications,
                    title = "لا توجد إشعارات بعد",
                    subtitle = "عندما يستدعيك المشرف سيظهر التنبيه هنا فوراً."
                )
            }
        } else {
            myNotifications.take(15).forEach { notif ->
                item(key = "notif_${notif.id}") {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = if (notif.read) MaterialTheme.colorScheme.surface
                            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (notif.read) MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = notif.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = notif.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatArabicTimestamp(notif.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            if (!notif.read) {
                                TextButton(
                                    onClick = { onMarkNotificationRead(notif.id) },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DoneAll,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("قرأتها")
                                }
                            }
                        }
                    }
                }
            }
        }

        // My Trips History
        item {
            Text(
                text = "سجل مشاويري (${myTrips.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (myTrips.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.DirectionsCar,
                    title = "لا توجد مشاوير مسجلة بعد",
                    subtitle = "ستظهر هنا أوقات انطلاقك وعودتك إلى الدور."
                )
            }
        } else {
            myTrips.take(15).forEach { trip ->
                item(key = "trip_${trip.id}") {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "انطلاق: ${formatArabicTimestamp(trip.departureTime)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (trip.returnTime != null) {
                                        "العودة للدور: ${formatArabicTimestamp(trip.returnTime)}"
                                    } else {
                                        "في المشوار حالياً"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (trip.parsedStatus == TripStatus.ON_TRIP) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                }
                            ) {
                                Text(
                                    text = trip.parsedStatus.arabicLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (trip.parsedStatus == TripStatus.ON_TRIP) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DriverMetricBox(
    label: String,
    value: String,
    highlight: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (highlight) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = value,
                style = if (highlight) MaterialTheme.typography.headlineSmall
                else MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = if (highlight) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
