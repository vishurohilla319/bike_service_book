package com.mybikeservicebook.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BuildCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mybikeservicebook.app.data.model.Bike
import com.mybikeservicebook.app.data.model.MaintenanceReminder
import com.mybikeservicebook.app.data.model.ReminderCategory
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.domain.ReminderEvaluator
import com.mybikeservicebook.app.ui.components.AppDatePickerDialog
import com.mybikeservicebook.app.ui.components.ElevatedSectionCard
import com.mybikeservicebook.app.ui.components.EmptyFeatureState
import com.mybikeservicebook.app.ui.components.ReminderStatusBadge
import com.mybikeservicebook.app.ui.theme.AppColors

@Composable
fun RemindersScreen(
    selectedBike: Bike?,
    reminders: List<MaintenanceReminder>,
    showAddDialog: Boolean,
    onDismissAddDialog: () -> Unit,
    onSaveReminder: (MaintenanceReminder, () -> Unit, (String) -> Unit) -> Unit,
    onToggleCompleted: (MaintenanceReminder, Boolean) -> Unit,
    onToggleNotification: (MaintenanceReminder, Boolean) -> Unit,
    onDeleteReminder: (MaintenanceReminder) -> Unit
) {
    val context = LocalContext.current
    var editingReminder by remember { mutableStateOf<MaintenanceReminder?>(null) }
    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasNotifPermission = granted }

    if (selectedBike == null) {
        EmptyFeatureState(
            title = "No bike selected",
            message = "Add or select a bike on the Dashboard to schedule maintenance reminders.",
            modifier = Modifier.padding(16.dp)
        )
        return
    }

    val now = System.currentTimeMillis()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            item {
                ElevatedSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Android Push Alerts", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Allow notifications so you never miss overdue oil changes or service dates.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text("Allow")
                        }
                    }
                }
            }
        }

        if (reminders.isEmpty()) {
            item {
                EmptyFeatureState(
                    title = "No reminders for ${selectedBike.shortName}",
                    message = "Tap the + button below to schedule oil changes, brake inspections, or periodic service alerts."
                )
            }
        } else {
            items(reminders, key = { it.id }) { reminder ->
                val status = ReminderEvaluator.evaluateStatus(reminder, selectedBike.currentKilometer, now)
                val statusText = ReminderEvaluator.formatStatusText(reminder, selectedBike.currentKilometer, now)
                val category = ReminderCategory.fromString(reminder.category)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = AppColors.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (reminder.isCompleted) Icons.Filled.CheckCircle else Icons.Filled.BuildCircle,
                                    contentDescription = null,
                                    tint = if (reminder.isCompleted) AppColors.Success else AppColors.Navy,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(reminder.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        category.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            ReminderStatusBadge(status = status, text = statusText)
                        }

                        val targetParts = listOfNotNull(
                            reminder.targetKilometer?.let { Formatters.km(it) },
                            reminder.targetDateMillis?.let { Formatters.date(it) }
                        )
                        if (targetParts.isNotEmpty()) {
                            Text(
                                text = "Target: ${targetParts.joinToString(" or ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (reminder.notes.isNotBlank()) {
                            Text(
                                text = reminder.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = reminder.isCompleted,
                                    onCheckedChange = { onToggleCompleted(reminder, it) }
                                )
                                Text("Mark complete", style = MaterialTheme.typography.bodySmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.NotificationsActive,
                                    contentDescription = "Android Push Alert",
                                    tint = if (reminder.notificationsEnabled) AppColors.BurntOrange else AppColors.Outline,
                                    modifier = Modifier.size(16.dp)
                                )
                                Switch(
                                    checked = reminder.notificationsEnabled,
                                    onCheckedChange = { onToggleNotification(reminder, it) },
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                                IconButton(onClick = { editingReminder = reminder }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Edit Reminder", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteReminder(reminder) }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Delete Reminder",
                                        tint = AppColors.Outline,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog || editingReminder != null) {
        var isSaving by remember { mutableStateOf(false) }
        var saveError by remember { mutableStateOf<String?>(null) }
        ReminderFormDialog(
            bike = selectedBike,
            existing = editingReminder,
            isSaving = isSaving,
            externalError = saveError,
            onClearExternalError = { saveError = null },
            onDismiss = {
                if (!isSaving) {
                    editingReminder = null
                    onDismissAddDialog()
                }
            },
            onSave = { reminder ->
                isSaving = true
                saveError = null
                onSaveReminder(
                    reminder,
                    {
                        isSaving = false
                        editingReminder = null
                        onDismissAddDialog()
                        if (
                            reminder.notificationsEnabled &&
                            !hasNotifPermission &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        ) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    { message ->
                        isSaving = false
                        saveError = message
                    }
                )
            }
        )
    }
}

@Composable
private fun ReminderFormDialog(
    bike: Bike,
    existing: MaintenanceReminder?,
    isSaving: Boolean,
    externalError: String?,
    onClearExternalError: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (MaintenanceReminder) -> Unit
) {
    var category by remember {
        mutableStateOf(
            if (existing != null) ReminderCategory.fromString(existing.category)
            else ReminderCategory.NEXT_GENERAL_SERVICE
        )
    }
    var title by remember { mutableStateOf(existing?.title ?: category.label) }
    var targetDateMillis by remember { mutableStateOf(existing?.targetDateMillis) }
    var targetKmText by remember { mutableStateOf(existing?.targetKilometer?.toString().orEmpty()) }
    var intervalKmText by remember { mutableStateOf(existing?.intervalKilometer?.toString().orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var notificationsEnabled by remember { mutableStateOf(existing?.notificationsEnabled ?: true) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    val displayError = error ?: externalError

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Set Service Reminder" else "Edit Reminder") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Reminder Category", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ReminderCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = {
                                val oldLabel = category.label
                                category = cat
                                if (title.isBlank() || title == oldLabel) title = cat.label
                            },
                            label = { Text(cat.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    label = { Text("Reminder Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = targetKmText,
                    onValueChange = { targetKmText = it.filter(Char::isDigit); error = null },
                    label = { Text("Target Odometer (km) · Now ${bike.currentKilometer}") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = intervalKmText,
                    onValueChange = { intervalKmText = it.filter(Char::isDigit) },
                    label = { Text("Repeat Interval (km, optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(targetDateMillis?.let(Formatters::date) ?: "Pick Target Date")
                    }
                    if (targetDateMillis != null) {
                        TextButton(onClick = { targetDateMillis = null }) { Text("Clear") }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Android Push Alert", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = notificationsEnabled, onCheckedChange = { notificationsEnabled = it })
                }

                if (!displayError.isNullOrBlank()) {
                    Text(
                        text = displayError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    onClearExternalError()
                    val trimmedTitle = title.trim()
                    val parsedTargetKm = targetKmText.toLongOrNull()
                    when {
                        trimmedTitle.isBlank() -> error = "Reminder title is required"
                        targetDateMillis == null && targetKmText.isBlank() ->
                            error = "Provide a target date, target kilometer, or both"
                        targetKmText.isNotBlank() && (parsedTargetKm == null || parsedTargetKm <= 0L) ->
                            error = "Target kilometer must be a positive number"
                        else -> {
                            onSave(
                                (existing ?: MaintenanceReminder(id = "", bikeId = bike.id)).copy(
                                    bikeId = bike.id,
                                    category = category.name,
                                    title = trimmedTitle,
                                    targetDateMillis = targetDateMillis,
                                    targetKilometer = parsedTargetKm,
                                    intervalKilometer = intervalKmText.toLongOrNull(),
                                    notes = notes.trim(),
                                    notificationsEnabled = notificationsEnabled
                                )
                            )
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Navy)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = AppColors.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showDatePicker) {
        AppDatePickerDialog(
            initialMillis = targetDateMillis ?: System.currentTimeMillis(),
            onDateSelected = { targetDateMillis = it; error = null },
            onDismiss = { showDatePicker = false }
        )
    }
}
