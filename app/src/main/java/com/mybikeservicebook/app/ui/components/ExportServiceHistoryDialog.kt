package com.mybikeservicebook.app.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mybikeservicebook.app.data.model.Bike
import com.mybikeservicebook.app.data.model.ServiceRecord
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.domain.ServiceHistoryFilter
import com.mybikeservicebook.app.ui.theme.AppColors
import com.mybikeservicebook.app.util.ExportFormat
import com.mybikeservicebook.app.util.ServiceHistoryExporter

enum class ExportAction {
    SAVE,
    SHARE,
    OPEN
}

@Composable
fun ExportServiceHistoryDialog(
    bike: Bike,
    allRecords: List<ServiceRecord>,
    filteredRecords: List<ServiceRecord>,
    filter: ServiceHistoryFilter,
    initialFormat: ExportFormat = ExportFormat.PDF,
    isExporting: Boolean,
    onDismiss: () -> Unit,
    onSaveToUri: (
        destinationUri: Uri,
        records: List<ServiceRecord>,
        filterLabel: String?,
        format: ExportFormat
    ) -> Unit,
    onShareOrOpen: (
        action: ExportAction,
        records: List<ServiceRecord>,
        filterLabel: String?,
        format: ExportFormat
    ) -> Unit
) {
    val hasActiveFilter = filter.isActive && filteredRecords.size != allRecords.size
    var selectedFormat by remember(initialFormat) { mutableStateOf(initialFormat) }
    var exportFilteredOnly by remember(hasActiveFilter) { mutableStateOf(hasActiveFilter) }

    val targetRecords = if (hasActiveFilter && exportFilteredOnly) filteredRecords else allRecords
    val filterLabel = if (hasActiveFilter && exportFilteredOnly) {
        ServiceHistoryExporter.formatFilterSummary(filter, filteredRecords.size, allRecords.size)
    } else {
        null
    }
    val totalAmount = targetRecords.sumOf { it.totalAmount }

    val createExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.EXCEL.mimeType)
    ) { uri ->
        if (uri != null) {
            onSaveToUri(uri, targetRecords, filterLabel, ExportFormat.EXCEL)
        }
    }

    val createPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.PDF.mimeType)
    ) { uri ->
        if (uri != null) {
            onSaveToUri(uri, targetRecords, filterLabel, ExportFormat.PDF)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        containerColor = AppColors.White,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Export Service History",
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.Navy
                )
                Text(
                    text = listOfNotNull(
                        bike.displayName,
                        bike.registrationNumber.takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Format selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Choose format",
                        style = MaterialTheme.typography.labelLarge,
                        color = AppColors.Navy
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FormatOptionCard(
                            title = "Excel",
                            subtitle = ".xlsx · 2 sheets",
                            icon = Icons.Filled.TableChart,
                            accentColor = Color(0xFF15803D),
                            selected = selectedFormat == ExportFormat.EXCEL,
                            enabled = !isExporting,
                            onClick = { selectedFormat = ExportFormat.EXCEL },
                            modifier = Modifier.weight(1f)
                        )
                        FormatOptionCard(
                            title = "PDF",
                            subtitle = ".pdf · Print-ready",
                            icon = Icons.Filled.PictureAsPdf,
                            accentColor = AppColors.BurntOrange,
                            selected = selectedFormat == ExportFormat.PDF,
                            enabled = !isExporting,
                            onClick = { selectedFormat = ExportFormat.PDF },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Scope selector when a history filter is active
                if (hasActiveFilter) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Records to include",
                            style = MaterialTheme.typography.labelLarge,
                            color = AppColors.Navy
                        )
                        ScopeOptionRow(
                            label = "Filtered records (${filteredRecords.size})",
                            selected = exportFilteredOnly,
                            enabled = !isExporting,
                            onClick = { exportFilteredOnly = true }
                        )
                        ScopeOptionRow(
                            label = "All service records (${allRecords.size})",
                            selected = !exportFilteredOnly,
                            enabled = !isExporting,
                            onClick = { exportFilteredOnly = false }
                        )
                    }
                }

                // Summary strip
                Surface(
                    color = AppColors.SurfaceContainer,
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
                        Text(
                            text = "${targetRecords.size} ${if (targetRecords.size == 1) "record" else "records"}",
                            style = MaterialTheme.typography.labelLarge,
                            color = AppColors.Navy
                        )
                        Text(
                            text = "Total: ${Formatters.currency(totalAmount)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = AppColors.TextSecondary
                        )
                    }
                }

                if (targetRecords.isEmpty()) {
                    Text(
                        text = "No service records available in this selection to export.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (isExporting) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = AppColors.AccentOrange
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Generating ${selectedFormat.shortLabel} file...",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.Navy
                        )
                    }
                }

                // Export action buttons
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val suggestedName = ServiceHistoryExporter.buildFileName(bike, selectedFormat)
                            if (selectedFormat == ExportFormat.EXCEL) {
                                createExcelLauncher.launch(suggestedName)
                            } else {
                                createPdfLauncher.launch(suggestedName)
                            }
                        },
                        enabled = !isExporting && targetRecords.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Navy),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save ${selectedFormat.label}")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onShareOrOpen(ExportAction.SHARE, targetRecords, filterLabel, selectedFormat)
                            },
                            enabled = !isExporting && targetRecords.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share")
                        }
                        OutlinedButton(
                            onClick = {
                                onShareOrOpen(ExportAction.OPEN, targetRecords, filterLabel, selectedFormat)
                            },
                            enabled = !isExporting && targetRecords.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Preview")
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isExporting
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun FormatOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (selected) accentColor.copy(alpha = 0.09f) else AppColors.Surface
    val borderColor = if (selected) accentColor else AppColors.OutlineVariant
    Surface(
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(if (selected) 1.6.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (selected) accentColor else AppColors.Outline,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) AppColors.Navy else AppColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ScopeOptionRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = if (enabled) onClick else null,
            modifier = Modifier.size(32.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = AppColors.TextPrimary
        )
    }
}
