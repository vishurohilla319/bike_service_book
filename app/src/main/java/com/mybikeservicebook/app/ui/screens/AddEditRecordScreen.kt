package com.mybikeservicebook.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mybikeservicebook.app.data.model.Bike
import com.mybikeservicebook.app.data.model.BillAttachment
import com.mybikeservicebook.app.data.model.PendingBillUpload
import com.mybikeservicebook.app.data.model.ServiceRecord
import com.mybikeservicebook.app.data.model.ServiceType
import com.mybikeservicebook.app.data.model.SparePart
import com.mybikeservicebook.app.domain.AnalyticsCalculator
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.ui.components.AppDatePickerDialog
import com.mybikeservicebook.app.ui.components.ElevatedSectionCard
import com.mybikeservicebook.app.ui.components.EmptyFeatureState
import com.mybikeservicebook.app.ui.theme.AppColors
import com.mybikeservicebook.app.ui.theme.MonoTextStyles
import com.mybikeservicebook.app.util.MediaStorageHelper

@Composable
fun AddEditRecordScreen(
    selectedBike: Bike?,
    existingRecord: ServiceRecord?,
    onSave: (
        record: ServiceRecord,
        pendingUploads: List<PendingBillUpload>,
        removedBills: List<BillAttachment>
    ) -> Unit
) {
    val context = LocalContext.current

    if (selectedBike == null) {
        EmptyFeatureState(
            title = "Select a bike first",
            message = "Add or select a motorcycle before logging a service record.",
            modifier = Modifier.padding(16.dp)
        )
        return
    }

    var serviceType by remember(existingRecord) {
        mutableStateOf(ServiceType.fromString(existingRecord?.serviceType))
    }
    var serviceDateMillis by remember(existingRecord) {
        mutableLongStateOf(existingRecord?.serviceDateMillis ?: System.currentTimeMillis())
    }
    var kilometerText by remember(existingRecord) {
        mutableStateOf((existingRecord?.kilometerReading ?: selectedBike.currentKilometer).toString())
    }
    var serviceCenterName by remember(existingRecord) { mutableStateOf(existingRecord?.serviceCenterName.orEmpty()) }
    var serviceCenterAddress by remember(existingRecord) { mutableStateOf(existingRecord?.serviceCenterAddress.orEmpty()) }
    var oilBrand by remember(existingRecord) { mutableStateOf(existingRecord?.engineOilBrand.orEmpty()) }
    var oilGrade by remember(existingRecord) { mutableStateOf(existingRecord?.engineOilGrade.orEmpty()) }
    var repairDescription by remember(existingRecord) { mutableStateOf(existingRecord?.repairDescription.orEmpty()) }
    var notes by remember(existingRecord) { mutableStateOf(existingRecord?.notes.orEmpty()) }
    var labourText by remember(existingRecord) {
        mutableStateOf(if ((existingRecord?.labourCharges ?: 0.0) > 0.0) existingRecord!!.labourCharges.toString() else "")
    }
    var otherText by remember(existingRecord) {
        mutableStateOf(if ((existingRecord?.otherCharges ?: 0.0) > 0.0) existingRecord!!.otherCharges.toString() else "")
    }

    val spareParts = remember(existingRecord) {
        mutableStateListOf<SparePart>().apply {
            addAll(existingRecord?.spareParts.orEmpty())
        }
    }
    var newPartName by remember { mutableStateOf("") }
    var newPartQty by remember { mutableStateOf("1") }
    var newPartPrice by remember { mutableStateOf("") }

    val existingBills = remember(existingRecord) {
        mutableStateListOf<BillAttachment>().apply {
            addAll(existingRecord?.billAttachments.orEmpty())
        }
    }
    val removedBills = remember { mutableStateListOf<BillAttachment>() }
    val pendingUploads = remember { mutableStateListOf<PendingBillUpload>() }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    var showDatePicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { captured ->
        val uri = pendingCameraUri
        if (captured && uri != null) {
            pendingUploads.add(
                PendingBillUpload(
                    uri = uri,
                    fileName = "bill_photo_${System.currentTimeMillis()}.jpg",
                    mimeType = "image/jpeg"
                )
            )
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = MediaStorageHelper.createCameraCaptureUri(context, "bill")
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } else {
            Toast.makeText(context, "Camera permission is required to capture a service bill", Toast.LENGTH_SHORT).show()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        uris.forEach { uri ->
            val name = MediaStorageHelper.queryDisplayName(context, uri) ?: "bill_${System.currentTimeMillis()}.jpg"
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            pendingUploads.add(PendingBillUpload(uri = uri, fileName = name, mimeType = mime))
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri ->
            val name = MediaStorageHelper.queryDisplayName(context, uri) ?: "bill_${System.currentTimeMillis()}.pdf"
            pendingUploads.add(PendingBillUpload(uri = uri, fileName = name, mimeType = "application/pdf"))
        }
    }

    val partsCost = spareParts.sumOf { it.lineTotal }
    val labourCharges = labourText.toDoubleOrNull() ?: 0.0
    val otherCharges = otherText.toDoubleOrNull() ?: 0.0
    val breakdown = AnalyticsCalculator.computeCostBreakdown(partsCost, labourCharges, otherCharges)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ElevatedSectionCard(title = "Service & Odometer", subtitle = selectedBike.displayName) {
                Text("Service Type", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ServiceType.entries.forEach { type ->
                        FilterChip(
                            selected = serviceType == type,
                            onClick = { serviceType = type },
                            label = { Text(type.label) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(Formatters.date(serviceDateMillis))
                    }
                    OutlinedTextField(
                        value = kilometerText,
                        onValueChange = { kilometerText = it.filter(Char::isDigit); error = null },
                        label = { Text("Odometer (km)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            ElevatedSectionCard(title = "Workshop & Oil Details") {
                OutlinedTextField(
                    value = serviceCenterName,
                    onValueChange = { serviceCenterName = it },
                    label = { Text("Service Center Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = serviceCenterAddress,
                    onValueChange = { serviceCenterAddress = it },
                    label = { Text("Service Center Address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = oilBrand,
                        onValueChange = { oilBrand = it },
                        label = { Text("Engine Oil Brand") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = oilGrade,
                        onValueChange = { oilGrade = it },
                        label = { Text("Oil Grade") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = repairDescription,
                    onValueChange = { repairDescription = it },
                    label = { Text("Repair Description") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            ElevatedSectionCard(
                title = "Spare Parts Replaced",
                subtitle = "${spareParts.size} ${if (spareParts.size == 1) "item" else "items"}"
            ) {
                spareParts.forEachIndexed { index, part ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(part.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${part.quantity} × ${Formatters.currency(part.unitPrice)} = ${Formatters.currency(part.lineTotal)}",
                                style = MonoTextStyles.Small,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { spareParts.removeAt(index) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove spare part", tint = AppColors.Outline)
                        }
                    }
                    HorizontalDivider(color = AppColors.SurfaceContainer)
                }

                OutlinedTextField(
                    value = newPartName,
                    onValueChange = { newPartName = it },
                    label = { Text("Part Name (e.g. Oil Filter)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newPartQty,
                        onValueChange = { newPartQty = it.filter(Char::isDigit) },
                        label = { Text("Qty") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(0.7f)
                    )
                    OutlinedTextField(
                        value = newPartPrice,
                        onValueChange = { text -> newPartPrice = text.filter { it.isDigit() || it == '.' } },
                        label = { Text("Unit Price (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1.3f)
                    )
                    OutlinedButton(
                        onClick = {
                            val qty = newPartQty.toIntOrNull()?.coerceAtLeast(1) ?: 1
                            val price = newPartPrice.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                            if (newPartName.isNotBlank()) {
                                spareParts.add(SparePart(name = newPartName.trim(), quantity = qty, unitPrice = price))
                                newPartName = ""
                                newPartQty = "1"
                                newPartPrice = ""
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        item {
            ElevatedSectionCard(title = "Cost Summary") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Total Parts Cost (Auto)", style = MaterialTheme.typography.bodyMedium)
                    Text(Formatters.currency(breakdown.partsCost), style = MonoTextStyles.Medium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = labourText,
                        onValueChange = { text -> labourText = text.filter { it.isDigit() || it == '.' } },
                        label = { Text("Labour Charges (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = otherText,
                        onValueChange = { text -> otherText = text.filter { it.isDigit() || it == '.' } },
                        label = { Text("Other Charges (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Total Bill Amount", style = MaterialTheme.typography.titleSmall)
                    Text(
                        Formatters.currency(breakdown.totalAmount),
                        style = MonoTextStyles.Large,
                        color = AppColors.Navy
                    )
                }
            }
        }

        item {
            ElevatedSectionCard(title = "Service Bills (JPG, JPEG, PNG, PDF)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                PackageManager.PERMISSION_GRANTED
                            ) {
                                val uri = MediaStorageHelper.createCameraCaptureUri(context, "bill")
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Camera",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { galleryLauncher.launch("image/*") },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Gallery",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { pdfLauncher.launch(arrayOf("application/pdf")) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "PDF",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                existingBills.forEach { bill ->
                    Surface(
                        color = AppColors.SurfaceContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = bill.fileName,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    existingBills.remove(bill)
                                    removedBills.add(bill)
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove bill", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                pendingUploads.forEachIndexed { idx, pending ->
                    Surface(
                        color = AppColors.PrimaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "New: ${pending.fileName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.Navy,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { pendingUploads.removeAt(idx) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove pending upload", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        if (!error.isNullOrBlank()) {
            item {
                Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }

        item {
            Button(
                onClick = {
                    val km = kilometerText.toLongOrNull()
                    if (km == null || km < 0L) {
                        error = "Enter a valid odometer reading"
                    } else {
                        val record = (existingRecord ?: ServiceRecord(id = "", bikeId = selectedBike.id)).copy(
                            bikeId = selectedBike.id,
                            serviceDateMillis = serviceDateMillis,
                            kilometerReading = km,
                            serviceCenterName = serviceCenterName.trim(),
                            serviceCenterAddress = serviceCenterAddress.trim(),
                            serviceType = serviceType.name,
                            repairDescription = repairDescription.trim(),
                            engineOilBrand = oilBrand.trim(),
                            engineOilGrade = oilGrade.trim(),
                            spareParts = spareParts.toList(),
                            partsCost = breakdown.partsCost,
                            labourCharges = breakdown.labourCharges,
                            otherCharges = breakdown.otherCharges,
                            totalAmount = breakdown.totalAmount,
                            notes = notes.trim(),
                            billAttachments = existingBills.toList()
                        )
                        onSave(record, pendingUploads.toList(), removedBills.toList())
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Navy),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (existingRecord == null) "Save Service Record" else "Update Service Record")
            }
        }
    }

    if (showDatePicker) {
        AppDatePickerDialog(
            initialMillis = serviceDateMillis,
            onDateSelected = { serviceDateMillis = it },
            onDismiss = { showDatePicker = false }
        )
    }
}
