package com.mybikeservicebook.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mybikeservicebook.app.data.model.Bike
import com.mybikeservicebook.app.domain.ExpenseSummary
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.ui.components.ElevatedSectionCard
import com.mybikeservicebook.app.ui.components.EmptyFeatureState
import com.mybikeservicebook.app.ui.theme.AppColors
import com.mybikeservicebook.app.ui.theme.MonoTextStyles
import com.mybikeservicebook.app.util.ExportFormat
import kotlin.math.roundToInt

@Composable
fun ReportsScreen(
    selectedBike: Bike?,
    summary: ExpenseSummary,
    reportYear: Int,
    onYearChange: (Int) -> Unit,
    onExportClick: (ExportFormat) -> Unit
) {
    if (selectedBike == null) {
        EmptyFeatureState(
            title = "No bike selected",
            message = "Add or select a bike on the Dashboard to inspect maintenance expense reports.",
            modifier = Modifier.padding(16.dp)
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Total Expenses Hero Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = AppColors.Navy),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Total Service Expenses",
                        style = MaterialTheme.typography.labelLarge,
                        color = AppColors.White.copy(alpha = 0.78f)
                    )
                    Text(
                        text = Formatters.currency(summary.totalExpenses),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFamily = MonoTextStyles.Large.fontFamily
                        ),
                        color = AppColors.White
                    )
                    val visitWord = if (summary.serviceCount == 1) "visit" else "visits"
                    Text(
                        text = "${summary.serviceCount} service $visitWord · ${Formatters.currency(summary.averageCostPerVisit)} avg per visit",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.White.copy(alpha = 0.78f)
                    )
                }
            }
        }

        // Key metrics row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ElevatedSectionCard(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$reportYear YTD",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = Formatters.currency(summary.yearlyTotal),
                        style = MonoTextStyles.Large,
                        color = AppColors.Navy
                    )
                }
                ElevatedSectionCard(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Monthly Avg",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = Formatters.currency(summary.monthlyAverage),
                        style = MonoTextStyles.Large,
                        color = AppColors.BurntOrange
                    )
                }
            }
        }

        // Monthly Bar Chart Card
        item {
            ElevatedSectionCard(
                title = "Monthly Expenses ($reportYear)",
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onYearChange(reportYear - 1) }) {
                            Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous year")
                        }
                        Text(reportYear.toString(), style = MonoTextStyles.Medium)
                        IconButton(onClick = { onYearChange(reportYear + 1) }) {
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Next year")
                        }
                    }
                }
            ) {
                val maxAmount = summary.monthlyTotals.maxOfOrNull { it.amount }?.coerceAtLeast(1.0) ?: 1.0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    summary.monthlyTotals.forEach { point ->
                        val ratio = (point.amount / maxAmount).toFloat().coerceIn(0f, 1f)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            if (point.amount > 0.0) {
                                Text(
                                    text = "${(point.amount / 1000.0).takeIf { it >= 1 }?.let { String.format("%.1fk", it) } ?: point.amount.roundToInt().toString()}",
                                    style = MonoTextStyles.Small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.75f)
                                    .height((ratio * 116f).dp.coerceAtLeast(if (point.amount > 0) 6.dp else 2.dp))
                                    .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                    .background(if (point.amount > 0) AppColors.AccentOrange else AppColors.SurfaceHigh)
                            )
                            Text(
                                text = point.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Cost Breakdown Split
        item {
            ElevatedSectionCard(title = "Cost Breakdown Split") {
                val total = summary.totalExpenses
                val partsPct = if (total > 0) (summary.totalPartsCost / total * 100).roundToInt() else 0
                val labourPct = if (total > 0) (summary.totalLabourCost / total * 100).roundToInt() else 0
                val otherPct = if (total > 0) (summary.totalOtherCost / total * 100).roundToInt() else 0

                if (total <= 0.0) {
                    Text(
                        "Add service records to see your spare parts vs labour breakdown.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(AppColors.SurfaceHigh)
                    ) {
                        if (summary.totalPartsCost > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(summary.totalPartsCost.toFloat())
                                    .fillMaxHeight()
                                    .background(AppColors.Navy)
                            )
                        }
                        if (summary.totalLabourCost > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(summary.totalLabourCost.toFloat())
                                    .fillMaxHeight()
                                    .background(AppColors.AccentOrange)
                            )
                        }
                        if (summary.totalOtherCost > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(summary.totalOtherCost.toFloat())
                                    .fillMaxHeight()
                                    .background(AppColors.Tertiary)
                            )
                        }
                    }

                    BreakdownRow(AppColors.Navy, "Spare Parts: $partsPct% (${Formatters.currency(summary.totalPartsCost)})")
                    BreakdownRow(AppColors.AccentOrange, "Labour: $labourPct% (${Formatters.currency(summary.totalLabourCost)})")
                    if (summary.totalOtherCost > 0.0) {
                        BreakdownRow(
                            AppColors.Tertiary,
                            "Other / Consumables: $otherPct% (${Formatters.currency(summary.totalOtherCost)})"
                        )
                    }
                }
            }
        }

        // Export Service History card
        item {
            ElevatedSectionCard(
                title = "Export Service History",
                subtitle = "Download or share all maintenance records for ${selectedBike.shortName}"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportClick(ExportFormat.EXCEL) },
                        enabled = summary.serviceCount > 0,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            Icons.Filled.TableChart,
                            contentDescription = null,
                            tint = if (summary.serviceCount > 0) AppColors.Success else AppColors.Outline,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Excel")
                    }
                    Button(
                        onClick = { onExportClick(ExportFormat.PDF) },
                        enabled = summary.serviceCount > 0,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Navy),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            Icons.Filled.PictureAsPdf,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("PDF")
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakdownRow(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .height(10.dp)
                .fillMaxWidth(0.04f)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
        Text(text = label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}
