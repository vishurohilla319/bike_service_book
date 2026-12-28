package com.mybikeservicebook.app.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.mybikeservicebook.app.data.model.BillAttachment
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

object MediaStorageHelper {
    private const val BIKES_DIR = "bikes"
    private const val BILLS_DIR = "bills"
    private const val CAPTURES_DIR = "captures"
    private const val MAX_IMAGE_DIM = 1600
    private const val JPEG_QUALITY = 82

    fun createCameraCaptureUri(context: Context, prefix: String = "capture"): Uri {
        val dir = File(context.cacheDir, CAPTURES_DIR).apply { mkdirs() }
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun saveBikePhoto(context: Context, uri: Uri): String {
        val dir = File(context.filesDir, BIKES_DIR).apply { mkdirs() }
        val fileName = "bike_${UUID.randomUUID()}.jpg"
        val destFile = File(dir, fileName)
        val compressed = decodeAndCompressImage(context, uri)
            ?: throw IllegalStateException("Could not read selected bike photo")
        FileOutputStream(destFile).use { it.write(compressed) }
        return destFile.absolutePath
    }

    fun saveBillAttachment(
        context: Context,
        uri: Uri,
        requestedFileName: String? = null,
        requestedMimeType: String? = null
    ): BillAttachment {
        val resolver = context.contentResolver
        val rawName = requestedFileName?.takeIf { it.isNotBlank() }
            ?: queryDisplayName(context, uri)
            ?: "bill_${System.currentTimeMillis()}"
        val lowerName = rawName.lowercase(Locale.ENGLISH)
        val resolvedMime = requestedMimeType?.takeIf { it.isNotBlank() }
            ?: resolver.getType(uri)
            ?: when {
                lowerName.endsWith(".pdf") -> "application/pdf"
                lowerName.endsWith(".png") -> "image/png"
                else -> "image/jpeg"
            }

        val isPdf = resolvedMime.equals("application/pdf", ignoreCase = true) || lowerName.endsWith(".pdf")
        val extension = when {
            isPdf -> "pdf"
            resolvedMime.equals("image/png", ignoreCase = true) -> "png"
            else -> "jpg"
        }
        val cleanName = if (rawName.contains(".")) rawName else "$rawName.$extension"
        val dir = File(context.filesDir, BILLS_DIR).apply { mkdirs() }
        val destFile = File(dir, "${UUID.randomUUID()}.$extension")

        if (isPdf) {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Could not read selected PDF bill")
        } else {
            val bytes = decodeAndCompressImage(context, uri)
            if (bytes != null) {
                FileOutputStream(destFile).use { it.write(bytes) }
            } else {
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Could not read selected image bill")
            }
        }

        return BillAttachment(
            id = UUID.randomUUID().toString(),
            fileName = cleanName,
            downloadUrl = destFile.absolutePath,
            storagePath = destFile.absolutePath,
            mimeType = if (isPdf) "application/pdf" else "image/jpeg",
            sizeBytes = destFile.length(),
            uploadedAt = System.currentTimeMillis()
        )
    }

    fun deleteFileQuietly(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists()) file.delete()
        }
    }

    fun openAttachment(context: Context, attachment: BillAttachment) {
        val file = File(attachment.storagePath.ifBlank { attachment.downloadUrl })
        if (!file.exists()) {
            Toast.makeText(context, "Attachment file not found on device", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val mime = attachment.mimeType.ifBlank {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase(Locale.ENGLISH))
                ?: "*/*"
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Open ${attachment.fileName}"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app found to open this file type", Toast.LENGTH_SHORT).show()
        }
    }

    fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme != "content") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    private fun decodeAndCompressImage(context: Context, uri: Uri): ByteArray? {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (rawBytes.isEmpty()) return null

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sampleSize = 1
        while ((boundsOpts.outWidth / sampleSize) > MAX_IMAGE_DIM ||
            (boundsOpts.outHeight / sampleSize) > MAX_IMAGE_DIM
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
        val rotated = applyExifRotation(rawBytes, decoded)

        return try {
            ByteArrayOutputStream().use { out ->
                rotated.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.toByteArray()
            }
        } finally {
            if (rotated !== decoded) decoded.recycle()
            rotated.recycle()
        }
    }

    private fun applyExifRotation(bytes: ByteArray, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(bytes.inputStream()).getAttributeInt(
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
        if (degrees == 0f) return bitmap

        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
