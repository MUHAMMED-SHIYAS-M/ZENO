package com.zeno.assistant.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zeno.assistant.BuildConfig
import com.zeno.assistant.core.common.ActivationMode
import com.zeno.assistant.core.common.AiRoutingMode
import com.zeno.assistant.core.common.LanguageMode
import com.zeno.assistant.core.common.PowerProfile
import com.zeno.assistant.core.common.VoiceProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.zenoDataStore: DataStore<Preferences> by preferencesDataStore(name = "zeno_prefs")

data class ZenoSettingsState(
    val aiRoutingMode: AiRoutingMode = AiRoutingMode.HYBRID,
    val activationMode: ActivationMode = ActivationMode.BOTH,
    val powerProfile: PowerProfile = PowerProfile.BALANCED,
    val languageMode: LanguageMode = LanguageMode.AUTO,
    val voiceProfile: VoiceProfile = VoiceProfile.JARVIS,
    val voicePitch: Float = VoiceProfile.JARVIS.defaultPitch,
    val voiceRate: Float = VoiceProfile.JARVIS.defaultRate,
    val preferredTtsVoiceName: String = "",
    val geminiModel: String = "gemini-2.5-flash",
    val hasGeminiKey: Boolean = false,
    val speakReplies: Boolean = true,
    val followUpListening: Boolean = true,
    val privacyRedactCloud: Boolean = true,
    val wakeWordSensitivity: Float = 0.55f,
    val defaultCity: String = "Kochi",
    val updateManifestUrl: String = defaultUpdateUrl,
    val autoCheckUpdates: Boolean = true,
    val usageTier0Count: Int = 0,
    val usageTier1Count: Int = 0,
    val usageTier2Count: Int = 0,
    val denylistedPackages: Set<String> = defaultDenylist
) {
    companion object {
        val defaultUpdateUrl: String = if (BuildConfig.ADVANCED_SERVICES_ENABLED) {
            "https://github.com/MUHAMMED-SHIYAS-M/ZENO/releases/download/latest/version-advanced.json"
        } else {
            "https://github.com/MUHAMMED-SHIYAS-M/ZENO/releases/download/latest/version-standard.json"
        }
        val defaultDenylist = setOf(
            "com.google.android.apps.nbu.paisa.user", // Google Pay
            "com.phonepe.app",
            "net.one97.paytm",
            "com.google.android.apps.authenticator2"
        )
    }
}

class ZenoPreferences(private val context: Context) {
    private object Keys {
        val AI_ROUTING = stringPreferencesKey("ai_routing_mode")
        val ACTIVATION_MODE = stringPreferencesKey("activation_mode")
        val POWER_PROFILE = stringPreferencesKey("power_profile")
        val LANGUAGE_MODE = stringPreferencesKey("language_mode")
        val VOICE_PROFILE = stringPreferencesKey("voice_profile")
        val VOICE_PITCH = floatPreferencesKey("voice_pitch")
        val VOICE_RATE = floatPreferencesKey("voice_rate")
        val PREFERRED_TTS_VOICE = stringPreferencesKey("preferred_tts_voice")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val GEMINI_API_KEY_ENC = stringPreferencesKey("gemini_api_key_enc")
        val SPEAK_REPLIES = booleanPreferencesKey("speak_replies")
        val FOLLOW_UP = booleanPreferencesKey("follow_up_listening")
        val PRIVACY_REDACT = booleanPreferencesKey("privacy_redact_cloud")
        val WAKE_SENSITIVITY = floatPreferencesKey("wake_word_sensitivity")
        val DEFAULT_CITY = stringPreferencesKey("default_city")
        val UPDATE_MANIFEST_URL = stringPreferencesKey("update_manifest_url")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val USAGE_T0 = intPreferencesKey("usage_tier0_count")
        val USAGE_T1 = intPreferencesKey("usage_tier1_count")
        val USAGE_T2 = intPreferencesKey("usage_tier2_count")
        val DENYLIST = stringSetPreferencesKey("denylisted_packages")
    }

    val settingsFlow: Flow<ZenoSettingsState> = context.zenoDataStore.data.map { prefs ->
        ZenoSettingsState(
            aiRoutingMode = enumOrDefault(prefs[Keys.AI_ROUTING], AiRoutingMode.HYBRID),
            activationMode = enumOrDefault(prefs[Keys.ACTIVATION_MODE], ActivationMode.BOTH),
            powerProfile = enumOrDefault(prefs[Keys.POWER_PROFILE], PowerProfile.BALANCED),
            languageMode = enumOrDefault(prefs[Keys.LANGUAGE_MODE], LanguageMode.AUTO),
            voiceProfile = enumOrDefault(prefs[Keys.VOICE_PROFILE], VoiceProfile.JARVIS),
            voicePitch = (prefs[Keys.VOICE_PITCH] ?: VoiceProfile.JARVIS.defaultPitch).coerceIn(0.60f, 1.25f),
            voiceRate = (prefs[Keys.VOICE_RATE] ?: VoiceProfile.JARVIS.defaultRate).coerceIn(0.70f, 1.25f),
            preferredTtsVoiceName = prefs[Keys.PREFERRED_TTS_VOICE].orEmpty(),
            geminiModel = prefs[Keys.GEMINI_MODEL].orEmpty().ifBlank { "gemini-2.5-flash" },
            hasGeminiKey = !prefs[Keys.GEMINI_API_KEY_ENC].isNullOrBlank(),
            speakReplies = prefs[Keys.SPEAK_REPLIES] ?: true,
            followUpListening = prefs[Keys.FOLLOW_UP] ?: true,
            privacyRedactCloud = prefs[Keys.PRIVACY_REDACT] ?: true,
            wakeWordSensitivity = (prefs[Keys.WAKE_SENSITIVITY] ?: 0.55f).coerceIn(0.1f, 0.95f),
            defaultCity = prefs[Keys.DEFAULT_CITY].orEmpty().ifBlank { "Kochi" },
            updateManifestUrl = prefs[Keys.UPDATE_MANIFEST_URL].orEmpty().ifBlank { ZenoSettingsState.defaultUpdateUrl },
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            usageTier0Count = prefs[Keys.USAGE_T0] ?: 0,
            usageTier1Count = prefs[Keys.USAGE_T1] ?: 0,
            usageTier2Count = prefs[Keys.USAGE_T2] ?: 0,
            denylistedPackages = prefs[Keys.DENYLIST] ?: ZenoSettingsState.defaultDenylist
        )
    }

    suspend fun getSnapshot(): ZenoSettingsState = settingsFlow.first()

    suspend fun getGeminiApiKey(): String {
        val encrypted = context.zenoDataStore.data.first()[Keys.GEMINI_API_KEY_ENC].orEmpty()
        return SecureKeyStore.decrypt(encrypted)
    }

    suspend fun setGeminiApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        context.zenoDataStore.edit { prefs ->
            prefs[Keys.GEMINI_API_KEY_ENC] = if (cleaned.isEmpty()) "" else SecureKeyStore.encrypt(cleaned)
        }
    }

    suspend fun setGeminiModel(model: String) {
        context.zenoDataStore.edit { it[Keys.GEMINI_MODEL] = model.trim().ifBlank { "gemini-2.5-flash" } }
    }

    suspend fun setAiRoutingMode(mode: AiRoutingMode) {
        context.zenoDataStore.edit { it[Keys.AI_ROUTING] = mode.name }
    }

    suspend fun setActivationMode(mode: ActivationMode) {
        context.zenoDataStore.edit { it[Keys.ACTIVATION_MODE] = mode.name }
    }

    suspend fun setPowerProfile(profile: PowerProfile) {
        context.zenoDataStore.edit { it[Keys.POWER_PROFILE] = profile.name }
    }

    suspend fun setLanguageMode(mode: LanguageMode) {
        context.zenoDataStore.edit { it[Keys.LANGUAGE_MODE] = mode.name }
    }

    suspend fun setVoiceProfile(profile: VoiceProfile) {
        context.zenoDataStore.edit { prefs ->
            prefs[Keys.VOICE_PROFILE] = profile.name
            if (profile != VoiceProfile.CUSTOM) {
                prefs[Keys.VOICE_PITCH] = profile.defaultPitch
                prefs[Keys.VOICE_RATE] = profile.defaultRate
            }
        }
    }

    suspend fun setVoicePitch(pitch: Float) {
        context.zenoDataStore.edit { prefs ->
            prefs[Keys.VOICE_PITCH] = pitch.coerceIn(0.60f, 1.25f)
            prefs[Keys.VOICE_PROFILE] = VoiceProfile.CUSTOM.name
        }
    }

    suspend fun setVoiceRate(rate: Float) {
        context.zenoDataStore.edit { prefs ->
            prefs[Keys.VOICE_RATE] = rate.coerceIn(0.70f, 1.25f)
            prefs[Keys.VOICE_PROFILE] = VoiceProfile.CUSTOM.name
        }
    }

    suspend fun setPreferredTtsVoiceName(voiceName: String) {
        context.zenoDataStore.edit { it[Keys.PREFERRED_TTS_VOICE] = voiceName }
    }

    suspend fun setSpeakReplies(enabled: Boolean) {
        context.zenoDataStore.edit { it[Keys.SPEAK_REPLIES] = enabled }
    }

    suspend fun setFollowUpListening(enabled: Boolean) {
        context.zenoDataStore.edit { it[Keys.FOLLOW_UP] = enabled }
    }

    suspend fun setPrivacyRedactCloud(enabled: Boolean) {
        context.zenoDataStore.edit { it[Keys.PRIVACY_REDACT] = enabled }
    }

    suspend fun setUpdateManifestUrl(url: String) {
        context.zenoDataStore.edit { it[Keys.UPDATE_MANIFEST_URL] = url.trim() }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.zenoDataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setWakeWordSensitivity(value: Float) {
        context.zenoDataStore.edit { it[Keys.WAKE_SENSITIVITY] = value.coerceIn(0.1f, 0.95f) }
    }

    suspend fun setDefaultCity(city: String) {
        context.zenoDataStore.edit { it[Keys.DEFAULT_CITY] = city.trim().ifBlank { "Kochi" } }
    }

    suspend fun incrementTierUsage(tier: com.zeno.assistant.core.common.AiTier) {
        context.zenoDataStore.edit { prefs ->
            when (tier) {
                com.zeno.assistant.core.common.AiTier.TIER0_RULES ->
                    prefs[Keys.USAGE_T0] = (prefs[Keys.USAGE_T0] ?: 0) + 1
                com.zeno.assistant.core.common.AiTier.TIER1_LOCAL_LLM ->
                    prefs[Keys.USAGE_T1] = (prefs[Keys.USAGE_T1] ?: 0) + 1
                com.zeno.assistant.core.common.AiTier.TIER2_CLOUD_GEMINI ->
                    prefs[Keys.USAGE_T2] = (prefs[Keys.USAGE_T2] ?: 0) + 1
                else -> Unit
            }
        }
    }

    suspend fun addDenylistedPackage(pkg: String) {
        val trimmed = pkg.trim()
        if (trimmed.isEmpty()) return
        context.zenoDataStore.edit { prefs ->
            val current = prefs[Keys.DENYLIST] ?: ZenoSettingsState.defaultDenylist
            prefs[Keys.DENYLIST] = current + trimmed
        }
    }

    suspend fun removeDenylistedPackage(pkg: String) {
        context.zenoDataStore.edit { prefs ->
            val current = prefs[Keys.DENYLIST] ?: ZenoSettingsState.defaultDenylist
            prefs[Keys.DENYLIST] = current - pkg
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T {
        if (name.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }
}
