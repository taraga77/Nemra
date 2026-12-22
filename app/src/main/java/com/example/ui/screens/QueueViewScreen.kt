package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.DriverRecord
import com.example.data.QueueEntry
import com.example.data.QueueStatus
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.QueueTableCard

@Composable
fun QueueViewScreen(
    profile: UserProfile,
    myDriver: DriverRecord?,
    queueState: UiState<List<QueueEntry>>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val entries = (queueState as? UiState.Success)?.data.orEmpty()
    val activeEntry = remember(entries) {
        entries.firstOrNull { it.parsedStatus == QueueStatus.ACTIVE }
    }
    val waitingList = remember(entries) {
        entries.filter { it.parsedStatus == QueueStatus.WAITING }.sortedBy { it.position }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "قائمة الدور",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "تحديث فوري لجميع المشرفين والسائقين — ${waitingList.size} ركشة في الانتظار",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            when (queueState) {
                is UiState.Loading -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
                is UiState.Error -> ErrorRetryCard(message = queueState.message, onRetry = onRetry)
                is UiState.Success -> QueueTableCard(
                    activeEntry = activeEntry,
                    waitingList = waitingList,
                    highlightDriverId = myDriver?.id,
                    highlightOwnerUserId = profile.userId
                )
            }
        }
    }
}
