package com.mybikeservicebook.app.data.remote

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.mybikeservicebook.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

class NeonAuthException(
    message: String,
    val code: String? = null,
    val httpStatus: Int? = null,
    cause: Throwable? = null
) : Exception(message, cause)

data class NeonAuthUser(
    val id: String,
    val name: String,
    val email: String,
    val emailVerified: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)

data class NeonAuthSessionResult(
    val user: NeonAuthUser,
    val token: String?
)

object NeonAuthClient {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private const val MAX_ATTEMPTS = 3

    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(ResilientNeonDns)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val baseUrl: String
        get() = BuildConfig.NEON_AUTH_URL.trim().trimEnd('/')

    private val originHeader: String
        get() = BuildConfig.NEON_AUTH_ORIGIN.trim().ifBlank { "http://localhost:3000" }

    val isConfigured: Boolean
        get() = baseUrl.isNotBlank()

    suspend fun checkHealth(): Boolean = withContext(Dispatchers.IO) {
        ensureConfigured()
        val request = Request.Builder()
            .url("$baseUrl/ok")
            .get()
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext false
                val body = response.body?.string().orEmpty()
                val json = runCatching { gson.fromJson(body, JsonObject::class.java) }.getOrNull()
                json?.getBooleanOrDefault("ok", false) == true
            }
        } catch (e: IOException) {
            throw NeonAuthException(
                "Unable to reach Neon Auth service: ${e.localizedMessage ?: "network error"}",
                cause = e
            )
        }
    }

    suspend fun signUpEmail(name: String, email: String, password: String): NeonAuthSessionResult {
        val body = JsonObject().apply {
            addProperty("name", name)
            addProperty("email", email)
            addProperty("password", password)
        }
        val (json, tokenHeader) = postJson("/sign-up/email", body, retryOnServerError = false)
        return parseSessionResult(json, tokenHeader, "Account creation succeeded, but user data was missing.")
    }

    suspend fun signInEmail(email: String, password: String): NeonAuthSessionResult {
        val body = JsonObject().apply {
            addProperty("email", email)
            addProperty("password", password)
        }
        val (json, tokenHeader) = postJson("/sign-in/email", body, retryOnServerError = true)
        return parseSessionResult(json, tokenHeader, "Sign-in succeeded, but user data was missing.")
    }

    suspend fun sendVerificationOtp(email: String) {
        val body = JsonObject().apply {
            addProperty("email", email)
            addProperty("type", "email-verification")
        }
        postJson("/email-otp/send-verification-otp", body, retryOnServerError = false)
    }

    suspend fun verifyEmailOtp(email: String, otp: String): NeonAuthSessionResult {
        val body = JsonObject().apply {
            addProperty("email", email)
            addProperty("otp", otp)
        }
        val (json, tokenHeader) = postJson("/email-otp/verify-email", body, retryOnServerError = false)
        return parseSessionResult(json, tokenHeader, "Email verified, but user data was missing.")
    }

    suspend fun requestPasswordResetOtp(email: String) {
        val body = JsonObject().apply {
            addProperty("email", email)
        }
        postJson("/email-otp/request-password-reset", body, retryOnServerError = false)
    }

    suspend fun resetPasswordWithOtp(email: String, otp: String, newPassword: String) {
        val body = JsonObject().apply {
            addProperty("email", email)
            addProperty("otp", otp)
            addProperty("password", newPassword)
        }
        postJson("/email-otp/reset-password", body, retryOnServerError = false)
    }

    suspend fun signOut(sessionToken: String?) {
        if (!isConfigured) return
        runCatching {
            postJson(
                path = "/sign-out",
                payload = JsonObject(),
                bearerToken = sessionToken,
                retryOnServerError = false
            )
        }
    }

    private fun parseSessionResult(
        json: JsonObject,
        tokenHeader: String?,
        missingUserMessage: String
    ): NeonAuthSessionResult {
        val userObj = json.getAsJsonObject("user")
            ?: throw NeonAuthException(missingUserMessage)
        val now = System.currentTimeMillis()
        val user = NeonAuthUser(
            id = userObj.getStringOrEmpty("id"),
            name = userObj.getStringOrEmpty("name"),
            email = userObj.getStringOrEmpty("email"),
            emailVerified = userObj.getBooleanOrDefault("emailVerified", false),
            createdAt = parseTimestampMillis(userObj.getStringOrNull("createdAt"), now),
            updatedAt = parseTimestampMillis(userObj.getStringOrNull("updatedAt"), now)
        )
        if (user.id.isBlank() || user.email.isBlank()) {
            throw NeonAuthException(missingUserMessage)
        }
        val token = json.getStringOrNull("token")?.takeIf { it.isNotBlank() }
            ?: tokenHeader?.takeIf { it.isNotBlank() }
        return NeonAuthSessionResult(user = user, token = token)
    }

    private fun parseTimestampMillis(raw: String?, fallback: Long): Long {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { Instant.parse(raw).toEpochMilli() }.getOrElse { fallback }
    }

    private suspend fun postJson(
        path: String,
        payload: JsonObject,
        bearerToken: String? = null,
        retryOnServerError: Boolean = false
    ): Pair<JsonObject, String?> = withContext(Dispatchers.IO) {
        ensureConfigured()
        val requestBody = gson.toJson(payload).toRequestBody(jsonMediaType)
        var lastError: Throwable? = null

        for (attempt in 1..MAX_ATTEMPTS) {
            val builder = Request.Builder()
                .url("$baseUrl$path")
                .addHeader("Content-Type", "application/json")
                .addHeader("Origin", originHeader)
                .post(requestBody)
            if (!bearerToken.isNullOrBlank()) {
                builder.addHeader("Authorization", "Bearer $bearerToken")
            }

            try {
                client.newCall(builder.build()).execute().use { response ->
                    val bodyText = response.body?.string().orEmpty()
                    val parsed = runCatching {
                        gson.fromJson(bodyText, JsonObject::class.java)
                    }.getOrNull()

                    if (response.isSuccessful) {
                        val tokenHeader = response.header("set-auth-token")
                        return@withContext (parsed ?: JsonObject()) to tokenHeader
                    }

                    val errorCode = parsed?.getStringOrNull("code")
                    val serverMessage = parsed?.getStringOrNull("message")
                    val retryable = retryOnServerError && response.code in listOf(429, 502, 503, 504)
                    if (retryable && attempt < MAX_ATTEMPTS) {
                        lastError = NeonAuthException(
                            mapAuthError(errorCode, serverMessage, response.code),
                            code = errorCode,
                            httpStatus = response.code
                        )
                        delay(attempt * 1000L)
                        return@use
                    }

                    throw NeonAuthException(
                        message = mapAuthError(errorCode, serverMessage, response.code),
                        code = errorCode,
                        httpStatus = response.code
                    )
                }
            } catch (e: NeonAuthException) {
                throw e
            } catch (e: UnknownHostException) {
                lastError = e
                if (attempt == MAX_ATTEMPTS) {
                    throw NeonAuthException(
                        "DNS error: cannot resolve Neon Auth host. Check internet or switch Wi-Fi/mobile data.",
                        cause = e
                    )
                }
                delay(attempt * 1000L)
            } catch (e: ConnectException) {
                lastError = e
                if (attempt == MAX_ATTEMPTS) {
                    throw NeonAuthException(
                        "Could not reach Neon Auth server. Check your internet connection.",
                        cause = e
                    )
                }
                delay(attempt * 1000L)
            } catch (e: SocketTimeoutException) {
                lastError = e
                if (!retryOnServerError || attempt == MAX_ATTEMPTS) {
                    throw NeonAuthException(
                        "Connection timed out while contacting Neon Auth. Please retry.",
                        cause = e
                    )
                }
                delay(attempt * 1200L)
            } catch (e: SSLException) {
                throw NeonAuthException(
                    "Secure TLS/SSL connection to Neon Auth failed (${e.localizedMessage ?: "handshake error"}).",
                    cause = e
                )
            } catch (e: IOException) {
                lastError = e
                if (!retryOnServerError || attempt == MAX_ATTEMPTS) {
                    throw NeonAuthException(
                        "Network error connecting to Neon Auth: ${e.localizedMessage ?: "connection interrupted"}",
                        cause = e
                    )
                }
                delay(attempt * 1200L)
            }
        }

        throw NeonAuthException(
            "Could not connect to Neon Auth after $MAX_ATTEMPTS attempts.",
            cause = lastError
        )
    }

    private fun ensureConfigured() {
        if (!isConfigured) {
            throw NeonAuthException(
                "Neon Auth is not configured. Set NEON_AUTH_URL in local.properties and rebuild."
            )
        }
    }

    private fun mapAuthError(code: String?, serverMessage: String?, status: Int): String = when (code) {
        "INVALID_EMAIL_OR_PASSWORD" -> "Invalid email or password."
        "USER_ALREADY_EXISTS", "USER_ALREADY_EXISTS_USE_ANOTHER_EMAIL" ->
            "An account with this email already exists."
        "EMAIL_NOT_VERIFIED" -> "Please verify your email address with the 6-digit code sent to your inbox."
        "INVALID_OTP" -> "Invalid verification code. Please check the email and try again."
        "OTP_EXPIRED" -> "Verification code has expired. Tap Resend Code to get a new one."
        "TOO_MANY_ATTEMPTS" -> "Too many incorrect attempts. Please request a new code."
        "INVALID_ORIGIN", "MISSING_ORIGIN" ->
            "Auth origin rejected ($code). Add $originHeader to Trusted Domains in Neon Console → Settings → Better Auth."
        "PASSWORD_TOO_SHORT" -> "Password must be at least 8 characters."
        "PASSWORD_TOO_LONG" -> "Password is too long."
        "USER_NOT_FOUND" -> "No account found for this email address."
        "TOO_MANY_REQUESTS" -> "Too many requests. Please wait a minute and try again."
        else -> serverMessage?.takeIf { it.isNotBlank() }
            ?: "Authentication request failed (HTTP $status)."
    }
}
