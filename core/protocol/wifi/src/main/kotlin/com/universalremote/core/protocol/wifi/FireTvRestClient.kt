package com.universalremote.core.protocol.wifi

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Local-network HTTPS/REST client for Amazon Fire TV (port 8080 + DIAL wake on 8009).
 * Supports interactive 4-digit on-screen PIN pairing without requiring ADB Debugging.
 */
@Singleton
class FireTvRestClient @Inject constructor() {

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val localTvClient: OkHttpClient by lazy {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }
        OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustAll[0] as X509TrustManager)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    suspend fun wakeRemoteService(host: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("http://$host:8009/apps/FireTVRemote")
            .post("".toRequestBody(null))
            .build()
        runCatching { localTvClient.newCall(req).execute().close() }
    }

    suspend fun requestPinDisplay(host: String, friendlyName: String = "My Remote"): Result<Unit> =
        withContext(Dispatchers.IO) {
            wakeRemoteService(host)
            val body = """{"friendlyName":"${friendlyName.replace("\"", "")}"}""".toRequestBody(jsonMediaType)
            var lastError: Throwable? = null
            // Fire TV's DIAL wake on :8009 can take ~0.5-1.5s to bring up HTTPS on :8080
            repeat(4) { attempt ->
                if (attempt > 0) delay(600)
                val req = Request.Builder()
                    .url("https://$host:8080/v1/FireTV/pin/display")
                    .header("X-Api-Key", FIRE_TV_API_KEY)
                    .header("User-Agent", "okhttp/4.10.0")
                    .post(body)
                    .build()

                val res = runCatching {
                    localTvClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("Fire TV PIN display failed (HTTP ${resp.code})")
                        }
                    }
                }
                if (res.isSuccess) return@withContext res
                lastError = res.exceptionOrNull()
            }
            Result.failure(lastError ?: IllegalStateException("Fire TV PIN display failed"))
        }

    suspend fun verifyPin(host: String, pin: String): Result<String> = withContext(Dispatchers.IO) {
        val body = """{"pin":"${pin.trim()}"}""".toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("https://$host:8080/v1/FireTV/pin/verify")
            .header("X-Api-Key", FIRE_TV_API_KEY)
            .header("User-Agent", "okhttp/4.10.0")
            .post(body)
            .build()

        runCatching {
            localTvClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("PIN verification rejected (HTTP ${resp.code})")
                }
                val token = runCatching {
                    json.parseToJsonElement(text).jsonObject["description"]?.jsonPrimitive?.content
                }.getOrNull()
                token?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Fire TV did not return a client token")
            }
        }
    }

    suspend fun sendAction(host: String, clientToken: String, action: String): Result<Unit> =
        postAction(host, clientToken, "https://$host:8080/v1/FireTV?action=$action", action)

    suspend fun sendMediaAction(host: String, clientToken: String, action: String): Result<Unit> =
        postAction(host, clientToken, "https://$host:8080/v1/media?action=$action", action)

    private suspend fun postAction(
        host: String,
        clientToken: String,
        url: String,
        action: String
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(url)
                .header("X-Api-Key", FIRE_TV_API_KEY)
                .header("X-Client-Token", clientToken)
                .header("User-Agent", "okhttp/4.10.0")
                .post("".toRequestBody(jsonMediaType))
                .build()

            runCatching {
                localTvClient.newCall(req).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403) {
                        throw SecurityException("Fire TV pairing token expired or unauthorized (HTTP ${resp.code})")
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Fire TV action '$action' failed (HTTP ${resp.code})")
                    }
                }
            }
        }

    suspend fun sendText(host: String, clientToken: String, text: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val stateCheck = runCatching {
                val stateReq = Request.Builder()
                    .url("https://$host:8080/v1/FireTV/keyboard")
                    .header("X-Api-Key", FIRE_TV_API_KEY)
                    .header("X-Client-Token", clientToken)
                    .header("User-Agent", "okhttp/4.10.0")
                    .get()
                    .build()
                localTvClient.newCall(stateReq).execute().use { it.body?.string().orEmpty() }
            }.getOrNull()

            if (stateCheck != null && stateCheck.contains("\"state\":\"HIDDEN\"", ignoreCase = true)) {
                return@withContext Result.failure(
                    IllegalStateException("Fire TV on-screen keyboard is closed ($stateCheck). Highlight a search/text box on TV first.")
                )
            }

            val escaped = text.replace("\\", "\\\\").replace("\"", "\\\"")
            val body = """{"text":"$escaped"}""".toRequestBody(jsonMediaType)
            val endpoints = listOf(
                "https://$host:8080/v1/FireTV/keyboard",
                "https://$host:8080/v1/FireTV/text"
            )
            var lastError: Throwable? = null
            for (url in endpoints) {
                val req = Request.Builder()
                    .url(url)
                    .header("X-Api-Key", FIRE_TV_API_KEY)
                    .header("X-Client-Token", clientToken)
                    .header("User-Agent", "okhttp/4.10.0")
                    .post(body)
                    .build()
                val res = runCatching {
                    localTvClient.newCall(req).execute().use { resp ->
                        if (resp.code == 401 || resp.code == 403) {
                            throw SecurityException("Fire TV pairing token expired or unauthorized (HTTP ${resp.code})")
                        }
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("Fire TV text input failed (HTTP ${resp.code})")
                        }
                    }
                }
                if (res.isSuccess) return@withContext res
                lastError = res.exceptionOrNull()
                if (lastError is SecurityException) return@withContext res
            }
            Result.failure(lastError ?: IllegalStateException("Fire TV text input failed"))
        }

    companion object {
        private const val FIRE_TV_API_KEY = "0987654321"
    }
}
