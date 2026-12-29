package com.mybikeservicebook.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import com.mybikeservicebook.app.data.local.SessionManager
import com.mybikeservicebook.app.data.model.Bike
import com.mybikeservicebook.app.data.model.BillAttachment
import com.mybikeservicebook.app.data.model.MaintenanceReminder
import com.mybikeservicebook.app.data.model.PendingBillUpload
import com.mybikeservicebook.app.data.model.ServiceRecord
import com.mybikeservicebook.app.data.model.SparePart
import com.mybikeservicebook.app.data.model.UserProfile
import com.mybikeservicebook.app.data.remote.NEON_FILE_SCHEME
import com.mybikeservicebook.app.data.remote.NeonDatabaseClient
import com.mybikeservicebook.app.data.remote.getBooleanOrDefault
import com.mybikeservicebook.app.data.remote.getDoubleOrZero
import com.mybikeservicebook.app.data.remote.getInt
import com.mybikeservicebook.app.data.remote.getLongOrNull
import com.mybikeservicebook.app.data.remote.getLongOrZero
import com.mybikeservicebook.app.data.remote.getStringOrEmpty
import com.mybikeservicebook.app.data.remote.getStringOrNull
import com.mybikeservicebook.app.domain.Validators
import com.mybikeservicebook.app.util.MediaStorageHelper
import com.mybikeservicebook.app.util.PasswordHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

class AuthRepository {

    suspend fun testConnection(): Result<Boolean> = runCatching {
        NeonDatabaseClient.testConnection()
    }

    suspend fun signIn(email: String, password: String): Result<UserProfile> = runCatching {
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        require(Validators.isValidEmail(cleanEmail)) { "Enter a valid email address" }
        require(password.isNotBlank()) { "Password is required" }

        val rows = NeonDatabaseClient.query(
            sql = """
                SELECT id, display_name, email, password_hash, created_at, updated_at
                FROM users
                WHERE email = $1
                LIMIT 1
            """.trimIndent(),
            params = listOf(cleanEmail)
        )
        val row = rows.firstOrNull()
            ?: throw IllegalArgumentException("No account found for $cleanEmail")
        val storedHash = row.getStringOrEmpty("password_hash")
        require(PasswordHasher.verify(password, storedHash)) { "Incorrect password" }

        val profile = UserProfile(
            uid = row.getStringOrEmpty("id"),
            displayName = row.getStringOrEmpty("display_name"),
            email = row.getStringOrEmpty("email"),
            createdAt = row.getLongOrZero("created_at"),
            updatedAt = row.getLongOrZero("updated_at")
        )
        SessionManager.saveSession(profile)
        profile
    }

    suspend fun register(displayName: String, email: String, password: String): Result<UserProfile> = runCatching {
        val cleanName = displayName.trim()
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        require(cleanName.length >= 2) { "Enter your name (at least 2 characters)" }
        require(Validators.isValidEmail(cleanEmail)) { "Enter a valid email address" }
        require(password.length >= 6) { "Password must be at least 6 characters" }

        val existing = NeonDatabaseClient.query(
            sql = "SELECT id FROM users WHERE email = $1 LIMIT 1",
            params = listOf(cleanEmail)
        )
        if (existing.isNotEmpty()) {
            throw IllegalArgumentException("An account with this email already exists")
        }

        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        NeonDatabaseClient.execute(
            sql = """
                INSERT INTO users (id, display_name, email, password_hash, created_at, updated_at)
                VALUES ($1, $2, $3, $4, $5, $6)
            """.trimIndent(),
            params = listOf(id, cleanName, cleanEmail, PasswordHasher.hash(password), now, now)
        )
        val profile = UserProfile(
            uid = id,
            displayName = cleanName,
            email = cleanEmail,
            createdAt = now,
            updatedAt = now
        )
        SessionManager.saveSession(profile)
        profile
    }

    suspend fun requestPasswordReset(email: String): Result<String> = runCatching {
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        require(Validators.isValidEmail(cleanEmail)) { "Enter a valid email address" }

        val userRow = NeonDatabaseClient.query(
            sql = "SELECT id FROM users WHERE email = $1 LIMIT 1",
            params = listOf(cleanEmail)
        ).firstOrNull() ?: throw IllegalArgumentException("No account found for $cleanEmail")

        val code = (100000 + SecureRandom().nextInt(900000)).toString()
        val expiresAt = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(15)
        NeonDatabaseClient.execute(
            sql = """
                INSERT INTO password_resets (id, user_id, code_hash, expires_at, used)
                VALUES ($1, $2, $3, $4, FALSE)
            """.trimIndent(),
            params = listOf(
                UUID.randomUUID().toString(),
                userRow.getStringOrEmpty("id"),
                PasswordHasher.hash(code),
                expiresAt
            )
        )
        code
    }

    suspend fun resetPassword(email: String, code: String, newPassword: String): Result<Unit> = runCatching {
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        require(Validators.isValidEmail(cleanEmail)) { "Enter a valid email address" }
        require(code.trim().length == 6) { "Enter the 6-digit verification code" }
        require(newPassword.length >= 6) { "New password must be at least 6 characters" }

        val userRow = NeonDatabaseClient.query(
            sql = "SELECT id FROM users WHERE email = $1 LIMIT 1",
            params = listOf(cleanEmail)
        ).firstOrNull() ?: throw IllegalArgumentException("No account found for $cleanEmail")
        val userId = userRow.getStringOrEmpty("id")

        val resetRow = NeonDatabaseClient.query(
            sql = """
                SELECT id, code_hash, expires_at, used
                FROM password_resets
                WHERE user_id = $1 AND used = FALSE AND expires_at > $2
                ORDER BY expires_at DESC
                LIMIT 1
            """.trimIndent(),
            params = listOf(userId, System.currentTimeMillis())
        ).firstOrNull() ?: throw IllegalArgumentException("No active reset code found. Request a new code.")

        require(PasswordHasher.verify(code.trim(), resetRow.getStringOrEmpty("code_hash"))) {
            "Invalid verification code"
        }

        NeonDatabaseClient.execute(
            sql = "UPDATE users SET password_hash = $1, updated_at = $2 WHERE id = $3",
            params = listOf(PasswordHasher.hash(newPassword), System.currentTimeMillis(), userId)
        )
        NeonDatabaseClient.execute(
            sql = "UPDATE password_resets SET used = TRUE WHERE id = $1",
            params = listOf(resetRow.getStringOrEmpty("id"))
        )
    }

    fun signOut() {
        SessionManager.clearSession()
    }
}

class MediaRepository {
    private val maxBytes = 8 * 1024 * 1024 // 8 MB
    private val maxImageDim = 1600
    private val jpegQuality = 80

    suspend fun uploadUri(
        context: Context,
        userId: String,
        uri: Uri,
        requestedName: String? = null,
        requestedMime: String? = null
    ): BillAttachment = withContext(Dispatchers.IO) {
        val rawName = requestedName?.takeIf { it.isNotBlank() }
            ?: MediaStorageHelper.queryDisplayName(context, uri)
            ?: "file_${System.currentTimeMillis()}"
        val lower = rawName.lowercase(Locale.ROOT)
        val mime = requestedMime?.takeIf { it.isNotBlank() }
            ?: context.contentResolver.getType(uri)
            ?: when {
                lower.endsWith(".pdf") -> "application/pdf"
                lower.endsWith(".png") -> "image/png"
                else -> "image/jpeg"
            }

        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read selected file")
        val (finalBytes, finalMime) = if (mime.startsWith("image/")) {
            compressImageIfNeeded(rawBytes) to "image/jpeg"
        } else {
            rawBytes to mime
        }

        if (finalBytes.size > maxBytes) {
            throw IllegalStateException("File exceeds 8 MB upload limit")
        }

        val fileId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val base64 = Base64.encodeToString(finalBytes, Base64.NO_WRAP)

        NeonDatabaseClient.execute(
            sql = """
                INSERT INTO media_files (id, user_id, file_name, mime_type, size_bytes, data, created_at)
                VALUES ($1, $2, $3, $4, $5, decode($6, 'base64'), $7)
            """.trimIndent(),
            params = listOf(fileId, userId, rawName, finalMime, finalBytes.size.toLong(), base64, now)
        )

        // Cache locally so Coil displays it immediately without re-downloading
        runCatching {
            val cacheDir = File(context.cacheDir, "neon_media").apply { mkdirs() }
            File(cacheDir, fileId).writeBytes(finalBytes)
        }

        BillAttachment(
            id = UUID.randomUUID().toString(),
            fileName = rawName,
            downloadUrl = "$NEON_FILE_SCHEME$fileId",
            storagePath = fileId,
            mimeType = finalMime,
            sizeBytes = finalBytes.size.toLong(),
            uploadedAt = now
        )
    }

    suspend fun downloadToFile(
        context: Context,
        userId: String,
        attachment: BillAttachment
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val fileId = attachment.storagePath
                .ifBlank { attachment.downloadUrl.removePrefix(NEON_FILE_SCHEME) }
                .trim()
            require(fileId.isNotBlank()) { "Missing file identifier for bill" }

            val billsDir = context.getExternalFilesDir("Bills")
                ?: File(context.cacheDir, "bills")
            billsDir.mkdirs()

            val safeName = attachment.fileName.ifBlank { "bill_$fileId" }
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
            val destFile = File(billsDir, "${fileId.take(8)}_$safeName")
            if (destFile.exists() && destFile.length() > 0L) {
                return@runCatching destFile
            }

            val row = NeonDatabaseClient.query(
                sql = """
                    SELECT file_name, encode(data, 'base64') AS data_b64
                    FROM media_files
                    WHERE id = $1 AND user_id = $2
                    LIMIT 1
                """.trimIndent(),
                params = listOf(fileId, userId)
            ).firstOrNull() ?: throw IllegalStateException("Bill file not found in Neon DB")

            val b64 = row.getStringOrEmpty("data_b64").replace("\n", "").replace("\r", "")
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            destFile.writeBytes(bytes)
            destFile
        }
    }

    suspend fun deleteQuietly(userId: String, fileId: String?) {
        if (fileId.isNullOrBlank()) return
        runCatching {
            NeonDatabaseClient.execute(
                sql = "DELETE FROM media_files WHERE id = $1 AND user_id = $2",
                params = listOf(fileId, userId)
            )
        }
    }

    private fun compressImageIfNeeded(rawBytes: ByteArray): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return rawBytes

        var sample = 1
        while (bounds.outWidth / sample > maxImageDim || bounds.outHeight / sample > maxImageDim) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            rawBytes, 0, rawBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return rawBytes

        val orientation = runCatching {
            ExifInterface(rawBytes.inputStream()).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val rotated = if (degrees == 0f) {
            decoded
        } else {
            Bitmap.createBitmap(
                decoded, 0, 0, decoded.width, decoded.height,
                Matrix().apply { postRotate(degrees) }, true
            )
        }

        return try {
            ByteArrayOutputStream().use { out ->
                rotated.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
                out.toByteArray()
            }
        } finally {
            if (rotated !== decoded) decoded.recycle()
            rotated.recycle()
        }
    }
}

class BikeRepository(private val mediaRepository: MediaRepository = MediaRepository()) {

    suspend fun getBikes(userId: String): Result<List<Bike>> = runCatching {
        NeonDatabaseClient.query(
            sql = """
                SELECT * FROM bikes
                WHERE user_id = $1
                ORDER BY created_at ASC
            """.trimIndent(),
            params = listOf(userId)
        ).map { row ->
            val photoId = row.getStringOrNull("photo_file_id")?.takeIf { it.isNotBlank() }.orEmpty()
            Bike(
                id = row.getStringOrEmpty("id"),
                userId = row.getStringOrEmpty("user_id"),
                brand = row.getStringOrEmpty("brand"),
                model = row.getStringOrEmpty("model"),
                registrationNumber = row.getStringOrEmpty("registration_number"),
                purchaseDateMillis = row.getLongOrZero("purchase_date_millis"),
                purchaseYear = row.getInt("purchase_year") ?: 2024,
                currentKilometer = row.getLongOrZero("current_kilometer"),
                engineNumber = row.getStringOrEmpty("engine_number"),
                chassisNumber = row.getStringOrEmpty("chassis_number"),
                photoUrl = if (photoId.isNotBlank()) "$NEON_FILE_SCHEME$photoId" else "",
                photoFileId = photoId,
                createdAt = row.getLongOrZero("created_at"),
                updatedAt = row.getLongOrZero("updated_at")
            )
        }
    }

    suspend fun saveBike(
        context: Context,
        userId: String,
        bike: Bike,
        newPhotoUri: Uri?
    ): Result<Bike> = runCatching {
        val now = System.currentTimeMillis()
        val isNew = bike.id.isBlank()
        val id = if (isNew) UUID.randomUUID().toString() else bike.id
        var photoFileId: String? = bike.photoFileId.takeIf { it.isNotBlank() }

        if (newPhotoUri != null) {
            val uploaded = mediaRepository.uploadUri(
                context = context,
                userId = userId,
                uri = newPhotoUri,
                requestedName = "bike_${id.take(8)}.jpg",
                requestedMime = "image/jpeg"
            )
            photoFileId = uploaded.storagePath
        }

        val brand = bike.brand.trim()
        val model = bike.model.trim()
        val reg = bike.registrationNumber.trim().uppercase(Locale.ROOT)
        val engine = bike.engineNumber.trim().uppercase(Locale.ROOT)
        val chassis = bike.chassisNumber.trim().uppercase(Locale.ROOT)

        if (isNew) {
            NeonDatabaseClient.execute(
                sql = """
                    INSERT INTO bikes (
                        id, user_id, brand, model, registration_number, purchase_date_millis,
                        purchase_year, current_kilometer, engine_number, chassis_number,
                        photo_file_id, created_at, updated_at
                    ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13)
                """.trimIndent(),
                params = listOf(
                    id, userId, brand, model, reg, bike.purchaseDateMillis,
                    bike.purchaseYear, bike.currentKilometer.coerceAtLeast(0L),
                    engine, chassis, photoFileId, now, now
                )
            )
        } else {
            NeonDatabaseClient.execute(
                sql = """
                    UPDATE bikes SET
                        brand = $1, model = $2, registration_number = $3,
                        purchase_date_millis = $4, purchase_year = $5, current_kilometer = $6,
                        engine_number = $7, chassis_number = $8, photo_file_id = $9, updated_at = $10
                    WHERE id = $11 AND user_id = $12
                """.trimIndent(),
                params = listOf(
                    brand, model, reg, bike.purchaseDateMillis,
                    bike.purchaseYear, bike.currentKilometer.coerceAtLeast(0L),
                    engine, chassis, photoFileId, now, id, userId
                )
            )
        }

        bike.copy(
            id = id,
            userId = userId,
            brand = brand,
            model = model,
            registrationNumber = reg,
            engineNumber = engine,
            chassisNumber = chassis,
            photoFileId = photoFileId.orEmpty(),
            photoUrl = photoFileId?.let { "$NEON_FILE_SCHEME$it" }.orEmpty(),
            createdAt = if (isNew) now else bike.createdAt,
            updatedAt = now
        )
    }

    suspend fun updateOdometer(userId: String, bikeId: String, kilometer: Long): Result<Unit> = runCatching {
        NeonDatabaseClient.execute(
            sql = "UPDATE bikes SET current_kilometer = $1, updated_at = $2 WHERE id = $3 AND user_id = $4",
            params = listOf(kilometer.coerceAtLeast(0L), System.currentTimeMillis(), bikeId, userId)
        )
    }

    suspend fun deleteBike(userId: String, bikeId: String): Result<Unit> = runCatching {
        val bikeRow = NeonDatabaseClient.query(
            sql = "SELECT photo_file_id FROM bikes WHERE id = $1 AND user_id = $2 LIMIT 1",
            params = listOf(bikeId, userId)
        ).firstOrNull()
        val billRows = NeonDatabaseClient.query(
            sql = """
                SELECT ba.file_id FROM bill_attachments ba
                INNER JOIN service_records sr ON sr.id = ba.record_id
                WHERE sr.user_id = $1 AND sr.bike_id = $2
            """.trimIndent(),
            params = listOf(userId, bikeId)
        )
        NeonDatabaseClient.execute(
            sql = "DELETE FROM bikes WHERE id = $1 AND user_id = $2",
            params = listOf(bikeId, userId)
        )
        mediaRepository.deleteQuietly(userId, bikeRow?.getStringOrNull("photo_file_id"))
        billRows.forEach { mediaRepository.deleteQuietly(userId, it.getStringOrNull("file_id")) }
    }
}

class ServiceRecordRepository(private val mediaRepository: MediaRepository = MediaRepository()) {

    suspend fun getRecordsForBike(userId: String, bikeId: String): Result<List<ServiceRecord>> = runCatching {
        val recordRows = NeonDatabaseClient.query(
            sql = """
                SELECT * FROM service_records
                WHERE user_id = $1 AND bike_id = $2
                ORDER BY service_date_millis DESC, kilometer_reading DESC
            """.trimIndent(),
            params = listOf(userId, bikeId)
        )
        if (recordRows.isEmpty()) return@runCatching emptyList()

        val partRows = NeonDatabaseClient.query(
            sql = """
                SELECT sp.* FROM spare_parts sp
                INNER JOIN service_records sr ON sr.id = sp.record_id
                WHERE sr.user_id = $1 AND sr.bike_id = $2
            """.trimIndent(),
            params = listOf(userId, bikeId)
        )
        val billRows = NeonDatabaseClient.query(
            sql = """
                SELECT ba.* FROM bill_attachments ba
                INNER JOIN service_records sr ON sr.id = ba.record_id
                WHERE sr.user_id = $1 AND sr.bike_id = $2
            """.trimIndent(),
            params = listOf(userId, bikeId)
        )

        val partsByRecord = partRows.groupBy { it.getStringOrEmpty("record_id") }
        val billsByRecord = billRows.groupBy { it.getStringOrEmpty("record_id") }

        recordRows.map { row ->
            val recId = row.getStringOrEmpty("id")
            val parts = partsByRecord[recId].orEmpty().map { p ->
                SparePart(
                    id = p.getStringOrEmpty("id"),
                    name = p.getStringOrEmpty("name"),
                    quantity = p.getInt("quantity") ?: 1,
                    unitPrice = p.getDoubleOrZero("unit_price")
                )
            }
            val bills = billsByRecord[recId].orEmpty().map { b ->
                val fileId = b.getStringOrEmpty("file_id")
                BillAttachment(
                    id = b.getStringOrEmpty("id"),
                    fileName = b.getStringOrEmpty("file_name"),
                    downloadUrl = if (fileId.isNotBlank()) "$NEON_FILE_SCHEME$fileId" else "",
                    storagePath = fileId,
                    mimeType = b.getStringOrEmpty("mime_type").ifBlank { "image/jpeg" },
                    sizeBytes = b.getLongOrZero("size_bytes"),
                    uploadedAt = b.getLongOrZero("uploaded_at")
                )
            }
            ServiceRecord(
                id = recId,
                userId = row.getStringOrEmpty("user_id"),
                bikeId = row.getStringOrEmpty("bike_id"),
                serviceDateMillis = row.getLongOrZero("service_date_millis"),
                kilometerReading = row.getLongOrZero("kilometer_reading"),
                serviceCenterName = row.getStringOrEmpty("service_center_name"),
                serviceCenterAddress = row.getStringOrEmpty("service_center_address"),
                serviceType = row.getStringOrEmpty("service_type").ifBlank { "PERIODIC" },
                repairDescription = row.getStringOrEmpty("repair_description"),
                engineOilBrand = row.getStringOrEmpty("engine_oil_brand"),
                engineOilGrade = row.getStringOrEmpty("engine_oil_grade"),
                spareParts = parts,
                partsCost = row.getDoubleOrZero("parts_cost"),
                labourCharges = row.getDoubleOrZero("labour_charges"),
                otherCharges = row.getDoubleOrZero("other_charges"),
                totalAmount = row.getDoubleOrZero("total_amount"),
                notes = row.getStringOrEmpty("notes"),
                billAttachments = bills,
                billAttachmentUrls = bills.map { it.downloadUrl },
                createdAt = row.getLongOrZero("created_at"),
                updatedAt = row.getLongOrZero("updated_at")
            )
        }
    }

    suspend fun saveRecord(
        context: Context,
        userId: String,
        record: ServiceRecord,
        pendingUploads: List<PendingBillUpload>,
        removedBills: List<BillAttachment>
    ): Result<ServiceRecord> = runCatching {
        val now = System.currentTimeMillis()
        val isNew = record.id.isBlank()
        val recordId = if (isNew) UUID.randomUUID().toString() else record.id

        val uploadedBills = pendingUploads.map { pending ->
            mediaRepository.uploadUri(
                context = context,
                userId = userId,
                uri = pending.uri,
                requestedName = pending.fileName,
                requestedMime = pending.mimeType
            )
        }

        val removedIds = removedBills.map { it.id }.toSet()
        val finalBills = record.billAttachments.filterNot { it.id in removedIds } + uploadedBills
        val cleanParts = record.spareParts.filter { it.name.isNotBlank() }
        val partsCost = cleanParts.sumOf { it.lineTotal }
        val labour = record.labourCharges.coerceAtLeast(0.0)
        val other = record.otherCharges.coerceAtLeast(0.0)
        val total = partsCost + labour + other

        if (isNew) {
            NeonDatabaseClient.execute(
                sql = """
                    INSERT INTO service_records (
                        id, user_id, bike_id, service_date_millis, kilometer_reading,
                        service_center_name, service_center_address, service_type,
                        repair_description, engine_oil_brand, engine_oil_grade,
                        parts_cost, labour_charges, other_charges, total_amount,
                        notes, created_at, updated_at
                    ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15,$16,$17,$18)
                """.trimIndent(),
                params = listOf(
                    recordId, userId, record.bikeId, record.serviceDateMillis,
                    record.kilometerReading.coerceAtLeast(0L),
                    record.serviceCenterName.trim(), record.serviceCenterAddress.trim(),
                    record.serviceType, record.repairDescription.trim(),
                    record.engineOilBrand.trim(), record.engineOilGrade.trim(),
                    partsCost, labour, other, total, record.notes.trim(), now, now
                )
            )
        } else {
            NeonDatabaseClient.execute(
                sql = """
                    UPDATE service_records SET
                        service_date_millis = $1, kilometer_reading = $2,
                        service_center_name = $3, service_center_address = $4,
                        service_type = $5, repair_description = $6,
                        engine_oil_brand = $7, engine_oil_grade = $8,
                        parts_cost = $9, labour_charges = $10, other_charges = $11,
                        total_amount = $12, notes = $13, updated_at = $14
                    WHERE id = $15 AND user_id = $16
                """.trimIndent(),
                params = listOf(
                    record.serviceDateMillis, record.kilometerReading.coerceAtLeast(0L),
                    record.serviceCenterName.trim(), record.serviceCenterAddress.trim(),
                    record.serviceType, record.repairDescription.trim(),
                    record.engineOilBrand.trim(), record.engineOilGrade.trim(),
                    partsCost, labour, other, total, record.notes.trim(), now,
                    recordId, userId
                )
            )
            NeonDatabaseClient.execute(
                sql = "DELETE FROM spare_parts WHERE record_id = $1 AND user_id = $2",
                params = listOf(recordId, userId)
            )
            NeonDatabaseClient.execute(
                sql = "DELETE FROM bill_attachments WHERE record_id = $1 AND user_id = $2",
                params = listOf(recordId, userId)
            )
        }

        cleanParts.forEach { part ->
            NeonDatabaseClient.execute(
                sql = """
                    INSERT INTO spare_parts (id, record_id, user_id, name, quantity, unit_price)
                    VALUES ($1, $2, $3, $4, $5, $6)
                """.trimIndent(),
                params = listOf(
                    part.id.ifBlank { UUID.randomUUID().toString() },
                    recordId, userId, part.name.trim(),
                    part.quantity.coerceAtLeast(1), part.unitPrice.coerceAtLeast(0.0)
                )
            )
        }

        finalBills.forEach { bill ->
            val fileId = bill.storagePath.ifBlank { bill.downloadUrl.removePrefix(NEON_FILE_SCHEME) }
            NeonDatabaseClient.execute(
                sql = """
                    INSERT INTO bill_attachments (id, record_id, user_id, file_id, file_name, mime_type, size_bytes, uploaded_at)
                    VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
                """.trimIndent(),
                params = listOf(
                    bill.id.ifBlank { UUID.randomUUID().toString() },
                    recordId, userId, fileId, bill.fileName,
                    bill.mimeType.ifBlank { "image/jpeg" }, bill.sizeBytes, bill.uploadedAt
                )
            )
        }

        removedBills.forEach { removed ->
            val fid = removed.storagePath.ifBlank { removed.downloadUrl.removePrefix(NEON_FILE_SCHEME) }
            mediaRepository.deleteQuietly(userId, fid)
        }

        // Advance bike odometer if needed
        NeonDatabaseClient.execute(
            sql = """
                UPDATE bikes
                SET current_kilometer = GREATEST(current_kilometer, $1), updated_at = $2
                WHERE id = $3 AND user_id = $4
            """.trimIndent(),
            params = listOf(record.kilometerReading.coerceAtLeast(0L), now, record.bikeId, userId)
        )

        record.copy(
            id = recordId,
            userId = userId,
            spareParts = cleanParts,
            partsCost = partsCost,
            labourCharges = labour,
            otherCharges = other,
            totalAmount = total,
            billAttachments = finalBills,
            billAttachmentUrls = finalBills.map { it.downloadUrl },
            createdAt = if (isNew) now else record.createdAt,
            updatedAt = now
        )
    }

    suspend fun deleteRecord(userId: String, recordId: String): Result<Unit> = runCatching {
        val bills = NeonDatabaseClient.query(
            sql = "SELECT file_id FROM bill_attachments WHERE record_id = $1 AND user_id = $2",
            params = listOf(recordId, userId)
        )
        NeonDatabaseClient.execute(
            sql = "DELETE FROM service_records WHERE id = $1 AND user_id = $2",
            params = listOf(recordId, userId)
        )
        bills.forEach { mediaRepository.deleteQuietly(userId, it.getStringOrNull("file_id")) }
    }
}

class ReminderRepository {

    suspend fun getAllForUser(userId: String): Result<List<MaintenanceReminder>> = runCatching {
        NeonDatabaseClient.query(
            sql = """
                SELECT * FROM maintenance_reminders
                WHERE user_id = $1
                ORDER BY created_at ASC
            """.trimIndent(),
            params = listOf(userId)
        ).map { row ->
            MaintenanceReminder(
                id = row.getStringOrEmpty("id"),
                userId = row.getStringOrEmpty("user_id"),
                bikeId = row.getStringOrEmpty("bike_id"),
                category = row.getStringOrEmpty("category").ifBlank { "NEXT_GENERAL_SERVICE" },
                title = row.getStringOrEmpty("title"),
                targetDateMillis = row.getLongOrNull("target_date_millis"),
                targetKilometer = row.getLongOrNull("target_kilometer"),
                intervalKilometer = row.getLongOrNull("interval_kilometer"),
                notes = row.getStringOrEmpty("notes"),
                notificationsEnabled = row.getBooleanOrDefault("notifications_enabled", true),
                isCompleted = row.getBooleanOrDefault("is_completed", false),
                lastNotifiedAt = row.getLongOrNull("last_notified_at"),
                createdAt = row.getLongOrZero("created_at"),
                updatedAt = row.getLongOrZero("updated_at")
            )
        }
    }

    suspend fun saveReminder(userId: String, reminder: MaintenanceReminder): Result<MaintenanceReminder> = runCatching {
        val now = System.currentTimeMillis()
        val isNew = reminder.id.isBlank()
        val id = if (isNew) UUID.randomUUID().toString() else reminder.id

        if (isNew) {
            NeonDatabaseClient.execute(
                sql = """
                    INSERT INTO maintenance_reminders (
                        id, user_id, bike_id, category, title, target_date_millis,
                        target_kilometer, interval_kilometer, notes,
                        notifications_enabled, is_completed, last_notified_at,
                        created_at, updated_at
                    ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14)
                """.trimIndent(),
                params = listOf(
                    id, userId, reminder.bikeId, reminder.category, reminder.title.trim(),
                    reminder.targetDateMillis, reminder.targetKilometer, reminder.intervalKilometer,
                    reminder.notes.trim(), reminder.notificationsEnabled, reminder.isCompleted,
                    reminder.lastNotifiedAt, now, now
                )
            )
        } else {
            val updatedRows = NeonDatabaseClient.query(
                sql = """
                    UPDATE maintenance_reminders SET
                        category = $1, title = $2, target_date_millis = $3,
                        target_kilometer = $4, interval_kilometer = $5, notes = $6,
                        notifications_enabled = $7, is_completed = $8, updated_at = $9
                    WHERE id = $10 AND user_id = $11
                    RETURNING id
                """.trimIndent(),
                params = listOf(
                    reminder.category, reminder.title.trim(), reminder.targetDateMillis,
                    reminder.targetKilometer, reminder.intervalKilometer, reminder.notes.trim(),
                    reminder.notificationsEnabled, reminder.isCompleted, now, id, userId
                )
            )
            if (updatedRows.isEmpty()) {
                throw IllegalStateException("Reminder could not be updated. Please refresh and try again.")
            }
        }

        reminder.copy(
            id = id,
            userId = userId,
            title = reminder.title.trim(),
            notes = reminder.notes.trim(),
            createdAt = if (isNew) now else reminder.createdAt,
            updatedAt = now
        )
    }

    suspend fun setCompleted(userId: String, id: String, completed: Boolean): Result<Unit> = runCatching {
        NeonDatabaseClient.execute(
            sql = "UPDATE maintenance_reminders SET is_completed = $1, updated_at = $2 WHERE id = $3 AND user_id = $4",
            params = listOf(completed, System.currentTimeMillis(), id, userId)
        )
    }

    suspend fun setNotificationsEnabled(userId: String, id: String, enabled: Boolean): Result<Unit> = runCatching {
        NeonDatabaseClient.execute(
            sql = "UPDATE maintenance_reminders SET notifications_enabled = $1, updated_at = $2 WHERE id = $3 AND user_id = $4",
            params = listOf(enabled, System.currentTimeMillis(), id, userId)
        )
    }

    suspend fun deleteReminder(userId: String, id: String): Result<Unit> = runCatching {
        NeonDatabaseClient.execute(
            sql = "DELETE FROM maintenance_reminders WHERE id = $1 AND user_id = $2",
            params = listOf(id, userId)
        )
    }
}
