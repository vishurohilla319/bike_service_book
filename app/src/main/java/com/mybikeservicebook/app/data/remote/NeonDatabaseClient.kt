package com.mybikeservicebook.app.data.remote

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.mybikeservicebook.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

class NeonDatabaseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Prefers IPv4 addresses ahead of IPv6 to prevent hang/reset errors on mobile networks
 * where IPv6 routes to AWS us-east-2 poolers intermittently drop TLS handshakes.
 * When carrier/system DNS fails (common intermittently on 5G/mobile data), falls back to
 * DNS-over-HTTPS via direct IPs (1.1.1.1 / 8.8.8.8) and finally to last-known cached IPs.
 */
internal object ResilientNeonDns : Dns {
    private const val CACHE_TTL_MILLIS = 24L * 60L * 60L * 1000L // 24 hours
    private val gson = Gson()
    private val cache = ConcurrentHashMap<String, CachedEntry>()

    private data class CachedEntry(
        val addresses: List<InetAddress>,
        val storedAtMillis: Long
    )

    private val dohClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    override fun lookup(hostname: String): List<InetAddress> {
        val systemError = try {
            val addresses = Dns.SYSTEM.lookup(hostname)
                .sortedBy { if (it is Inet4Address) 0 else 1 }
            if (addresses.isNotEmpty()) {
                cache[hostname] = CachedEntry(addresses, System.currentTimeMillis())
                return addresses
            }
            null
        } catch (e: UnknownHostException) {
            e
        }

        val dohAddresses = resolveViaDoh(hostname)
        if (dohAddresses.isNotEmpty()) {
            cache[hostname] = CachedEntry(dohAddresses, System.currentTimeMillis())
            return dohAddresses
        }

        val cached = cache[hostname]
        if (cached != null && System.currentTimeMillis() - cached.storedAtMillis <= CACHE_TTL_MILLIS) {
            return cached.addresses
        }

        throw systemError ?: UnknownHostException("Unable to resolve host: $hostname")
    }

    private fun resolveViaDoh(hostname: String): List<InetAddress> {
        val encoded = URLEncoder.encode(hostname, "UTF-8")
        val endpoints = listOf(
            "https://1.1.1.1/dns-query?name=$encoded&type=A",
            "https://8.8.8.8/resolve?name=$encoded&type=A"
        )
        for (url in endpoints) {
            val addresses = runCatching { queryDohEndpoint(url, hostname) }.getOrNull()
            if (!addresses.isNullOrEmpty()) return addresses
        }
        return emptyList()
    }

    private fun queryDohEndpoint(url: String, hostname: String): List<InetAddress> {
        val request = Request.Builder()
            .url(url)
            .addHeader("Accept", "application/dns-json")
            .get()
            .build()
        dohClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val body = response.body?.string().orEmpty()
            val root = gson.fromJson(body, JsonObject::class.java) ?: return emptyList()
            if (root.getInt("Status") != 0) return emptyList()
            val answers = root.getAsJsonArray("Answer") ?: return emptyList()
            return answers.mapNotNull { el ->
                val obj = if (el.isJsonObject) el.asJsonObject else return@mapNotNull null
                if (obj.getInt("type") != 1) return@mapNotNull null // IPv4 A record only
                val ip = obj.getStringOrNull("data")?.trim() ?: return@mapNotNull null
                val raw = parseIpv4Literal(ip) ?: return@mapNotNull null
                InetAddress.getByAddress(hostname, raw)
            }
        }
    }

    private fun parseIpv4Literal(ip: String): ByteArray? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        val bytes = ByteArray(4)
        for (i in 0..3) {
            val value = parts[i].toIntOrNull() ?: return null
            if (value !in 0..255) return null
            bytes[i] = value.toByte()
        }
        return bytes
    }
}

object NeonDatabaseClient {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private const val MAX_ATTEMPTS = 3

    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(ResilientNeonDns)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val isConfigured: Boolean
        get() = BuildConfig.NEON_SQL_URL.isNotBlank() && BuildConfig.NEON_CONNECTION_STRING.isNotBlank()

    suspend fun testConnection(): Boolean {
        val rows = query("SELECT 1 AS ok")
        val first = rows.firstOrNull() ?: return false
        return first.getInt("ok") == 1
    }

    suspend fun execute(sql: String, params: List<Any?> = emptyList()) {
        query(sql, params)
    }

    suspend fun query(sql: String, params: List<Any?> = emptyList()): List<JsonObject> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) {
                throw NeonDatabaseException(
                    "Neon DB is not configured. Add NEON_SQL_URL and NEON_CONNECTION_STRING in local.properties and rebuild."
                )
            }

            val payload = JsonObject().apply {
                addProperty("query", sql)
                add("params", JsonArray().apply {
                    params.forEach { param ->
                        when (param) {
                            null -> add(JsonNull.INSTANCE)
                            is Boolean -> add(JsonPrimitive(param))
                            is Number -> add(JsonPrimitive(param))
                            is String -> add(JsonPrimitive(param))
                            else -> add(JsonPrimitive(param.toString()))
                        }
                    }
                })
            }

            val requestBody = gson.toJson(payload).toRequestBody(jsonMediaType)
            var lastError: Throwable? = null

            for (attempt in 1..MAX_ATTEMPTS) {
                val request = Request.Builder()
                    .url(BuildConfig.NEON_SQL_URL)
                    .addHeader("Content-Type", "application/json")
                    .addHeader("Neon-Connection-String", BuildConfig.NEON_CONNECTION_STRING)
                    .post(requestBody)
                    .build()

                try {
                    client.newCall(request).execute().use { response ->
                        val bodyText = response.body?.string().orEmpty()
                        if (response.isSuccessful) {
                            val root = runCatching {
                                gson.fromJson(bodyText, JsonObject::class.java)
                            }.getOrNull() ?: return@withContext emptyList()
                            val rows = root.getAsJsonArray("rows") ?: return@withContext emptyList()
                            return@withContext rows.mapNotNull { el ->
                                if (el.isJsonObject) el.asJsonObject else null
                            }
                        }

                        val errorJson = runCatching {
                            gson.fromJson(bodyText, JsonObject::class.java)
                        }.getOrNull()
                        val serverMessage = errorJson?.get("message")?.takeIf { !it.isJsonNull }?.asString
                        val retryable = response.code in listOf(429, 502, 503, 504) ||
                            (errorJson?.get("neon:retryable")?.takeIf { !it.isJsonNull }?.asBoolean == true)

                        if (retryable && attempt < MAX_ATTEMPTS) {
                            lastError = NeonDatabaseException(
                                serverMessage ?: "Neon database temporarily unavailable (HTTP ${response.code})"
                            )
                            delay(attempt * 1200L)
                            return@use
                        }

                        throw NeonDatabaseException(
                            serverMessage ?: "Neon database request failed (HTTP ${response.code})"
                        )
                    }
                } catch (e: NeonDatabaseException) {
                    throw e
                } catch (e: UnknownHostException) {
                    lastError = e
                    if (attempt == MAX_ATTEMPTS) {
                        throw NeonDatabaseException(
                            "DNS error: cannot resolve Neon database host. Check internet or try switching Wi-Fi/mobile data.",
                            e
                        )
                    }
                    delay(attempt * 1000L)
                } catch (e: SocketTimeoutException) {
                    lastError = e
                    if (attempt == MAX_ATTEMPTS) {
                        throw NeonDatabaseException(
                            "Connection timed out while reaching Neon DB (cold start or slow network). Please retry.",
                            e
                        )
                    }
                    delay(attempt * 1200L)
                } catch (e: SSLException) {
                    throw NeonDatabaseException(
                        "Secure TLS/SSL connection to Neon DB failed (${e.localizedMessage ?: "certificate/handshake error"}).",
                        e
                    )
                } catch (e: IOException) {
                    lastError = e
                    if (attempt == MAX_ATTEMPTS) {
                        throw NeonDatabaseException(
                            "Network error connecting to Neon DB: ${e.localizedMessage ?: "connection interrupted"}",
                            e
                        )
                    }
                    delay(attempt * 1200L)
                }
            }

            throw NeonDatabaseException(
                "Could not connect to Neon database after $MAX_ATTEMPTS attempts.",
                lastError
            )
        }
}

fun JsonObject.getStringOrEmpty(key: String): String {
    val el = get(key) ?: return ""
    return if (el.isJsonNull) "" else el.asString
}

fun JsonObject.getStringOrNull(key: String): String? {
    val el = get(key) ?: return null
    return if (el.isJsonNull) null else el.asString
}

fun JsonObject.getLongOrZero(key: String): Long {
    val el = get(key) ?: return 0L
    if (el.isJsonNull) return 0L
    return runCatching { el.asLong }.getOrElse { el.asString.toLongOrNull() ?: 0L }
}

fun JsonObject.getLongOrNull(key: String): Long? {
    val el = get(key) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asLong }.getOrElse { el.asString.toLongOrNull() }
}

fun JsonObject.getInt(key: String): Int? {
    val el = get(key) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asInt }.getOrElse { el.asString.toIntOrNull() }
}

fun JsonObject.getDoubleOrZero(key: String): Double {
    val el = get(key) ?: return 0.0
    if (el.isJsonNull) return 0.0
    return runCatching { el.asDouble }.getOrElse { el.asString.toDoubleOrNull() ?: 0.0 }
}

fun JsonObject.getBooleanOrDefault(key: String, defaultValue: Boolean): Boolean {
    val el = get(key) ?: return defaultValue
    if (el.isJsonNull) return defaultValue
    return runCatching { el.asBoolean }.getOrElse { defaultValue }
}
