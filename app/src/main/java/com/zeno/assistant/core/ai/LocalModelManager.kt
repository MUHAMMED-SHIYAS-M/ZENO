package com.zeno.assistant.core.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class OfflineModelSpec(
    val id: String,
    val name: String,
    val fileName: String,
    val sizeLabel: String,
    val purpose: String,
    val downloadUrl: String
)

data class ModelDownloadState(
    val activeModelId: String? = null,
    val progressPercent: Int = 0,
    val statusMessage: String = "Ready"
)

/**
 * Phase 5: Manages downloadable offline AI weights (GGUF LLMs & Sherpa/Whisper STT packs)
 * stored outside the APK in app-private external files so APK stays slim.
 */
class LocalModelManager(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val modelsDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "zeno_models").apply { mkdirs() }

    private val _installedFiles = MutableStateFlow<Set<String>>(emptySet())
    val installedFiles: StateFlow<Set<String>> = _installedFiles.asStateFlow()

    private val _downloadState = MutableStateFlow(ModelDownloadState())
    val downloadState: StateFlow<ModelDownloadState> = _downloadState.asStateFlow()

    val catalog: List<OfflineModelSpec> = listOf(
        OfflineModelSpec(
            id = "qwen25-1.5b",
            name = "Qwen 2.5 1.5B Instruct (Q4_K_M)",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            sizeLabel = "~1.0 GB",
            purpose = "Recommended 6–8 GB RAM · Offline reasoning & tool calling",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf"
        ),
        OfflineModelSpec(
            id = "gemma3-1b",
            name = "Gemma 3 1B Instruct (Q4_K_M)",
            fileName = "gemma-3-1b-it-Q4_K_M.gguf",
            sizeLabel = "~720 MB",
            purpose = "Compact offline Q&A & summarization",
            downloadUrl = "https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/resolve/main/gemma-3-1b-it-Q4_K_M.gguf"
        ),
        OfflineModelSpec(
            id = "whisper-tiny",
            name = "Whisper Tiny (Offline STT)",
            fileName = "ggml-tiny.bin",
            sizeLabel = "~75 MB",
            purpose = "Fast offline voice transcription fallback",
            downloadUrl = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny.bin"
        )
    )

    init {
        refreshInstalled()
    }

    fun refreshInstalled() {
        _installedFiles.value = modelsDir.listFiles()
            ?.filter { it.isFile && it.length() > 1024 }
            ?.map { it.name }
            ?.toSet()
            .orEmpty()
    }

    fun totalStorageMb(): Long =
        (modelsDir.listFiles()?.sumOf { it.length() } ?: 0L) / (1024 * 1024)

    suspend fun download(spec: OfflineModelSpec) = withContext(Dispatchers.IO) {
        val target = File(modelsDir, spec.fileName)
        _downloadState.value = ModelDownloadState(spec.id, 0, "Connecting to host…")
        runCatching {
            val req = Request.Builder().url(spec.downloadUrl).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body ?: error("Empty response")
                val total = body.contentLength()
                var done = 0L
                val buf = ByteArray(32 * 1024)
                body.byteStream().use { input ->
                    FileOutputStream(target).use { out ->
                        while (true) {
                            val r = input.read(buf)
                            if (r == -1) break
                            out.write(buf, 0, r)
                            done += r
                            if (total > 0) {
                                val pct = ((done * 100L) / total).toInt().coerceIn(0, 100)
                                _downloadState.value = ModelDownloadState(
                                    spec.id, pct, "Downloading ${spec.name}… $pct%"
                                )
                            }
                        }
                    }
                }
            }
            refreshInstalled()
            _downloadState.value = ModelDownloadState(null, 100, "Downloaded ${spec.name}.")
        }.onFailure { ex ->
            target.delete()
            _downloadState.value = ModelDownloadState(null, 0, "Download failed: ${ex.message}")
        }
    }

    fun delete(spec: OfflineModelSpec) {
        File(modelsDir, spec.fileName).delete()
        refreshInstalled()
        _downloadState.value = ModelDownloadState(null, 0, "Removed ${spec.name}.")
    }
}
