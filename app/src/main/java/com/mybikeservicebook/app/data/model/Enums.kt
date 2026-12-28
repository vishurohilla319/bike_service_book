package com.mybikeservicebook.app.data.model

enum class ServiceType(val label: String) {
    PERIODIC("Periodic Service"),
    GENERAL_REPAIR("General Repair"),
    OIL_CHANGE("Oil Change"),
    BREAKDOWN("Breakdown");

    companion object {
        fun fromString(value: String?): ServiceType {
            if (value.isNullOrBlank()) return PERIODIC
            return entries.firstOrNull {
                it.name.equals(value, ignoreCase = true) ||
                    it.label.equals(value, ignoreCase = true)
            } ?: PERIODIC
        }
    }
}

enum class ReminderCategory(val label: String) {
    NEXT_GENERAL_SERVICE("Next General Service"),
    ENGINE_OIL_CHANGE("Engine Oil Change"),
    BRAKE_INSPECTION("Brake Inspection"),
    AIR_FILTER_REPLACEMENT("Air Filter Replacement"),
    CHAIN_MAINTENANCE("Chain Maintenance"),
    BATTERY_CHECK("Battery Check"),
    CUSTOM_MAINTENANCE("Custom Maintenance");

    companion object {
        fun fromString(value: String?): ReminderCategory {
            if (value.isNullOrBlank()) return NEXT_GENERAL_SERVICE
            return entries.firstOrNull {
                it.name.equals(value, ignoreCase = true) ||
                    it.label.equals(value, ignoreCase = true)
            } ?: NEXT_GENERAL_SERVICE
        }
    }
}

enum class ReminderDueStatus {
    OVERDUE,
    DUE_SOON,
    SCHEDULED,
    COMPLETED
}
