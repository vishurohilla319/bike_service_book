package com.mybikeservicebook.app.data.model

import java.util.UUID

data class UserProfile(
    val uid: String = "",
    val displayName: String = "",
    val email: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class Bike(
    val id: String = UUID.randomUUID().toString(),
    val userId: String = "",
    val brand: String = "",
    val model: String = "",
    val registrationNumber: String = "",
    val purchaseDateMillis: Long = System.currentTimeMillis(),
    val purchaseYear: Int = 2024,
    val currentKilometer: Long = 0L,
    val engineNumber: String = "",
    val chassisNumber: String = "",
    val photoUrl: String = "",
    val photoFileId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val displayName: String
        get() = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Unnamed Bike" }

    val shortName: String
        get() = model.ifBlank { brand.ifBlank { "Bike" } }
}

data class SparePart(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val quantity: Int = 1,
    val unitPrice: Double = 0.0
) {
    val lineTotal: Double
        get() = quantity.coerceAtLeast(0) * unitPrice.coerceAtLeast(0.0)
}

data class BillAttachment(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String = "",
    val downloadUrl: String = "",
    val storagePath: String = "",
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L,
    val uploadedAt: Long = System.currentTimeMillis()
) {
    val isPdf: Boolean
        get() = mimeType.equals("application/pdf", ignoreCase = true) ||
            fileName.endsWith(".pdf", ignoreCase = true)
}

data class PendingBillUpload(
    val uri: android.net.Uri,
    val fileName: String,
    val mimeType: String = "image/jpeg"
)

data class ServiceRecord(
    val id: String = UUID.randomUUID().toString(),
    val userId: String = "",
    val bikeId: String = "",
    val serviceDateMillis: Long = System.currentTimeMillis(),
    val kilometerReading: Long = 0L,
    val serviceCenterName: String = "",
    val serviceCenterAddress: String = "",
    val serviceType: String = ServiceType.PERIODIC.name,
    val repairDescription: String = "",
    val engineOilBrand: String = "",
    val engineOilGrade: String = "",
    val spareParts: List<SparePart> = emptyList(),
    val partsCost: Double = 0.0,
    val labourCharges: Double = 0.0,
    val otherCharges: Double = 0.0,
    val totalAmount: Double = 0.0,
    val notes: String = "",
    val billAttachments: List<BillAttachment> = emptyList(),
    val billAttachmentUrls: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class MaintenanceReminder(
    val id: String = UUID.randomUUID().toString(),
    val userId: String = "",
    val bikeId: String = "",
    val category: String = ReminderCategory.NEXT_GENERAL_SERVICE.name,
    val title: String = "",
    val targetDateMillis: Long? = null,
    val targetKilometer: Long? = null,
    val intervalKilometer: Long? = null,
    val notes: String = "",
    val notificationsEnabled: Boolean = true,
    val isCompleted: Boolean = false,
    val lastNotifiedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
