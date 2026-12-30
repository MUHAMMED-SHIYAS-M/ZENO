package com.zeno.assistant.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.zeno.assistant.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

@Serializable
data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val channel: String = "standard",
    val apkUrl: String,
    val releaseNotes: String = "",
    val publishedAt: String = ""
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class Available(val manifest: UpdateManifest) : UpdateUiState
    data class Downloading(val manifest: UpdateManifest, val progressPercent: Int) : UpdateUiState
    data class ReadyToInstall(val manifest: UpdateManifest, val apkFile: File) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

/**
 * Checks a configurable JSON update feed (GitHub Releases raw JSON, HTTPS host, or local dev server)
 * and compares versionCode against BuildConfig.VERSION_CODE.
 *
 * - On `advanced` builds (with REQUEST_INSTALL_PACKAGES): downloads APK directly & launches installer.
 * - On `standard` builds (Play-Protect-safe, zero installer perm): opens the APK URL cleanly in browser.
 */
class AppUpdateManager(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    val currentVersionName: String = BuildConfig.VERSION_NAME
    val currentVersionCode: Int = BuildConfig.VERSION_CODE
    val currentChannel: String = if (BuildConfig.ADVANCED_SERVICES_ENABLED) "advanced" else "standard"

    suspend fun checkForUpdate(manifestUrl: String): UpdateUiState = withContext(Dispatchers.IO) {
        val cleaned = manifestUrl.trim()
        if (cleaned.isEmpty()) {
            return@withContext UpdateUiState.Error("Enter your Update Feed URL in Settings → App Updates.")
                .also { _state.value = it }
        }
        _state.value = UpdateUiState.Checking

        val req = runCatching {
            Request.Builder().url(cleaned).get().build()
        }.getOrElse {
            return@withContext UpdateUiState.Error("Invalid URL: ${it.message}")
                .also { s -> _state.value = s }
        }

        val result = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Server returned HTTP ${resp.code}")
                }
                val raw = resp.body?.string().orEmpty()
                val manifest = json.decodeFromString<UpdateManifest>(raw)
                if (manifest.versionCode > currentVersionCode) {
                    UpdateUiState.Available(manifest)
                } else {
                    UpdateUiState.UpToDate("v$currentVersionName ($currentVersionCode)")
                }
            }
        }.getOrElse { ex ->
            UpdateUiState.Error("Update check failed: ${ex.message ?: "network error"}")
        }

        _state.value = result
        result
    }

    suspend fun downloadAndInstall(manifest: UpdateManifest) = withContext(Dispatchers.IO) {
        // In Play-Protect-safe `standard` build (no REQUEST_INSTALL_PACKAGES), open in browser
        if (!BuildConfig.ADVANCED_SERVICES_ENABLED) {
            withContext(Dispatchers.Main) {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(manifest.apkUrl))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }.onFailure {
                    _state.value = UpdateUiState.Error("Could not open download link: ${it.message}")
                }
            }
            return@withContext
        }

        _state.value = UpdateUiState.Downloading(manifest, 0)
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val apkFile = File(updatesDir, "zeno-v${manifest.versionName}.apk")

        runCatching {
            val req = Request.Builder().url(manifest.apkUrl).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code})")
                val body = resp.body ?: error("Empty response body")
                val total = body.contentLength()
                var readTotal = 0L
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(apkFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            readTotal += read
                            if (total > 0) {
                                val pct = ((readTotal * 100L) / total).toInt().coerceIn(0, 100)
                                _state.value = UpdateUiState.Downloading(manifest, pct)
                            }
                        }
                    }
                }
            }
            _state.value = UpdateUiState.ReadyToInstall(manifest, apkFile)
            withContext(Dispatchers.Main) {
                launchInstaller(apkFile)
            }
        }.onFailure { ex ->
            _state.value = UpdateUiState.Error("Download failed: ${ex.message ?: "unknown error"}")
        }
    }

    fun launchInstaller(apkFile: File) {
        if (BuildConfig.ADVANCED_SERVICES_ENABLED && !context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(installIntent) }.onFailure {
            _state.value = UpdateUiState.Error("Could not launch installer: ${it.message}")
        }
    }

    fun dismiss() {
        _state.value = UpdateUiState.Idle
    }
}
