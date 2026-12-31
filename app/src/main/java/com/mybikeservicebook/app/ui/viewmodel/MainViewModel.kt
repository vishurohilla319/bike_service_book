package com.mybikeservicebook.app.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mybikeservicebook.app.data.local.SessionManager
import com.mybikeservicebook.app.data.model.Bike
import com.mybikeservicebook.app.data.model.BillAttachment
import com.mybikeservicebook.app.data.model.MaintenanceReminder
import com.mybikeservicebook.app.data.model.PendingBillUpload
import com.mybikeservicebook.app.data.model.ReminderDueStatus
import com.mybikeservicebook.app.data.model.ServiceRecord
import com.mybikeservicebook.app.data.model.UserProfile
import com.mybikeservicebook.app.data.remote.NeonAuthException
import com.mybikeservicebook.app.data.repository.AuthRepository
import com.mybikeservicebook.app.data.repository.BikeRepository
import com.mybikeservicebook.app.data.repository.MediaRepository
import com.mybikeservicebook.app.data.repository.ReminderRepository
import com.mybikeservicebook.app.data.repository.ServiceRecordRepository
import com.mybikeservicebook.app.data.repository.SignUpOutcome
import com.mybikeservicebook.app.data.repository.VerifyEmailOutcome
import com.mybikeservicebook.app.domain.AnalyticsCalculator
import com.mybikeservicebook.app.domain.ExpenseSummary
import com.mybikeservicebook.app.domain.Formatters
import com.mybikeservicebook.app.domain.ReminderEvaluator
import com.mybikeservicebook.app.domain.ServiceHistoryFilter
import com.mybikeservicebook.app.notifications.ReminderNotificationHelper
import com.mybikeservicebook.app.ui.components.ExportAction
import com.mybikeservicebook.app.util.ExportFormat
import com.mybikeservicebook.app.util.MediaStorageHelper
import com.mybikeservicebook.app.util.ServiceHistoryExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

data class MainUiState(
    val currentUser: UserProfile? = null,
    val bikes: List<Bike> = emptyList(),
    val selectedBikeId: String? = null,
    val serviceRecords: List<ServiceRecord> = emptyList(),
    val reminders: List<MaintenanceReminder> = emptyList(),
    val historyFilter: ServiceHistoryFilter = ServiceHistoryFilter(),
    val reportYear: Int = Calendar.getInstance().get(Calendar.YEAR),
    val pendingVerificationEmail: String? = null,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val loadError: String? = null,
    val errorMessage: String? = null,
    val successMessage: String? = null
) {
    val selectedBike: Bike?
        get() = bikes.firstOrNull { it.id == selectedBikeId } ?: bikes.firstOrNull()

    val filteredRecords: List<ServiceRecord>
        get() = AnalyticsCalculator.filterRecords(serviceRecords, historyFilter)

    val bikeReminders: List<MaintenanceReminder>
        get() {
            val activeId = selectedBike?.id ?: return emptyList()
            val currentKm = selectedBike?.currentKilometer ?: 0L
            val now = System.currentTimeMillis()
            return reminders
                .filter { it.bikeId == activeId }
                .sortedWith(
                    compareBy<MaintenanceReminder> {
                        statusPriority(ReminderEvaluator.evaluateStatus(it, currentKm, now))
                    }
                        .thenBy { it.targetDateMillis ?: Long.MAX_VALUE }
                        .thenBy { it.targetKilometer ?: Long.MAX_VALUE }
                )
        }

    val alertBadgeCount: Int
        get() {
            val now = System.currentTimeMillis()
            val bikeMap = bikes.associateBy { it.id }
            return reminders.count { reminder ->
                if (reminder.isCompleted) return@count false
                val bike = bikeMap[reminder.bikeId] ?: return@count false
                val status = ReminderEvaluator.evaluateStatus(reminder, bike.currentKilometer, now)
                status == ReminderDueStatus.OVERDUE || status == ReminderDueStatus.DUE_SOON
            }
        }

    val expenseSummary: ExpenseSummary
        get() = AnalyticsCalculator.computeExpenseSummary(serviceRecords, reportYear)

    private fun statusPriority(status: ReminderDueStatus): Int = when (status) {
        ReminderDueStatus.OVERDUE -> 0
        ReminderDueStatus.DUE_SOON -> 1
        ReminderDueStatus.SCHEDULED -> 2
        ReminderDueStatus.COMPLETED -> 3
    }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val authRepository = AuthRepository()
    private val mediaRepository = MediaRepository()
    private val bikeRepository = BikeRepository(mediaRepository)
    private val recordRepository = ServiceRecordRepository(mediaRepository)
    private val reminderRepository = ReminderRepository()

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        SessionManager.init(application)
        val existingUser = SessionManager.currentUser.value
        _uiState.update {
            it.copy(
                currentUser = existingUser,
                selectedBikeId = SessionManager.getSelectedBikeId()
            )
        }
        if (existingUser != null) {
            refreshAll()
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }

    fun testNeonConnection() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, successMessage = null) }
            authRepository.testConnection()
                .onSuccess { message ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            successMessage = message
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Cannot reach Neon services"
                        )
                    }
                }
        }
    }

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, successMessage = null) }
            authRepository.signIn(email, password)
                .onSuccess { user ->
                    _uiState.update {
                        it.copy(
                            currentUser = user,
                            pendingVerificationEmail = null,
                            isLoading = false,
                            successMessage = "Signed in to Neon Garage"
                        )
                    }
                    refreshAll()
                    ReminderNotificationHelper.triggerImmediateCheck(getApplication())
                }
                .onFailure { err ->
                    val needsVerification = err is NeonAuthException && err.code == "EMAIL_NOT_VERIFIED"
                    val cleanEmail = email.trim().lowercase(Locale.ROOT)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            pendingVerificationEmail = if (needsVerification) cleanEmail else it.pendingVerificationEmail,
                            errorMessage = err.message ?: "Sign in failed"
                        )
                    }
                }
        }
    }

    fun register(name: String, email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, successMessage = null) }
            authRepository.register(name, email, password)
                .onSuccess { outcome ->
                    when (outcome) {
                        is SignUpOutcome.SignedIn -> {
                            _uiState.update {
                                it.copy(
                                    currentUser = outcome.profile,
                                    pendingVerificationEmail = null,
                                    bikes = emptyList(),
                                    selectedBikeId = null,
                                    serviceRecords = emptyList(),
                                    reminders = emptyList(),
                                    isLoading = false,
                                    successMessage = "Account created in Neon Better Auth"
                                )
                            }
                            refreshAll()
                        }
                        is SignUpOutcome.VerificationRequired -> {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    pendingVerificationEmail = outcome.email,
                                    successMessage = outcome.infoMessage
                                )
                            }
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Registration failed")
                    }
                }
        }
    }

    fun verifyEmailOtp(email: String, code: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, successMessage = null) }
            authRepository.verifyEmailOtp(email, code)
                .onSuccess { outcome ->
                    when (outcome) {
                        is VerifyEmailOutcome.SignedIn -> {
                            _uiState.update {
                                it.copy(
                                    currentUser = outcome.profile,
                                    pendingVerificationEmail = null,
                                    bikes = emptyList(),
                                    selectedBikeId = null,
                                    serviceRecords = emptyList(),
                                    reminders = emptyList(),
                                    isLoading = false,
                                    successMessage = "Email verified. Welcome to Neon Garage!"
                                )
                            }
                            refreshAll()
                            ReminderNotificationHelper.triggerImmediateCheck(getApplication())
                        }
                        is VerifyEmailOutcome.VerifiedNeedsSignIn -> {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    pendingVerificationEmail = null,
                                    successMessage = "Email verified for ${outcome.email}. You can now sign in."
                                )
                            }
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Verification failed")
                    }
                }
        }
    }

    fun resendVerificationOtp(email: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, successMessage = null) }
            authRepository.resendVerificationOtp(email)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            successMessage = "A new 6-digit verification code has been sent to ${email.trim().lowercase(Locale.ROOT)}."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Could not resend code")
                    }
                }
        }
    }

    fun cancelEmailVerification() {
        _uiState.update {
            it.copy(pendingVerificationEmail = null, errorMessage = null, successMessage = null)
        }
    }

    fun requestPasswordReset(email: String) {
        viewModelScope.launch {
            val cleanEmail = email.trim().lowercase(Locale.ROOT)
            _uiState.update { it.copy(isLoading = true, errorMessage = null, successMessage = null) }
            authRepository.requestPasswordReset(cleanEmail)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            successMessage = "If an account exists for $cleanEmail, a 6-digit reset code has been sent to your email."
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Could not request reset")
                    }
                }
        }
    }

    fun resetPassword(email: String, code: String, newPassword: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, successMessage = null) }
            authRepository.resetPassword(email, code, newPassword)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            successMessage = "Password updated successfully. You can now sign in."
                        )
                    }
                    onDone()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Password reset failed")
                    }
                }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            authRepository.signOut()
            _uiState.value = MainUiState()
        }
    }

    fun refreshAll() {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null, errorMessage = null) }
            val bikesResult = bikeRepository.getBikes(user.uid)
            val remindersResult = reminderRepository.getAllForUser(user.uid)

            bikesResult.onSuccess { bikes ->
                val savedId = _uiState.value.selectedBikeId ?: SessionManager.getSelectedBikeId()
                val activeBikeId = bikes.firstOrNull { it.id == savedId }?.id ?: bikes.firstOrNull()?.id
                SessionManager.saveSelectedBikeId(activeBikeId)

                val recordsResult = if (activeBikeId != null) {
                    recordRepository.getRecordsForBike(user.uid, activeBikeId)
                } else {
                    Result.success(emptyList())
                }

                _uiState.update {
                    it.copy(
                        bikes = bikes,
                        selectedBikeId = activeBikeId,
                        serviceRecords = recordsResult.getOrDefault(emptyList()),
                        reminders = remindersResult.getOrDefault(emptyList()),
                        isLoading = false,
                        loadError = null,
                        errorMessage = recordsResult.exceptionOrNull()?.message
                            ?: remindersResult.exceptionOrNull()?.message
                    )
                }
            }.onFailure { err ->
                val message = err.message ?: "Failed to load bikes from Neon DB"
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        loadError = if (it.bikes.isEmpty()) message else null,
                        errorMessage = message
                    )
                }
            }
        }
    }

    fun selectBike(bikeId: String) {
        val user = _uiState.value.currentUser ?: return
        SessionManager.saveSelectedBikeId(bikeId)
        _uiState.update {
            it.copy(selectedBikeId = bikeId, historyFilter = ServiceHistoryFilter(), isLoading = true)
        }
        viewModelScope.launch {
            recordRepository.getRecordsForBike(user.uid, bikeId)
                .onSuccess { records ->
                    _uiState.update { it.copy(serviceRecords = records, isLoading = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Failed to load records")
                    }
                }
        }
    }

    fun saveBike(context: Context, bike: Bike, newPhotoUri: Uri?, onSaved: () -> Unit) {
        val user = _uiState.value.currentUser ?: run {
            _uiState.update { it.copy(errorMessage = "You must be signed in") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            bikeRepository.saveBike(context, user.uid, bike, newPhotoUri)
                .onSuccess { saved ->
                    SessionManager.saveSelectedBikeId(saved.id)
                    _uiState.update {
                        it.copy(
                            selectedBikeId = saved.id,
                            successMessage = "${saved.displayName} saved"
                        )
                    }
                    refreshAll()
                    ReminderNotificationHelper.triggerImmediateCheck(getApplication())
                    onSaved()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Failed to save bike")
                    }
                }
        }
    }

    fun deleteBike(bikeId: String) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            bikeRepository.deleteBike(user.uid, bikeId)
                .onSuccess {
                    if (_uiState.value.selectedBikeId == bikeId) {
                        SessionManager.saveSelectedBikeId(null)
                        _uiState.update { it.copy(selectedBikeId = null) }
                    }
                    _uiState.update { it.copy(successMessage = "Bike removed from garage") }
                    refreshAll()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Failed to remove bike")
                    }
                }
        }
    }

    fun updateOdometer(bikeId: String, newKilometer: Long) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            bikeRepository.updateOdometer(user.uid, bikeId, newKilometer)
                .onSuccess {
                    _uiState.update {
                        it.copy(successMessage = "Odometer updated to ${Formatters.km(newKilometer)}")
                    }
                    refreshAll()
                    ReminderNotificationHelper.triggerImmediateCheck(getApplication())
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Failed to update odometer")
                    }
                }
        }
    }

    fun saveServiceRecord(
        context: Context,
        record: ServiceRecord,
        pendingUploads: List<PendingBillUpload>,
        removedBills: List<BillAttachment>,
        onSaved: () -> Unit
    ) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            recordRepository.saveRecord(context, user.uid, record, pendingUploads, removedBills)
                .onSuccess {
                    _uiState.update { it.copy(successMessage = "Service record saved to Neon DB") }
                    refreshAll()
                    ReminderNotificationHelper.triggerImmediateCheck(getApplication())
                    onSaved()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Failed to save service record"
                        )
                    }
                }
        }
    }

    fun deleteServiceRecord(record: ServiceRecord, onDeleted: () -> Unit = {}) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            recordRepository.deleteRecord(user.uid, record.id)
                .onSuccess {
                    _uiState.update { it.copy(successMessage = "Service record deleted") }
                    refreshAll()
                    onDeleted()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Failed to delete record")
                    }
                }
        }
    }

    fun downloadAndOpenBill(context: Context, attachment: BillAttachment) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            mediaRepository.downloadToFile(context, user.uid, attachment)
                .onSuccess { file ->
                    _uiState.update { it.copy(isLoading = false) }
                    MediaStorageHelper.openAttachment(
                        context,
                        attachment.copy(storagePath = file.absolutePath)
                    )
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Failed to download bill")
                    }
                }
        }
    }

    fun saveReminder(
        reminder: MaintenanceReminder,
        onSaved: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        val user = _uiState.value.currentUser ?: run {
            val msg = "You must be signed in to save a reminder"
            _uiState.update { it.copy(errorMessage = msg) }
            onError(msg)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            reminderRepository.saveReminder(user.uid, reminder)
                .onSuccess { saved ->
                    _uiState.update { state ->
                        val updatedList = if (state.reminders.any { it.id == saved.id }) {
                            state.reminders.map { if (it.id == saved.id) saved else it }
                        } else {
                            state.reminders + saved
                        }
                        state.copy(
                            reminders = updatedList,
                            isLoading = false,
                            successMessage = "Reminder saved"
                        )
                    }
                    refreshAll()
                    ReminderNotificationHelper.triggerImmediateCheck(getApplication())
                    onSaved()
                }
                .onFailure { err ->
                    val message = err.message ?: "Failed to save reminder"
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = message)
                    }
                    onError(message)
                }
        }
    }

    fun toggleReminderCompleted(reminder: MaintenanceReminder, completed: Boolean) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            reminderRepository.setCompleted(user.uid, reminder.id, completed)
                .onSuccess { refreshAll() }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Failed to update reminder") }
                }
        }
    }

    fun toggleReminderNotification(reminder: MaintenanceReminder, enabled: Boolean) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            reminderRepository.setNotificationsEnabled(user.uid, reminder.id, enabled)
                .onSuccess { refreshAll() }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Failed to update alert setting") }
                }
        }
    }

    fun deleteReminder(reminder: MaintenanceReminder) {
        val user = _uiState.value.currentUser ?: return
        viewModelScope.launch {
            reminderRepository.deleteReminder(user.uid, reminder.id)
                .onSuccess {
                    _uiState.update { it.copy(successMessage = "Reminder deleted") }
                    refreshAll()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Failed to delete reminder") }
                }
        }
    }

    fun updateHistoryFilter(filter: ServiceHistoryFilter) {
        _uiState.update { it.copy(historyFilter = filter) }
    }

    fun setReportYear(year: Int) {
        _uiState.update { it.copy(reportYear = year.coerceIn(2000, 2100)) }
    }

    fun exportServiceHistoryToUri(
        context: Context,
        destinationUri: Uri,
        bike: Bike,
        records: List<ServiceRecord>,
        filterLabel: String?,
        format: ExportFormat,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, errorMessage = null) }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    ServiceHistoryExporter.writeToUri(
                        context = context,
                        destinationUri = destinationUri,
                        bike = bike,
                        records = records,
                        filterLabel = filterLabel,
                        format = format
                    )
                }
            }
            result.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        successMessage = "Saved $count ${if (count == 1) "record" else "records"} as ${format.label}"
                    )
                }
                onDone()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        errorMessage = err.message ?: "Failed to export ${format.shortLabel} file"
                    )
                }
            }
        }
    }

    fun exportServiceHistoryAndHandle(
        context: Context,
        action: ExportAction,
        bike: Bike,
        records: List<ServiceRecord>,
        filterLabel: String?,
        format: ExportFormat,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, errorMessage = null) }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    ServiceHistoryExporter.exportToCache(
                        context = context,
                        bike = bike,
                        records = records,
                        filterLabel = filterLabel,
                        format = format
                    )
                }
            }
            result.onSuccess { export ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        successMessage = when (action) {
                            ExportAction.SHARE -> "${format.shortLabel} report ready to share"
                            ExportAction.OPEN -> "Opening ${format.shortLabel} report"
                            ExportAction.SAVE -> "Exported ${export.fileName}"
                        }
                    )
                }
                onDone()
                when (action) {
                    ExportAction.SHARE -> ServiceHistoryExporter.shareExport(
                        context = context,
                        file = export.file,
                        format = export.format,
                        bikeName = bike.displayName
                    )
                    ExportAction.OPEN -> ServiceHistoryExporter.openExport(
                        context = context,
                        file = export.file,
                        format = export.format
                    )
                    ExportAction.SAVE -> Unit
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        errorMessage = err.message ?: "Failed to generate ${format.shortLabel} file"
                    )
                }
            }
        }
    }
}
