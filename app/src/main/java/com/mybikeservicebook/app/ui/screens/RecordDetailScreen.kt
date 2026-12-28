package com.mybikeservicebook.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mybikeservicebook.app.data.model.BillAttachment
import com.mybikeservicebook.app.data.model.ServiceRecord
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.ui.components.ElevatedSectionCard
import com.mybikeservicebook.app.ui.components.EmptyFeatureState
import com.mybikeservicebook.app.ui.components.LocalPhotoImage
import com.mybikeservicebook.app.ui.components.PillTag
import com.mybikeservicebook.app.ui.components.ServiceTypeBadge
import com.mybikeservicebook.app.ui.theme.AppColors
import com.mybikeservicebook.app.ui.theme.MonoTextStyles

@Composable
fun RecordDetailScreen(
    record: ServiceRecord?,
    onOpenBill: (BillAttachment) -> Unit
) {

    if (record == null) {
        EmptyFeatureState(
            title = "Service record not found.",
            message = "It may have been deleted.",
            modifier = Modifier.padding(16.dp)
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero summary
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = AppColors.Navy)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ServiceTypeBadge(record.serviceType)
                        Text(
                            text = Formatters.currency(record.totalAmount),
                            style = MonoTextStyles.Large,
                            color = AppColors.White
                        )
                    }
                    Text(
                        text = record.serviceCenterName.ifBlank { "Service Visit" },
                        style = MaterialTheme.typography.titleLarge,
                        color = AppColors.White
                    )
                    if (record.serviceCenterAddress.isNotBlank()) {
                        Text(
                            text = record.serviceCenterAddress,
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.White.copy(alpha = 0.78f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillTag(
                            text = Formatters.date(record.serviceDateMillis),
                            backgroundColor = AppColors.White.copy(alpha = 0.14f),
                            contentColor = AppColors.White
                        )
                        PillTag(
                            text = Formatters.km(record.kilometerReading),
                            backgroundColor = AppColors.White.copy(alpha = 0.14f),
                            contentColor = AppColors.White
                        )
                    }
                }
            }
        }

        // Repairs & Engine Oil
        item {
            ElevatedSectionCard(title = "Repairs & Engine Oil") {
                if (record.engineOilBrand.isNotBlank() || record.engineOilGrade.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Engine Oil", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            listOf(record.engineOilBrand, record.engineOilGrade)
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (record.repairDescription.isNotBlank()) {
                    Text(record.repairDescription, style = MaterialTheme.typography.bodyMedium)
                }
                if (record.notes.isNotBlank()) {
                    HorizontalDivider(color = AppColors.SurfaceContainer)
                    Text(
                        "Notes: ${record.notes}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (record.engineOilBrand.isBlank() &&
                    record.engineOilGrade.isBlank() &&
                    record.repairDescription.isBlank() &&
                    record.notes.isBlank()
                ) {
                    Text(
                        "No repair notes recorded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Spare parts
        if (record.spareParts.isNotEmpty()) {
            item {
                ElevatedSectionCard(
                    title = "Spare Parts Replaced",
                    subtitle = "${record.spareParts.size} ${if (record.spareParts.size == 1) "item" else "items"}"
                ) {
                    record.spareParts.forEach { part ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(part.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "${part.quantity} × ${Formatters.currency(part.unitPrice)}",
                                    style = MonoTextStyles.Small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                Formatters.currency(part.lineTotal),
                                style = MonoTextStyles.Medium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Cost Breakdown
        item {
            ElevatedSectionCard(title = "Cost Breakdown") {
                AmountRow("Spare Parts", record.partsCost)
                AmountRow("Labour Charges", record.labourCharges)
                AmountRow("Other Charges", record.otherCharges)
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Total Bill Amount", style = MaterialTheme.typography.titleSmall)
                    Text(
                        Formatters.currency(record.totalAmount),
                        style = MonoTextStyles.Large,
                        color = AppColors.Navy
                    )
                }
            }
        }

        // Bills
        item {
            ElevatedSectionCard(
                title = "Bills",
                subtitle = if (record.billAttachments.isEmpty()) "No bills attached"
                else "${record.billAttachments.size} ${if (record.billAttachments.size == 1) "Bill" else "Bills"}"
            ) {
                if (record.billAttachments.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        record.billAttachments.forEach { bill ->
                            if (bill.isPdf) {
                                Surface(
                                    color = AppColors.SecondaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .size(112.dp)
                                        .clickable { onOpenBill(bill) }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            Icons.Filled.PictureAsPdf,
                                            contentDescription = bill.fileName,
                                            tint = AppColors.BurntOrange,
                                            modifier = Modifier.size(34.dp)
                                        )
                                        val sizeLabel = Formatters.fileSize(bill.sizeBytes)
                                        Text(
                                            text = if (sizeLabel.isNotBlank()) "PDF · $sizeLabel" else "PDF",
                                            style = MonoTextStyles.Small,
                                            color = AppColors.OnSecondaryContainer
                                        )
                                        Text(
                                            text = bill.fileName,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .width(112.dp)
                                        .clickable { onOpenBill(bill) },
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    LocalPhotoImage(
                                        pathOrUrl = bill.downloadUrl.ifBlank { bill.storagePath },
                                        contentDescription = bill.fileName,
                                        modifier = Modifier
                                            .size(112.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Text(
                                        text = bill.fileName,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AmountRow(label: String, amount: Double) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Formatters.currency(amount), style = MonoTextStyles.Medium)
    }
}
