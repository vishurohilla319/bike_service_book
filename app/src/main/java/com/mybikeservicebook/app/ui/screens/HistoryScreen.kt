package com.mybikeservicebook.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mybikeservicebook.app.data.model.Bike
import com.mybikeservicebook.app.data.model.ServiceRecord
import com.mybikeservicebook.app.data.model.ServiceType
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.domain.ServiceHistoryFilter
import com.mybikeservicebook.app.ui.components.AppDatePickerDialog
import com.mybikeservicebook.app.ui.components.ElevatedSectionCard
import com.mybikeservicebook.app.ui.components.EmptyFeatureState
import com.mybikeservicebook.app.ui.components.PillTag
import com.mybikeservicebook.app.ui.components.ServiceTypeBadge
import com.mybikeservicebook.app.ui.theme.AppColors
import com.mybikeservicebook.app.ui.theme.MonoTextStyles
import com.mybikeservicebook.app.util.ExportFormat

@Composable
fun HistoryScreen(
    selectedBike: Bike?,
    records: List<ServiceRecord>,
    filter: ServiceHistoryFilter,
    onUpdateFilter: (ServiceHistoryFilter) -> Unit,
    onOpenRecord: (String) -> Unit,
    onDeleteRecord: (ServiceRecord) -> Unit,
    onAddRecord: () -> Unit,
    onExportClick: (ExportFormat) -> Unit
) {
    var showFilters by remember { mutableStateOf(false) }
    var recordToDelete by remember { mutableStateOf<ServiceRecord?>(null) }
    var showFromDatePicker by remember { mutableStateOf(false) }
    var showToDatePicker by remember { mutableStateOf(false) }

    if (selectedBike == null) {
        EmptyFeatureState(
            title = "No bike selected",
            message = "Add or select a bike on the Dashboard to browse its service history.",
            modifier = Modifier.padding(16.dp)
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = filter.query,
                onValueChange = { onUpdateFilter(filter.copy(query = it)) },
                placeholder = { Text("Search center, parts, or repair...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    Row {
                        if (filter.query.isNotBlank()) {
                            IconButton(onClick = { onUpdateFilter(filter.copy(query = "")) }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                        IconButton(onClick = { showFilters = !showFilters }) {
                            Icon(
                                Icons.Filled.FilterList,
                                contentDescription = "Filters",
                                tint = if (filter.isActive) AppColors.BurntOrange else AppColors.Navy
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ServiceType.entries.forEach { type ->
                    val isSelected = filter.serviceType == type.name
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            onUpdateFilter(filter.copy(serviceType = if (isSelected) null else type.name))
                        },
                        label = { Text(type.label) }
                    )
                }
            }
        }

        if (showFilters) {
            item {
                ElevatedSectionCard(
                    title = "Filter by Date, Odometer & Service Center",
                    trailing = {
                        if (filter.isActive) {
                            TextButton(onClick = { onUpdateFilter(ServiceHistoryFilter()) }) {
                                Text("Clear All")
                            }
                        }
                    }
                ) {
                    OutlinedTextField(
                        value = filter.serviceCenterQuery,
                        onValueChange = { onUpdateFilter(filter.copy(serviceCenterQuery = it)) },
                        label = { Text("Service Center Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { showFromDatePicker = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(filter.fromDateMillis?.let(Formatters::date) ?: "From Date")
                        }
                        OutlinedButton(
                            onClick = { showToDatePicker = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(filter.toDateMillis?.let(Formatters::date) ?: "To Date")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = filter.minKm?.toString().orEmpty(),
                            onValueChange = { text ->
                                onUpdateFilter(filter.copy(minKm = text.filter(Char::isDigit).toLongOrNull()))
                            },
                            label = { Text("Min Km") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = filter.maxKm?.toString().orEmpty(),
                            onValueChange = { text ->
                                onUpdateFilter(filter.copy(maxKm = text.filter(Char::isDigit).toLongOrNull()))
                            },
                            label = { Text("Max Km") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (records.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${records.size} ${if (records.size == 1) "record" else "records"}${if (filter.isActive) " (filtered)" else ""}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportChipButton(
                            label = "Excel",
                            icon = Icons.Filled.TableChart,
                            accentColor = AppColors.Success,
                            onClick = { onExportClick(ExportFormat.EXCEL) }
                        )
                        ExportChipButton(
                            label = "PDF",
                            icon = Icons.Filled.PictureAsPdf,
                            accentColor = AppColors.BurntOrange,
                            onClick = { onExportClick(ExportFormat.PDF) }
                        )
                    }
                }
            }
        }

        if (records.isEmpty()) {
            item {
                EmptyFeatureState(
                    title = if (filter.isActive) "No matching service records" else "No service records yet",
                    message = if (filter.isActive) {
                        "Try adjusting your search or filter criteria."
                    } else {
                        "Record your first maintenance visit for ${selectedBike.shortName}."
                    },
                    actionLabel = if (filter.isActive) "Clear Filters" else "Add Service Record",
                    onAction = {
                        if (filter.isActive) onUpdateFilter(ServiceHistoryFilter()) else onAddRecord()
                    }
                )
            }
        } else {
            items(records, key = { it.id }) { record ->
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
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ServiceTypeBadge(record.serviceType)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = Formatters.currency(record.totalAmount),
                                    style = MonoTextStyles.Medium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.Navy
                                )
                                IconButton(
                                    onClick = { recordToDelete = record },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Delete record",
                                        tint = AppColors.Outline,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = record.serviceCenterName.ifBlank { "Service Visit" },
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (record.repairDescription.isNotBlank()) {
                            Text(
                                text = record.repairDescription,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PillTag(Formatters.date(record.serviceDateMillis))
                            PillTag(Formatters.km(record.kilometerReading))
                            PillTag("Parts: ${Formatters.currency(record.partsCost)}")
                        }

                        Text(
                            text = if (record.billAttachments.isEmpty()) {
                                "No bills attached"
                            } else {
                                "${record.billAttachments.size} ${if (record.billAttachments.size == 1) "Bill" else "Bills"} attached"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (record.billAttachments.isEmpty()) AppColors.Outline else AppColors.Success
                        )
                    }
                }
            }
        }
    }

    if (showFromDatePicker) {
        AppDatePickerDialog(
            initialMillis = filter.fromDateMillis ?: System.currentTimeMillis(),
            onDateSelected = { onUpdateFilter(filter.copy(fromDateMillis = it)) },
            onDismiss = { showFromDatePicker = false }
        )
    }

    if (showToDatePicker) {
        AppDatePickerDialog(
            initialMillis = filter.toDateMillis ?: System.currentTimeMillis(),
            onDateSelected = { onUpdateFilter(filter.copy(toDateMillis = it)) },
            onDismiss = { showToDatePicker = false }
        )
    }

    recordToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { recordToDelete = null },
            title = { Text("Delete Service Record?") },
            text = {
                Text("Remove the ${Formatters.date(target.serviceDateMillis)} record from ${target.serviceCenterName.ifBlank { "service history" }}? Attached bills for this record will also be removed.")
            },
            confirmButton = {
                TextButton(onClick = {
                    val toDelete = target
                    recordToDelete = null
                    onDeleteRecord(toDelete)
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { recordToDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ExportChipButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = accentColor.copy(alpha = 0.10f),
        border = androidx.compose.foundation.BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = "Export $label",
                tint = accentColor,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.Navy
            )
        }
    }
}
