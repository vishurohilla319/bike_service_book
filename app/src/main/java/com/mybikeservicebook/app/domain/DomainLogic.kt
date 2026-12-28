package com.mybikeservicebook.app.domain

import com.mybikeservicebook.app.data.model.MaintenanceReminder
import com.mybikeservicebook.app.data.model.ReminderDueStatus
import com.mybikeservicebook.app.data.model.ServiceRecord
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

data class CostBreakdown(
    val partsCost: Double,
    val labourCharges: Double,
    val otherCharges: Double,
    val totalAmount: Double
)

data class MonthlyExpensePoint(
    val monthIndex: Int,
    val label: String,
    val amount: Double
)

data class ExpenseSummary(
    val totalExpenses: Double,
    val serviceCount: Int,
    val averageCostPerVisit: Double,
    val monthlyAverage: Double,
    val yearlyTotal: Double,
    val totalPartsCost: Double,
    val totalLabourCost: Double,
    val totalOtherCost: Double,
    val monthlyTotals: List<MonthlyExpensePoint>
)

data class ServiceHistoryFilter(
    val query: String = "",
    val serviceType: String? = null,
    val serviceCenterQuery: String = "",
    val fromDateMillis: Long? = null,
    val toDateMillis: Long? = null,
    val minKm: Long? = null,
    val maxKm: Long? = null
) {
    val isActive: Boolean
        get() = query.isNotBlank() ||
            !serviceType.isNullOrBlank() ||
            serviceCenterQuery.isNotBlank() ||
            fromDateMillis != null ||
            toDateMillis != null ||
            minKm != null ||
            maxKm != null
}

object Formatters {
    private val indianLocale = Locale("en", "IN")

    fun currency(amount: Double): String {
        val formatter = NumberFormat.getNumberInstance(indianLocale).apply {
            maximumFractionDigits = 0
            minimumFractionDigits = 0
        }
        return "₹${formatter.format(amount.roundToLong())}"
    }

    fun date(millis: Long): String {
        return SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date(millis))
    }

    fun number(value: Long): String {
        return NumberFormat.getNumberInstance(indianLocale).format(value)
    }

    fun km(value: Long): String = "${number(value)} km"

    fun fileSize(bytes: Long): String {
        return when {
            bytes <= 0L -> ""
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
            else -> String.format(Locale.ENGLISH, "%.1f MB", bytes / (1024.0 * 1024.0))
        }
    }
}

object Validators {
    private val emailRegex = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun isValidEmail(email: String): Boolean = emailRegex.matches(email.trim())
}

object ReminderEvaluator {
    private const val DUE_SOON_KM_THRESHOLD = 600L
    private const val DUE_SOON_DAYS_THRESHOLD = 14L

    fun evaluateStatus(
        reminder: MaintenanceReminder,
        currentKm: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): ReminderDueStatus {
        if (reminder.isCompleted) return ReminderDueStatus.COMPLETED

        reminder.targetKilometer?.let { targetKm ->
            val diffKm = targetKm - currentKm
            if (diffKm <= 0L) return ReminderDueStatus.OVERDUE
            if (diffKm <= DUE_SOON_KM_THRESHOLD) return ReminderDueStatus.DUE_SOON
        }

        reminder.targetDateMillis?.let { targetDate ->
            val diffDays = TimeUnit.MILLISECONDS.toDays(targetDate - nowMillis)
            if (targetDate <= nowMillis) return ReminderDueStatus.OVERDUE
            if (diffDays <= DUE_SOON_DAYS_THRESHOLD) return ReminderDueStatus.DUE_SOON
        }

        return ReminderDueStatus.SCHEDULED
    }

    fun formatStatusText(
        reminder: MaintenanceReminder,
        currentKm: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        if (reminder.isCompleted) return "Completed"

        val messages = mutableListOf<String>()
        reminder.targetKilometer?.let { targetKm ->
            val diffKm = targetKm - currentKm
            when {
                diffKm < 0L -> messages += "Overdue ${Formatters.number(-diffKm)} km"
                diffKm == 0L -> messages += "Due Now"
                else -> messages += "Due in ${Formatters.number(diffKm)} km"
            }
        }

        reminder.targetDateMillis?.let { targetDate ->
            val diffMillis = targetDate - nowMillis
            val diffDays = TimeUnit.MILLISECONDS.toDays(diffMillis)
            when {
                diffMillis < 0L -> {
                    val overdueDays = TimeUnit.MILLISECONDS.toDays(-diffMillis).coerceAtLeast(1L)
                    messages += "Overdue $overdueDays ${if (overdueDays == 1L) "day" else "days"}"
                }
                diffDays == 0L -> messages += "Due Today"
                else -> messages += "In $diffDays ${if (diffDays == 1L) "day" else "days"}"
            }
        }

        return messages.joinToString(" · ").ifBlank { "Scheduled" }
    }
}

object AnalyticsCalculator {
    private val monthLabels = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    fun computeCostBreakdown(
        partsCost: Double,
        labourCharges: Double,
        otherCharges: Double
    ): CostBreakdown {
        val parts = partsCost.coerceAtLeast(0.0)
        val labour = labourCharges.coerceAtLeast(0.0)
        val other = otherCharges.coerceAtLeast(0.0)
        return CostBreakdown(
            partsCost = parts,
            labourCharges = labour,
            otherCharges = other,
            totalAmount = parts + labour + other
        )
    }

    fun filterRecords(
        records: List<ServiceRecord>,
        filter: ServiceHistoryFilter
    ): List<ServiceRecord> {
        val q = filter.query.trim().lowercase(Locale.ENGLISH)
        val centerQ = filter.serviceCenterQuery.trim().lowercase(Locale.ENGLISH)

        return records.filter { record ->
            val matchesQuery = q.isEmpty() ||
                record.serviceCenterName.lowercase(Locale.ENGLISH).contains(q) ||
                record.repairDescription.lowercase(Locale.ENGLISH).contains(q) ||
                record.engineOilBrand.lowercase(Locale.ENGLISH).contains(q) ||
                record.engineOilGrade.lowercase(Locale.ENGLISH).contains(q) ||
                record.notes.lowercase(Locale.ENGLISH).contains(q) ||
                record.spareParts.any { it.name.lowercase(Locale.ENGLISH).contains(q) }

            val matchesType = filter.serviceType.isNullOrBlank() ||
                record.serviceType.equals(filter.serviceType, ignoreCase = true)

            val matchesCenter = centerQ.isEmpty() ||
                record.serviceCenterName.lowercase(Locale.ENGLISH).contains(centerQ) ||
                record.serviceCenterAddress.lowercase(Locale.ENGLISH).contains(centerQ)

            val matchesFrom = filter.fromDateMillis == null ||
                record.serviceDateMillis >= startOfDayMillis(filter.fromDateMillis)

            val matchesTo = filter.toDateMillis == null ||
                record.serviceDateMillis <= endOfDayMillis(filter.toDateMillis)

            val matchesMinKm = filter.minKm == null || record.kilometerReading >= filter.minKm
            val matchesMaxKm = filter.maxKm == null || record.kilometerReading <= filter.maxKm

            matchesQuery && matchesType && matchesCenter &&
                matchesFrom && matchesTo && matchesMinKm && matchesMaxKm
        }.sortedWith(
            compareByDescending<ServiceRecord> { it.serviceDateMillis }
                .thenByDescending { it.kilometerReading }
        )
    }

    fun computeExpenseSummary(
        records: List<ServiceRecord>,
        reportYear: Int
    ): ExpenseSummary {
        val totalExpenses = records.sumOf { it.totalAmount }
        val serviceCount = records.size
        val averagePerVisit = if (serviceCount > 0) totalExpenses / serviceCount else 0.0
        val totalPartsCost = records.sumOf { it.partsCost }
        val totalLabourCost = records.sumOf { it.labourCharges }
        val totalOtherCost = records.sumOf { it.otherCharges }

        val monthlyBuckets = DoubleArray(12)
        val cal = Calendar.getInstance()
        var yearlyTotal = 0.0
        records.forEach { record ->
            cal.timeInMillis = record.serviceDateMillis
            if (cal.get(Calendar.YEAR) == reportYear) {
                val month = cal.get(Calendar.MONTH)
                monthlyBuckets[month] += record.totalAmount
                yearlyTotal += record.totalAmount
            }
        }

        val activeYearMonths = Calendar.getInstance().let { now ->
            if (reportYear == now.get(Calendar.YEAR)) {
                (now.get(Calendar.MONTH) + 1).coerceAtLeast(1)
            } else {
                12
            }
        }
        val monthlyAverage = if (yearlyTotal > 0.0) yearlyTotal / activeYearMonths else 0.0

        val monthlyPoints = monthLabels.mapIndexed { index, label ->
            MonthlyExpensePoint(
                monthIndex = index,
                label = label,
                amount = monthlyBuckets[index]
            )
        }

        return ExpenseSummary(
            totalExpenses = totalExpenses,
            serviceCount = serviceCount,
            averageCostPerVisit = averagePerVisit,
            monthlyAverage = monthlyAverage,
            yearlyTotal = yearlyTotal,
            totalPartsCost = totalPartsCost,
            totalLabourCost = totalLabourCost,
            totalOtherCost = totalOtherCost,
            monthlyTotals = monthlyPoints
        )
    }

    private fun startOfDayMillis(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun endOfDayMillis(millis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }
}
