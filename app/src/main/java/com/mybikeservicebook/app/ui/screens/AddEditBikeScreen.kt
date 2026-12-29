package com.mybikeservicebook.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mybikeservicebook.app.data.model.Bike
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.ui.components.AppDatePickerDialog
import com.mybikeservicebook.app.ui.components.ElevatedSectionCard
import com.mybikeservicebook.app.ui.components.LocalPhotoImage
import com.mybikeservicebook.app.ui.theme.AppColors
import com.mybikeservicebook.app.util.MediaStorageHelper
import java.util.Calendar

@Composable
fun AddEditBikeScreen(
    existingBike: Bike?,
    onSave: (bike: Bike, newPhotoUri: Uri?) -> Unit
) {
    val context = LocalContext.current
    var brand by remember(existingBike) { mutableStateOf(existingBike?.brand.orEmpty()) }
    var model by remember(existingBike) { mutableStateOf(existingBike?.model.orEmpty()) }
    var registrationNumber by remember(existingBike) { mutableStateOf(existingBike?.registrationNumber.orEmpty()) }
    var purchaseYearText by remember(existingBike) {
        mutableStateOf((existingBike?.purchaseYear ?: Calendar.getInstance().get(Calendar.YEAR)).toString())
    }
    var purchaseDateMillis by remember(existingBike) {
        mutableLongStateOf(existingBike?.purchaseDateMillis ?: System.currentTimeMillis())
    }
    var currentKmText by remember(existingBike) {
        mutableStateOf(existingBike?.currentKilometer?.toString() ?: "0")
    }
    var engineNumber by remember(existingBike) { mutableStateOf(existingBike?.engineNumber.orEmpty()) }
    var chassisNumber by remember(existingBike) { mutableStateOf(existingBike?.chassisNumber.orEmpty()) }
    var selectedPhotoUri by remember(existingBike) { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) selectedPhotoUri = uri
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { captured ->
        if (captured && pendingCameraUri != null) {
            selectedPhotoUri = pendingCameraUri
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = MediaStorageHelper.createCameraCaptureUri(context, "bike")
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } else {
            Toast.makeText(context, "Camera permission is needed to take a bike photo", Toast.LENGTH_SHORT).show()
        }
    }

    val previewPath = selectedPhotoUri?.toString() ?: existingBike?.photoUrl.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ElevatedSectionCard(title = "Bike Photo", subtitle = "Optional bike photo") {
                LocalPhotoImage(
                    pathOrUrl = previewPath,
                    contentDescription = "Bike preview",
                    placeholderText = "No bike photo selected",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                PackageManager.PERMISSION_GRANTED
                            ) {
                                val uri = MediaStorageHelper.createCameraCaptureUri(context, "bike")
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Camera", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { galleryLauncher.launch("image/*") },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Gallery", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        item {
            ElevatedSectionCard(title = "Bike Identity") {
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it; error = null },
                    label = { Text("Brand (e.g. Royal Enfield)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it; error = null },
                    label = { Text("Bike Model (e.g. Interceptor 650)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = registrationNumber,
                    onValueChange = { registrationNumber = it.uppercase() },
                    label = { Text("Registration Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = purchaseYearText,
                        onValueChange = { purchaseYearText = it.filter(Char::isDigit).take(4) },
                        label = { Text("Purchase Year") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = currentKmText,
                        onValueChange = { currentKmText = it.filter(Char::isDigit) },
                        label = { Text("Current Km") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Purchase Date: ${Formatters.date(purchaseDateMillis)}")
                }
            }
        }

        item {
            ElevatedSectionCard(title = "Technical IDs", subtitle = "Optional") {
                OutlinedTextField(
                    value = engineNumber,
                    onValueChange = { engineNumber = it.uppercase() },
                    label = { Text("Engine Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = chassisNumber,
                    onValueChange = { chassisNumber = it.uppercase() },
                    label = { Text("Chassis Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (!error.isNullOrBlank()) {
            item {
                Text(
                    text = error!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        item {
            Button(
                onClick = {
                    val year = purchaseYearText.toIntOrNull()
                    val km = currentKmText.toLongOrNull()
                    when {
                        brand.isBlank() -> error = "Bike brand is required"
                        model.isBlank() -> error = "Bike model is required"
                        year == null || year < 1950 || year > 2100 -> error = "Enter a valid purchase year"
                        km == null || km < 0L -> error = "Enter a valid odometer reading"
                        else -> {
                            val bike = (existingBike ?: Bike(id = "")).copy(
                                brand = brand.trim(),
                                model = model.trim(),
                                registrationNumber = registrationNumber.trim().uppercase(),
                                purchaseYear = year,
                                purchaseDateMillis = purchaseDateMillis,
                                currentKilometer = km,
                                engineNumber = engineNumber.trim().uppercase(),
                                chassisNumber = chassisNumber.trim().uppercase()
                            )
                            onSave(bike, selectedPhotoUri)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Navy),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (existingBike == null) "Save Bike to Garage" else "Update Bike Profile")
            }
        }
    }

    if (showDatePicker) {
        AppDatePickerDialog(
            initialMillis = purchaseDateMillis,
            onDateSelected = { purchaseDateMillis = it },
            onDismiss = { showDatePicker = false }
        )
    }
}
