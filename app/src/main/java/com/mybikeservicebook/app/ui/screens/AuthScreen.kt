package com.mybikeservicebook.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mybikeservicebook.app.ui.components.ElevatedSectionCard
import com.mybikeservicebook.app.ui.theme.AppColors

private enum class AuthMode(val label: String) {
    SIGN_IN("Sign In"),
    REGISTER("Register"),
    RESET("Reset")
}

@Composable
fun AuthScreen(
    isLoading: Boolean,
    pendingVerificationEmail: String?,
    errorMessage: String?,
    successMessage: String?,
    onSignIn: (email: String, password: String) -> Unit,
    onRegister: (name: String, email: String, password: String) -> Unit,
    onVerifyEmailOtp: (email: String, code: String) -> Unit,
    onResendVerificationOtp: (email: String) -> Unit,
    onCancelVerification: () -> Unit,
    onRequestResetCode: (email: String) -> Unit,
    onResetPassword: (email: String, code: String, newPassword: String, onDone: () -> Unit) -> Unit,
    onTestConnection: () -> Unit,
    onClearMessages: () -> Unit
) {
    var mode by rememberSaveable { mutableStateOf(AuthMode.SIGN_IN) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var resetCode by rememberSaveable { mutableStateOf("") }
    var verificationCode by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(Modifier.height(24.dp))

        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(AppColors.Navy),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.TwoWheeler,
                contentDescription = "My Bike Service Book",
                tint = AppColors.AccentOrange,
                modifier = Modifier.size(38.dp)
            )
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "My Bike Service Book",
            style = MaterialTheme.typography.headlineSmall,
            color = AppColors.Navy
        )
        Text(
            text = "Neon PostgreSQL • Better Auth",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(20.dp))

        ElevatedSectionCard {
            if (!pendingVerificationEmail.isNullOrBlank()) {
                Text(text = "Verify your email", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Enter the 6-digit verification code sent to $pendingVerificationEmail.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = verificationCode,
                    onValueChange = { verificationCode = it.filter(Char::isDigit).take(6) },
                    label = { Text("6-digit Verification Code") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (!successMessage.isNullOrBlank()) {
                    Text(
                        text = successMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.Success
                    )
                }

                Button(
                    onClick = { onVerifyEmailOtp(pendingVerificationEmail, verificationCode) },
                    enabled = !isLoading,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Navy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = AppColors.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text("Verify Email")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onResendVerificationOtp(pendingVerificationEmail) },
                        enabled = !isLoading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Resend Code")
                    }
                    OutlinedButton(
                        onClick = {
                            verificationCode = ""
                            mode = AuthMode.SIGN_IN
                            onCancelVerification()
                        },
                        enabled = !isLoading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Back to Sign In")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuthMode.entries.forEach { tab ->
                        FilterChip(
                            selected = mode == tab,
                            onClick = {
                                mode = tab
                                onClearMessages()
                            },
                            label = { Text(tab.label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                val heading = when (mode) {
                    AuthMode.SIGN_IN -> "Welcome back"
                    AuthMode.REGISTER -> "Create your garage"
                    AuthMode.RESET -> "Reset password"
                }
                val subheading = when (mode) {
                    AuthMode.SIGN_IN -> "Sign in with your email to access your private bike records."
                    AuthMode.REGISTER -> "Set up your account. We'll email you a 6-digit code to verify it."
                    AuthMode.RESET -> "Tap Get Code to receive a 6-digit OTP by email, then set a new password."
                }

                Text(text = heading, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subheading,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (mode == AuthMode.REGISTER) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email Address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )

                if (mode == AuthMode.RESET) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = resetCode,
                            onValueChange = { resetCode = it.filter(Char::isDigit).take(6) },
                            label = { Text("6-digit Code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { onRequestResetCode(email) },
                            enabled = !isLoading
                        ) {
                            Text("Get Code")
                        }
                    }
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = {
                        Text(
                            when (mode) {
                                AuthMode.RESET -> "New Password (min 8 chars)"
                                AuthMode.REGISTER -> "Password (min 8 chars)"
                                AuthMode.SIGN_IN -> "Password"
                            }
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle password visibility"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (!successMessage.isNullOrBlank()) {
                    Text(
                        text = successMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.Success
                    )
                }

                Button(
                    onClick = {
                        when (mode) {
                            AuthMode.SIGN_IN -> onSignIn(email, password)
                            AuthMode.REGISTER -> {
                                verificationCode = ""
                                onRegister(name, email, password)
                            }
                            AuthMode.RESET -> onResetPassword(email, resetCode, password) {
                                password = ""
                                resetCode = ""
                                mode = AuthMode.SIGN_IN
                            }
                        }
                    },
                    enabled = !isLoading,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Navy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = AppColors.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Text(
                            when (mode) {
                                AuthMode.SIGN_IN -> "Sign In"
                                AuthMode.REGISTER -> "Create Account"
                                AuthMode.RESET -> "Update Password"
                            }
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onTestConnection,
                enabled = !isLoading,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudDone,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text("  Test Neon DB & Auth")
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
