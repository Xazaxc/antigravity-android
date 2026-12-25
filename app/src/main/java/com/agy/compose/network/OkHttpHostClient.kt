package com.agy.compose.network

import android.content.Context
import com.agy.core.CoreRuntimeState
import com.agy.host.HostRpcClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * OkHttp-backed client for Antigravity loopback ConnectRPC queries and
 * GitHub release metadata checks (Xazaxc/antigravity-android).
 */
object OkHttpHostClient {

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private const val SERVICE_PREFIX = "/exa.language_server_pb.LanguageServerService/"

    private val loopbackTrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            if (chain.isEmpty()) throw java.security.cert.CertificateException("Empty loopback cert chain")
            chain[0].checkValidity()
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private val loopbackClient: OkHttpClient by lazy {
        val ssl = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(loopbackTrustManager), SecureRandom())
        }
        OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, loopbackTrustManager)
            .hostnameVerifier { hostname, _ ->
                hostname == "127.0.0.1" || hostname.equals("localhost", ignoreCase = true)
            }
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(3500, TimeUnit.MILLISECONDS)
            .writeTimeout(2500, TimeUnit.MILLISECONDS)
            .build()
    }

    private val publicClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    suspend fun queryHostSnapshot(context: Context): HostRpcClient.HostSnapshot =
        withContext(Dispatchers.IO) {
            HostRpcClient.querySnapshot(context.applicationContext)
        }

    suspend fun pingCoreRpc(): Boolean = withContext(Dispatchers.IO) {
        val port = CoreRuntimeState.httpsPort
        val csrf = CoreRuntimeState.csrfToken ?: return@withContext false
        if (port <= 0 || csrf.isEmpty()) return@withContext false
        runCatching {
            val req = Request.Builder()
                .url("https://127.0.0.1:$port${SERVICE_PREFIX}GetRemoteControlInfo")
                .header("Content-Type", "application/json")
                .header("Connect-Protocol-Version", "1")
                .header("X-Codeium-Csrf-Token", csrf)
                .post("{}".toRequestBody(JSON_MEDIA))
                .build()
            loopbackClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun generatePairingCode(): HostRpcClient.PairingSnapshot =
        withContext(Dispatchers.IO) {
            HostRpcClient.mintPairingSecret()
        }

    data class LatestReleaseInfo(
        val tagName: String,
        val name: String,
        val htmlUrl: String
    )

    suspend fun fetchLatestRelease(): LatestReleaseInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://api.github.com/repos/Xazaxc/antigravity-android/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Antigravity-Android-Compose/2.43.3")
                .get()
                .build()
            publicClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                LatestReleaseInfo(
                    tagName = json.optString("tag_name", ""),
                    name = json.optString("name", ""),
                    htmlUrl = json.optString("html_url", "https://github.com/Xazaxc/antigravity-android/releases/latest")
                )
            }
        }.getOrNull()
    }
}
