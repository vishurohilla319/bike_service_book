package com.mybikeservicebook.app.ui.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mybikeservicebook.app.ui.components.ExportServiceHistoryDialog
import com.mybikeservicebook.app.ui.screens.AddEditBikeScreen
import com.mybikeservicebook.app.ui.screens.AddEditRecordScreen
import com.mybikeservicebook.app.ui.screens.AuthScreen
import com.mybikeservicebook.app.ui.screens.DashboardScreen
import com.mybikeservicebook.app.ui.screens.HistoryScreen
import com.mybikeservicebook.app.ui.screens.RecordDetailScreen
import com.mybikeservicebook.app.ui.screens.RemindersScreen
import com.mybikeservicebook.app.ui.screens.ReportsScreen
import com.mybikeservicebook.app.ui.theme.AppColors
import com.mybikeservicebook.app.ui.viewmodel.MainViewModel
import com.mybikeservicebook.app.util.ExportFormat

private enum class MainTab(val route: String, val label: String, val icon: ImageVector) {
    DASHBOARD("dashboard", "Dashboard", Icons.Filled.Dashboard),
    HISTORY("history", "History", Icons.Filled.History),
    REMINDERS("reminders", "Reminders", Icons.Filled.Schedule),
    REPORTS("reports", "Reports", Icons.Filled.BarChart)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BikeServiceBookRoot(viewModel: MainViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    if (state.currentUser == null) {
        AuthScreen(
            isLoading = state.isLoading,
            pendingVerificationEmail = state.pendingVerificationEmail,
            errorMessage = state.errorMessage,
            successMessage = state.successMessage,
            onSignIn = viewModel::signIn,
            onRegister = viewModel::register,
            onVerifyEmailOtp = viewModel::verifyEmailOtp,
            onResendVerificationOtp = viewModel::resendVerificationOtp,
            onCancelVerification = viewModel::cancelEmailVerification,
            onRequestResetCode = viewModel::requestPasswordReset,
            onResetPassword = viewModel::resetPassword,
            onTestConnection = viewModel::testNeonConnection,
            onClearMessages = viewModel::clearMessages
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: MainTab.DASHBOARD.route
    val isMainTab = MainTab.entries.any { it.route == currentRoute }

    val snackbarHostState = remember { SnackbarHostState() }
    var showBikeMenu by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var showAddReminderDialog by remember { mutableStateOf(false) }
    var showDeleteRecordDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportInitialFormat by remember { mutableStateOf(ExportFormat.PDF) }

    LaunchedEffect(state.errorMessage, state.successMessage) {
        val message = state.errorMessage ?: state.successMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessages()
        }
    }

    val detailRecordId = backStackEntry?.arguments?.getString("recordId")
    val detailRecord = state.serviceRecords.firstOrNull { it.id == detailRecordId }

    Scaffold(
        containerColor = AppColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AppColors.Navy,
                    titleContentColor = AppColors.White,
                    actionIconContentColor = AppColors.White,
                    navigationIconContentColor = AppColors.White
                ),
                navigationIcon = {
                    if (!isMainTab) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                title = {
                    if (isMainTab) {
                        Box {
                            Column(
                                modifier = Modifier.clickable { showBikeMenu = true }
                            ) {
                                Text(
                                    text = when (currentRoute) {
                                        MainTab.HISTORY.route -> "Service History"
                                        MainTab.REMINDERS.route -> "Service Reminders"
                                        MainTab.REPORTS.route -> "Expense Reports"
                                        else -> "SERVICE BOOK"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = state.selectedBike?.displayName ?: "No bike selected",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppColors.White.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        Icons.Filled.KeyboardArrowDown,
                                        contentDescription = "Switch bike",
                                        tint = AppColors.AccentOrange
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showBikeMenu,
                                onDismissRequest = { showBikeMenu = false }
                            ) {
                                state.bikes.forEach { bike ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "${bike.displayName}${if (bike.registrationNumber.isNotBlank()) " · ${bike.registrationNumber}" else ""}"
                                            )
                                        },
                                        onClick = {
                                            showBikeMenu = false
                                            viewModel.selectBike(bike.id)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("+ Add New Bike") },
                                    onClick = {
                                        showBikeMenu = false
                                        navController.navigate("add_bike")
                                    }
                                )
                            }
                        }
                    } else {
                        Text(
                            text = when {
                                currentRoute == "add_bike" -> "Add New Bike"
                                currentRoute.startsWith("edit_bike/") -> "Edit Bike"
                                currentRoute == "add_record" -> "Add Service Record"
                                currentRoute.startsWith("edit_record/") -> "Edit Service Record"
                                currentRoute.startsWith("record_details/") -> "Service Record"
                                else -> "SERVICE BOOK"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                },
                actions = {
                    if (isMainTab) {
                        if ((currentRoute == MainTab.HISTORY.route || currentRoute == MainTab.REPORTS.route) &&
                            state.selectedBike != null
                        ) {
                            IconButton(onClick = {
                                exportInitialFormat = ExportFormat.PDF
                                showExportDialog = true
                            }) {
                                Icon(
                                    Icons.Filled.FileDownload,
                                    contentDescription = "Export Service History"
                                )
                            }
                        }
                        IconButton(onClick = {
                            navController.navigate(MainTab.REMINDERS.route) {
                                launchSingleTop = true
                            }
                        }) {
                            BadgedBox(
                                badge = {
                                    if (state.alertBadgeCount > 0) {
                                        Badge(containerColor = AppColors.AccentOrange) {
                                            Text(state.alertBadgeCount.toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Filled.Notifications, contentDescription = "Reminders & Alerts")
                            }
                        }
                        IconButton(onClick = { viewModel.refreshAll() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Sync from Neon DB")
                        }
                        IconButton(onClick = { showSignOutDialog = true }) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign Out")
                        }
                    } else if (currentRoute.startsWith("record_details/") && detailRecord != null) {
                        IconButton(onClick = { navController.navigate("edit_record/${detailRecord.id}") }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit Record")
                        }
                        IconButton(onClick = { showDeleteRecordDialog = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete Record")
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (isMainTab) {
                NavigationBar(containerColor = AppColors.White) {
                    MainTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(MainTab.DASHBOARD.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            when (currentRoute) {
                MainTab.DASHBOARD.route, MainTab.HISTORY.route -> {
                    if (state.selectedBike != null) {
                        FloatingActionButton(
                            onClick = { navController.navigate("add_record") },
                            containerColor = AppColors.AccentOrange,
                            contentColor = AppColors.White
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add Service Record")
                        }
                    }
                }
                MainTab.REMINDERS.route -> {
                    if (state.selectedBike != null) {
                        FloatingActionButton(
                            onClick = { showAddReminderDialog = true },
                            containerColor = AppColors.AccentOrange,
                            contentColor = AppColors.White
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Set Service Reminder")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MainTab.DASHBOARD.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(MainTab.DASHBOARD.route) {
                DashboardScreen(
                    selectedBike = state.selectedBike,
                    records = state.serviceRecords,
                    reminders = state.bikeReminders,
                    isLoading = state.isLoading,
                    loadError = state.loadError,
                    onRetry = viewModel::refreshAll,
                    onAddBike = { navController.navigate("add_bike") },
                    onEditBike = { bike -> navController.navigate("edit_bike/${bike.id}") },
                    onDeleteBike = { bike -> viewModel.deleteBike(bike.id) },
                    onUpdateOdometer = { bike, km -> viewModel.updateOdometer(bike.id, km) },
                    onAddRecord = { navController.navigate("add_record") },
                    onOpenRecord = { id -> navController.navigate("record_details/$id") },
                    onOpenReminders = {
                        navController.navigate(MainTab.REMINDERS.route) { launchSingleTop = true }
                    }
                )
            }

            composable(MainTab.HISTORY.route) {
                HistoryScreen(
                    selectedBike = state.selectedBike,
                    records = state.filteredRecords,
                    filter = state.historyFilter,
                    onUpdateFilter = viewModel::updateHistoryFilter,
                    onOpenRecord = { id -> navController.navigate("record_details/$id") },
                    onDeleteRecord = { record -> viewModel.deleteServiceRecord(record) },
                    onAddRecord = { navController.navigate("add_record") },
                    onExportClick = { format ->
                        exportInitialFormat = format
                        showExportDialog = true
                    }
                )
            }

            composable(MainTab.REMINDERS.route) {
                RemindersScreen(
                    selectedBike = state.selectedBike,
                    reminders = state.bikeReminders,
                    showAddDialog = showAddReminderDialog,
                    onDismissAddDialog = { showAddReminderDialog = false },
                    onSaveReminder = viewModel::saveReminder,
                    onToggleCompleted = viewModel::toggleReminderCompleted,
                    onToggleNotification = viewModel::toggleReminderNotification,
                    onDeleteReminder = viewModel::deleteReminder
                )
            }

            composable(MainTab.REPORTS.route) {
                ReportsScreen(
                    selectedBike = state.selectedBike,
                    summary = state.expenseSummary,
                    reportYear = state.reportYear,
                    onYearChange = viewModel::setReportYear,
                    onExportClick = { format ->
                        exportInitialFormat = format
                        showExportDialog = true
                    }
                )
            }

            composable("add_bike") {
                AddEditBikeScreen(
                    existingBike = null,
                    onSave = { bike, photoUri ->
                        viewModel.saveBike(context, bike, photoUri) {
                            navController.popBackStack()
                        }
                    }
                )
            }

            composable(
                route = "edit_bike/{bikeId}",
                arguments = listOf(navArgument("bikeId") { type = NavType.StringType })
            ) { entry ->
                val bikeId = entry.arguments?.getString("bikeId")
                val existing = state.bikes.firstOrNull { it.id == bikeId }
                AddEditBikeScreen(
                    existingBike = existing,
                    onSave = { bike, photoUri ->
                        viewModel.saveBike(context, bike, photoUri) {
                            navController.popBackStack()
                        }
                    }
                )
            }

            composable("add_record") {
                AddEditRecordScreen(
                    selectedBike = state.selectedBike,
                    existingRecord = null,
                    onSave = { record, uploads, removed ->
                        viewModel.saveServiceRecord(context, record, uploads, removed) {
                            navController.popBackStack()
                        }
                    }
                )
            }

            composable(
                route = "edit_record/{recordId}",
                arguments = listOf(navArgument("recordId") { type = NavType.StringType })
            ) { entry ->
                val recordId = entry.arguments?.getString("recordId")
                val existing = state.serviceRecords.firstOrNull { it.id == recordId }
                AddEditRecordScreen(
                    selectedBike = state.selectedBike,
                    existingRecord = existing,
                    onSave = { record, uploads, removed ->
                        viewModel.saveServiceRecord(context, record, uploads, removed) {
                            navController.popBackStack()
                        }
                    }
                )
            }

            composable(
                route = "record_details/{recordId}",
                arguments = listOf(navArgument("recordId") { type = NavType.StringType })
            ) { entry ->
                val recordId = entry.arguments?.getString("recordId")
                val record = state.serviceRecords.firstOrNull { it.id == recordId }
                RecordDetailScreen(
                    record = record,
                    onOpenBill = { bill -> viewModel.downloadAndOpenBill(context, bill) }
                )
            }
        }
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text("Sign Out?") },
            text = {
                Text("Signed in as ${state.currentUser?.email.orEmpty()}. Sign out of SERVICE BOOK?")
            },
            confirmButton = {
                TextButton(onClick = {
                    showSignOutDialog = false
                    viewModel.signOut()
                }) {
                    Text("Sign Out", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteRecordDialog && detailRecord != null) {
        AlertDialog(
            onDismissRequest = { showDeleteRecordDialog = false },
            title = { Text("Delete Service Record?") },
            text = { Text("This will permanently remove this service record and its attached bills.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteRecordDialog = false
                    viewModel.deleteServiceRecord(detailRecord) {
                        navController.popBackStack()
                    }
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteRecordDialog = false }) { Text("Cancel") }
            }
        )
    }

    val activeBike = state.selectedBike
    if (showExportDialog && activeBike != null) {
        ExportServiceHistoryDialog(
            bike = activeBike,
            allRecords = state.serviceRecords,
            filteredRecords = state.filteredRecords,
            filter = state.historyFilter,
            initialFormat = exportInitialFormat,
            isExporting = state.isExporting,
            onDismiss = { showExportDialog = false },
            onSaveToUri = { uri, records, filterLabel, format ->
                viewModel.exportServiceHistoryToUri(
                    context = context,
                    destinationUri = uri,
                    bike = activeBike,
                    records = records,
                    filterLabel = filterLabel,
                    format = format,
                    onDone = { showExportDialog = false }
                )
            },
            onShareOrOpen = { action, records, filterLabel, format ->
                viewModel.exportServiceHistoryAndHandle(
                    context = context,
                    action = action,
                    bike = activeBike,
                    records = records,
                    filterLabel = filterLabel,
                    format = format,
                    onDone = { showExportDialog = false }
                )
            }
        )
    }
}
