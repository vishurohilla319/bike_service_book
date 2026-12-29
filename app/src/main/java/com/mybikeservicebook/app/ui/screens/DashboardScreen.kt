package com.mybikeservicebook.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mybikeservicebook.app.data.model.Bike
import com.mybikeservicebook.app.data.model.MaintenanceReminder
import com.mybikeservicebook.app.data.model.ReminderDueStatus
import com.mybikeservicebook.app.data.model.ServiceRecord
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.domain.ReminderEvaluator
import com.mybikeservicebook.app.ui.components.ElevatedSectionCard
import com.mybikeservicebook.app.ui.components.EmptyFeatureState
import com.mybikeservicebook.app.ui.components.LocalPhotoImage
import com.mybikeservicebook.app.ui.components.PillTag
import com.mybikeservicebook.app.ui.components.ReminderStatusBadge
import com.mybikeservicebook.app.ui.components.ServiceTypeBadge
import com.mybikeservicebook.app.ui.theme.AppColors
import com.mybikeservicebook.app.ui.theme.MonoTextStyles

@Composable
fun DashboardScreen(
    selectedBike: Bike?,
    records: List<ServiceRecord>,
    reminders: List<MaintenanceReminder>,
    isLoading: Boolean,
    loadError: String?,
    onRetry: () -> Unit,
    onAddBike: () -> Unit,
    onEditBike: (Bike) -> Unit,
    onDeleteBike: (Bike) -> Unit,
    onUpdateOdometer: (Bike, Long) -> Unit,
    onAddRecord: () -> Unit,
    onOpenRecord: (String) -> Unit,
    onOpenReminders: () -> Unit
) {
    var showOdometerDialog by remember { mutableStateOf(false) }
    var showDeleteBikeDialog by remember { mutableStateOf(false) }

    if (selectedBike == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            ElevatedSectionCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when {
                        isLoading -> {
                            CircularProgressIndicator(color = AppColors.Navy)
                            Text("Loading your garage...", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Connecting to Neon PostgreSQL to sync your bikes and reminders.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        !loadError.isNullOrBlank() -> {
                            Text("Could not load garage", style = MaterialTheme.typography.titleMedium)
                            Text(
                                loadError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = onRetry,
                                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Navy)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                        else -> {
                            Text("Your garage is empty", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Add your motorcycle to track services, spare parts, bills, and maintenance alerts.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = onAddBike,
                                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Navy)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Add First Bike")
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val now = System.currentTimeMillis()
    val urgentReminders = reminders.filter {
        if (it.isCompleted) return@filter false
        val status = ReminderEvaluator.evaluateStatus(it, selectedBike.currentKilometer, now)
        status == ReminderDueStatus.OVERDUE || status == ReminderDueStatus.DUE_SOON
    }
    val totalSpend = records.sumOf { it.totalAmount }
    val lastRecord = records.maxByOrNull { it.serviceDateMillis }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Bike Hero Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = AppColors.Navy),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(172.dp)
                            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                    ) {
                        LocalPhotoImage(
                            pathOrUrl = selectedBike.photoUrl.ifBlank { selectedBike.photoFileId },
                            contentDescription = selectedBike.displayName,
                            placeholderText = "Tap Edit to add bike photo",
                            modifier = Modifier.fillMaxSize()
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = AppColors.Navy.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                IconButton(
                                    onClick = { onEditBike(selectedBike) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = "Edit Bike",
                                        tint = AppColors.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Surface(
                                color = AppColors.Navy.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                IconButton(
                                    onClick = { showDeleteBikeDialog = true },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Remove Bike",
                                        tint = AppColors.ErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedBike.displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = AppColors.White
                                )
                                Text(
                                    text = listOfNotNull(
                                        selectedBike.registrationNumber.takeIf { it.isNotBlank() },
                                        selectedBike.purchaseYear.toString()
                                    ).joinToString(" · "),
                                    style = MonoTextStyles.Small,
                                    color = AppColors.White.copy(alpha = 0.78f)
                                )
                            }
                        }

                        Surface(
                            color = AppColors.White.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Speed,
                                        contentDescription = null,
                                        tint = AppColors.AccentOrange
                                    )
                                    Column {
                                        Text(
                                            text = "Current Odometer",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppColors.White.copy(alpha = 0.7f)
                                        )
                                        Text(
                                            text = Formatters.km(selectedBike.currentKilometer),
                                            style = MonoTextStyles.Large,
                                            color = AppColors.White
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { showOdometerDialog = true },
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        AppColors.AccentOrange
                                    ),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = AppColors.AccentOrange
                                    )
                                ) {
                                    Text("Update")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick stats
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ElevatedSectionCard(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Filled.EventAvailable,
                            contentDescription = null,
                            tint = AppColors.BurntOrange,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Last Service",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (lastRecord != null) {
                        Text(
                            text = Formatters.date(lastRecord.serviceDateMillis),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = Formatters.km(lastRecord.kilometerReading),
                            style = MonoTextStyles.Small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text("No records", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Log first service",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.BurntOrange,
                            modifier = Modifier.clickable(onClick = onAddRecord)
                        )
                    }
                }

                ElevatedSectionCard(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Total Spend",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = Formatters.currency(totalSpend),
                        style = MonoTextStyles.Large,
                        color = AppColors.Navy
                    )
                    Text(
                        text = "Across ${records.size} ${if (records.size == 1) "service" else "services"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Alerts section
        item {
            ElevatedSectionCard(
                title = "Maintenance Alerts",
                trailing = {
                    TextButton(onClick = onOpenReminders) {
                        Text("View All")
                    }
                }
            ) {
                if (urgentReminders.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = AppColors.Success
                        )
                        Text(
                            text = "All maintenance reminders are on schedule for ${selectedBike.shortName}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    urgentReminders.take(3).forEach { reminder ->
                        val status = ReminderEvaluator.evaluateStatus(reminder, selectedBike.currentKilometer, now)
                        val statusText = ReminderEvaluator.formatStatusText(reminder, selectedBike.currentKilometer, now)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(AppColors.SurfaceContainer)
                                .clickable(onClick = onOpenReminders)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Filled.NotificationsActive,
                                    contentDescription = null,
                                    tint = if (status == ReminderDueStatus.OVERDUE) AppColors.Error else AppColors.Warning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = reminder.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            ReminderStatusBadge(status = status, text = statusText)
                        }
                    }
                }
            }
        }

        // Recent service records
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recent Service Records", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onAddRecord) {
                    Text("+ Add Service Record")
                }
            }
        }

        if (records.isEmpty()) {
            item {
                EmptyFeatureState(
                    title = "No service records yet for ${selectedBike.shortName}",
                    message = "Tap \"Add Service Record\" above to record your first maintenance visit.",
                    actionLabel = "Add Service Record",
                    onAction = onAddRecord
                )
            }
        } else {
            items(records.take(5), key = { it.id }) { record ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenRecord(record.id) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = AppColors.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ServiceTypeBadge(record.serviceType)
                            Text(
                                text = Formatters.currency(record.totalAmount),
                                style = MonoTextStyles.Medium,
                                color = AppColors.Navy,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = record.serviceCenterName.ifBlank { "Service Visit" },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PillTag(Formatters.date(record.serviceDateMillis))
                            PillTag(Formatters.km(record.kilometerReading))
                            if (record.billAttachments.isNotEmpty()) {
                                PillTag(
                                    text = "${record.billAttachments.size} ${if (record.billAttachments.size == 1) "Bill" else "Bills"}",
                                    backgroundColor = AppColors.SuccessContainer,
                                    contentColor = AppColors.OnSuccessContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showOdometerDialog) {
        UpdateOdometerDialog(
            bike = selectedBike,
            onDismiss = { showOdometerDialog = false },
            onSave = { newKm ->
                showOdometerDialog = false
                onUpdateOdometer(selectedBike, newKm)
            }
        )
    }

    if (showDeleteBikeDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteBikeDialog = false },
            title = { Text("Remove ${selectedBike.displayName}?") },
            text = {
                Text("This will permanently remove ${selectedBike.registrationNumber.ifBlank { selectedBike.shortName }} along with all its service records, bills, and reminders.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteBikeDialog = false
                    onDeleteBike(selectedBike)
                }) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteBikeDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun UpdateOdometerDialog(
    bike: Bike,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit
) {
    var kmText by remember { mutableStateOf(bike.currentKilometer.toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update Odometer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Keep your kilometer reading accurate for service reminders.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = kmText,
                    onValueChange = { kmText = it.filter(Char::isDigit); error = null },
                    label = { Text("Current Kilometer Reading") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = kmText.toLongOrNull()
                if (parsed == null || parsed < 0L) {
                    error = "Enter a valid odometer reading"
                } else {
                    onSave(parsed)
                }
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
