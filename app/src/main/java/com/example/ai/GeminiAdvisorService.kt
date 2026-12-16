package com.example.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.camera.ExposureController
import com.example.camera.ExposureTelemetry
import com.example.camera.ShotModifier
import com.example.camera.ShotPresetSpec
import com.example.hardware.CameraCompatibilityEngine
import com.example.hardware.CameraHardwareProfile
import com.example.hardware.CameraRequestedSettings
import com.example.hardware.DeviceCapabilityMatrix
import com.example.video.CinemaProfileId
import com.example.video.ResolvedVideoConfig
import com.example.video.VideoExposureController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.KeyStore
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.roundToInt

/**
 * Android Keystore-backed AES-256-GCM vault for storing the user-supplied Google AI Studio API key.
 * Does not use deprecated EncryptedSharedPreferences, never hardcodes developer keys, and never logs secrets.
 */
class KeystoreApiKeyVault(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun hasKey(): Boolean = !prefs.getString(KEY_CIPHERTEXT, null).isNullOrBlank()

    fun saveApiKey(rawKey: String): Boolean {
        val trimmed = rawKey.trim()
        if (trimmed.length < 10) return false
        return runCatching {
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            prefs.edit().putString(KEY_CIPHERTEXT, encoded).apply()
            true
        }.getOrDefault(false)
    }

    fun loadApiKey(): String? {
        val encoded = prefs.getString(KEY_CIPHERTEXT, null) ?: return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 14) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen < 12 || combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun clearApiKey() {
        prefs.edit().remove(KEY_CIPHERTEXT).apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "vijays_view_gemini_aes_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val PREFS_NAME = "vijays_view_secure_vault"
        private const val KEY_CIPHERTEXT = "gemini_api_key_gcm"
    }
}

@Serializable
data class CoachFallbackSettingsDto(
    val iso: Int = 0,
    @SerialName("shutter_ns")
    val shutterNs: Long = 0L,
    @SerialName("ev_step")
    val evStep: Int = 0,
    @SerialName("focus_diopter")
    val focusDiopter: Float = 0f,
    @SerialName("zoom_ratio")
    val zoomRatio: Float = 1.0f
)

@Serializable
data class GeminiCoachResponseDto(
    val headline: String = "",
    val tips: List<String> = emptyList(),
    @SerialName("fallback_settings")
    val fallbackSettings: CoachFallbackSettingsDto = CoachFallbackSettingsDto()
)

enum class CoachSource(val label: String) {
    GEMINI_FLASH("Gemini 2.5 Flash"),
    OFFLINE_MATH("Offline Math Engine")
}

data class CoachRequestContext(
    val isVideoMode: Boolean,
    val activeShot: ShotPresetSpec? = null,
    val activeModifiers: Set<ShotModifier> = emptySet(),
    val activeVideoConfig: ResolvedVideoConfig? = null,
    val conflictOrProblemSummary: String,
    val currentSettings: CameraRequestedSettings,
    val telemetry: ExposureTelemetry
)

data class CoachAdviceResult(
    val source: CoachSource,
    val problemSummary: String,
    val headline: String,
    val tips: List<String>,
    val validatedSettings: CameraRequestedSettings,
    val recommendedSummary: String
)

data class ApiKeyTestResult(
    val success: Boolean,
    val message: String
)

/**
 * Gemini 2.5 Flash REST AI Photography & Cinematography Coach using OkHttp 4.12.0 + kotlinx.serialization.
 * Never uploads personal photos; sends only minimal hardware/telemetry metadata, validates strict JSON bounds,
 * clamps every recommendation via CameraCompatibilityEngine, and provides a complete offline math fallback.
 */
class GeminiAdvisorService(
    private val context: Context,
    val keyVault: KeystoreApiKeyVault = KeystoreApiKeyVault(context),
    private val compatibilityEngine: CameraCompatibilityEngine = CameraCompatibilityEngine()
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    suspend fun advise(
        matrix: DeviceCapabilityMatrix,
        profile: CameraHardwareProfile,
        requestContext: CoachRequestContext
    ): CoachAdviceResult = withContext(Dispatchers.IO) {
        val apiKey = keyVault.loadApiKey()
        if (apiKey.isNullOrBlank() || !isNetworkAvailable()) {
            return@withContext buildOfflineMathematicalAdvice(matrix, profile, requestContext)
        }

        val prompt = buildMinimalTelemetryPrompt(profile, requestContext)
        val rawJson = callGeminiRestApi(apiKey = apiKey, prompt = prompt)
        if (rawJson != null) {
            val parsed = parseAndClampAdvice(
                rawJson = rawJson,
                matrix = matrix,
                profile = profile,
                requestContext = requestContext
            )
            if (parsed != null) return@withContext parsed
        }

        buildOfflineMathematicalAdvice(matrix, profile, requestContext)
    }

    suspend fun testApiKeyConnection(candidateKey: String? = null): ApiKeyTestResult = withContext(Dispatchers.IO) {
        val keyToTest = candidateKey?.trim()?.takeIf { it.isNotEmpty() } ?: keyVault.loadApiKey()
        if (keyToTest.isNullOrBlank()) {
            return@withContext ApiKeyTestResult(false, "No API key entered or saved")
        }
        if (!isNetworkAvailable()) {
            return@withContext ApiKeyTestResult(false, "Device is offline — offline math coach remains active")
        }

        val probePrompt = """Return strictly {"headline":"Connected","tips":["Ready","Verified","OK"],"fallback_settings":{"iso":100,"shutter_ns":16666667,"ev_step":0,"focus_diopter":0.0,"zoom_ratio":1.0}}"""
        val responseBody = callGeminiRestApi(apiKey = keyToTest, prompt = probePrompt)
        if (responseBody != null) {
            val dto = runCatching { json.decodeFromString<GeminiCoachResponseDto>(responseBody) }.getOrNull()
            if (dto != null && dto.headline.isNotBlank()) {
                return@withContext ApiKeyTestResult(true, "Verified with Gemini 2.5 Flash")
            }
        }
        ApiKeyTestResult(false, "Connection check failed — verify your Google AI Studio key")
    }

    private fun callGeminiRestApi(apiKey: String, prompt: String): String? {
        val payload = buildJsonObject {
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            add(buildJsonObject { put("text", prompt) })
                        }
                    }
                )
            }
            putJsonObject("generationConfig") {
                put("responseMimeType", "application/json")
                put("temperature", 0.25)
                put("maxOutputTokens", 420)
            }
        }

        val body = payload.toString().toRequestBody(JSON_MEDIA_TYPE)
        val request = Request.Builder()
            .url(GEMINI_ENDPOINT)
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(body)
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string() ?: return@use null
                extractCandidateText(raw)
            }
        }.getOrNull()
    }

    private fun extractCandidateText(envelopeJson: String): String? {
        return runCatching {
            val root = json.parseToJsonElement(envelopeJson).jsonObject
            val candidates = root["candidates"]?.jsonArray ?: return null
            val first = candidates.firstOrNull()?.jsonObject ?: return null
            val content = first["content"]?.jsonObject ?: return null
            val parts = content["parts"]?.jsonArray ?: return null
            parts.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.content
        }.getOrNull()
    }

    fun parseAndClampAdvice(
        rawJson: String,
        matrix: DeviceCapabilityMatrix,
        profile: CameraHardwareProfile,
        requestContext: CoachRequestContext
    ): CoachAdviceResult? {
        val dto = runCatching { json.decodeFromString<GeminiCoachResponseDto>(rawJson) }.getOrNull()
            ?: return null

        val headline = dto.headline.trim().take(90)
        if (headline.isBlank()) return null

        val cleanTips = dto.tips
            .map { it.trim().take(150) }
            .filter { it.isNotBlank() }
            .take(3)
        if (cleanTips.isEmpty()) return null

        val validated = sanitizeAndClampSettings(
            dto = dto.fallbackSettings,
            matrix = matrix,
            profile = profile,
            baseSettings = requestContext.currentSettings,
            videoFps = requestContext.activeVideoConfig?.fps
        )

        val paddedTips = if (cleanTips.size == 3) {
            cleanTips
        } else {
            val fallback = buildOfflineMathematicalAdvice(matrix, profile, requestContext).tips
            (cleanTips + fallback).take(3)
        }

        return CoachAdviceResult(
            source = CoachSource.GEMINI_FLASH,
            problemSummary = requestContext.conflictOrProblemSummary,
            headline = headline,
            tips = paddedTips,
            validatedSettings = validated,
            recommendedSummary = formatSettingsSummary(validated)
        )
    }

    fun sanitizeAndClampSettings(
        dto: CoachFallbackSettingsDto,
        matrix: DeviceCapabilityMatrix,
        profile: CameraHardwareProfile,
        baseSettings: CameraRequestedSettings,
        videoFps: Int? = null
    ): CameraRequestedSettings {
        val photo = profile.photoCapabilities
        val isoRange = photo.isoRange.value
        val expRange = photo.exposureTimeRangeNs.value
        val zoomRange = profile.lensProfile.zoomRatioRange.value
        val minFocus = profile.lensProfile.minimumFocusDistanceDiopters.value

        val hasValidManual = photo.canUseManualExposure &&
            dto.iso > 0 &&
            dto.shutterNs > 0L

        val safeIso = if (hasValidManual && isoRange != null) {
            dto.iso.coerceIn(isoRange.min, isoRange.max)
        } else null

        val safeShutterNs = if (hasValidManual && expRange != null) {
            if (videoFps != null) {
                VideoExposureController.clampVideoShutterNs(dto.shutterNs, videoFps, profile)
            } else {
                val maxFrame = photo.maxFrameDurationNs.value
                val ceiling = if (maxFrame != null && maxFrame > expRange.min) minOf(expRange.max, maxFrame) else expRange.max
                dto.shutterNs.coerceIn(expRange.min, ceiling)
            }
        } else null

        val safeFocus = if (dto.focusDiopter.isFinite() && dto.focusDiopter >= 0f && photo.manualFocus.value && minFocus > 0f) {
            dto.focusDiopter.coerceIn(0f, minFocus)
        } else null

        val safeZoom = if (dto.zoomRatio.isFinite() && dto.zoomRatio > 0f) {
            dto.zoomRatio.coerceIn(zoomRange.min, zoomRange.max)
        } else {
            baseSettings.zoomRatio.coerceIn(zoomRange.min, zoomRange.max)
        }

        val evRange = photo.exposureCompensationRange.value
        val safeEv = if (evRange != null && evRange.hasRange) {
            dto.evStep.coerceIn(evRange.min, evRange.max)
        } else 0

        val candidate = baseSettings.copy(
            isManualExposure = safeIso != null && safeShutterNs != null,
            iso = safeIso,
            exposureTimeNs = safeShutterNs,
            exposureCompensationIndex = if (safeIso == null) safeEv else 0,
            isManualFocus = safeFocus != null && baseSettings.isManualFocus,
            focusDistanceDiopters = if (safeFocus != null && baseSettings.isManualFocus) safeFocus else baseSettings.focusDistanceDiopters,
            zoomRatio = safeZoom
        )

        return compatibilityEngine.validate(matrix, candidate).validatedSettings
    }

    /**
     * Full offline mathematical photography & cinematography fallback engine.
     * Applies reciprocal exposure triangle math, 180-degree cinema shutter rule,
     * and hardware ceiling clamping without requiring internet or an API key.
     */
    fun buildOfflineMathematicalAdvice(
        matrix: DeviceCapabilityMatrix,
        profile: CameraHardwareProfile,
        requestContext: CoachRequestContext
    ): CoachAdviceResult {
        val photo = profile.photoCapabilities
        val isoRange = photo.isoRange.value
        val expRange = photo.exposureTimeRangeNs.value
        val maxFrame = photo.maxFrameDurationNs.value
        val evRange = photo.exposureCompensationRange.value
        val zoomRange = profile.lensProfile.zoomRatioRange.value

        val currentIso = requestContext.telemetry.confirmedIso ?: isoRange?.min ?: 100
        val currentExp = requestContext.telemetry.confirmedExposureTimeNs ?: 16_666_667L

        val computedSettings: CameraRequestedSettings
        val headline: String
        val tips: List<String>

        if (requestContext.isVideoMode) {
            val fps = requestContext.activeVideoConfig?.fps ?: 30
            val ideal180Ns = VideoExposureController.clampVideoShutterNs(
                VideoExposureController.ideal180ShutterNs(fps),
                fps,
                profile
            )
            val pair = VideoExposureController.compute180RuleManualExposure(fps, profile, requestContext.telemetry)
            val candidate = if (pair != null) {
                requestContext.currentSettings.copy(
                    isManualExposure = true,
                    iso = pair.first,
                    exposureTimeNs = pair.second,
                    exposureCompensationIndex = 0
                )
            } else {
                requestContext.currentSettings.copy(
                    isManualExposure = false,
                    exposureCompensationIndex = (-1).coerceIn(evRange?.min ?: -4, evRange?.max ?: 4)
                )
            }
            computedSettings = compatibilityEngine.validate(matrix, candidate).validatedSettings
            val shutterLabel = ExposureController.formatShutterSpeed(ideal180Ns)
            headline = "180° Rule tuned for ${fps}fps (${shutterLabel})"
            tips = listOf(
                "Target $shutterLabel shutter (180° angle) for natural ${fps}fps cinema motion cadence.",
                "If highlights clip outdoors at base ISO ${isoRange?.min ?: 50}, add an ND8/ND16 filter rather than speeding up shutter.",
                "Lock exposure and white balance before panning to prevent brightness pumping mid-take."
            )
        } else {
            val shot = requestContext.activeShot
            val targetShutter = when {
                shot?.preferredShutterNs != null -> shot.preferredShutterNs
                ShotModifier.SHUTTER_DRAG in requestContext.activeModifiers -> 100_000_000L
                ShotModifier.HANDHELD in requestContext.activeModifiers -> 16_666_667L
                else -> currentExp
            }

            val candidate = if (photo.canUseManualExposure && isoRange != null && expRange != null) {
                val maxAllowedExp = if (maxFrame != null && maxFrame > expRange.min) minOf(expRange.max, maxFrame) else expRange.max
                val clampedShutter = targetShutter.coerceIn(expRange.min, maxAllowedExp)
                // Reciprocal exposure triangle: ISO_new = ISO_curr * (t_curr / t_new)
                val reciprocalIso = ((currentIso.toDouble() * currentExp.toDouble()) / clampedShutter.toDouble())
                    .roundToInt()
                    .coerceIn(isoRange.min, isoRange.max)
                val targetZoom = (shot?.preferTelephotoZoom ?: requestContext.currentSettings.zoomRatio)
                    .coerceIn(zoomRange.min, zoomRange.max)

                requestContext.currentSettings.copy(
                    isManualExposure = true,
                    iso = shot?.preferredIso?.coerceIn(isoRange.min, isoRange.max) ?: reciprocalIso,
                    exposureTimeNs = clampedShutter,
                    zoomRatio = targetZoom
                )
            } else {
                val evStep = photo.exposureCompensationStep.value ?: 0.333f
                val targetEvIdx = ((shot?.targetEvStops ?: -0.3f) / evStep).roundToInt()
                requestContext.currentSettings.copy(
                    isManualExposure = false,
                    exposureCompensationIndex = if (evRange != null && evRange.hasRange) {
                        targetEvIdx.coerceIn(evRange.min, evRange.max)
                    } else 0
                )
            }

            computedSettings = compatibilityEngine.validate(matrix, candidate).validatedSettings
            val shutterStr = computedSettings.exposureTimeNs?.let { ExposureController.formatShutterSpeed(it) } ?: "Auto"
            headline = if (shot != null) {
                "Clamped ${shot.name} to ${profile.hardwareLevelName} sensor limits"
            } else {
                "Reciprocal exposure balanced (${shutterStr})"
            }
            tips = listOf(
                "Exposure triangle clamped to real sensor limits (ISO ${computedSettings.iso ?: "Auto"}, shutter $shutterStr).",
                shot?.oneLineTip ?: "Brace elbows against your torso or enable 3s timer on a tripod to eliminate micro-shake.",
                if (photo.rawCapture.value) "Enable RAW DNG capture to preserve extra highlight and shadow recovery headroom."
                else "Watch the live RGB histogram and dial -0.3 EV if highlight clipping exceeds 5%."
            )
        }

        return CoachAdviceResult(
            source = CoachSource.OFFLINE_MATH,
            problemSummary = requestContext.conflictOrProblemSummary,
            headline = headline,
            tips = tips,
            validatedSettings = computedSettings,
            recommendedSummary = formatSettingsSummary(computedSettings)
        )
    }

    private fun buildMinimalTelemetryPrompt(
        profile: CameraHardwareProfile,
        ctx: CoachRequestContext
    ): String {
        val photo = profile.photoCapabilities
        val isoRange = photo.isoRange.value
        val expRange = photo.exposureTimeRangeNs.value
        val zoomRange = profile.lensProfile.zoomRatioRange.value
        val modeDesc = if (ctx.isVideoMode) {
            "VIDEO profile=${ctx.activeVideoConfig?.profileId?.title ?: CinemaProfileId.STANDARD_30.title} " +
                "${ctx.activeVideoConfig?.resolutionTier?.label ?: "1080p"} ${ctx.activeVideoConfig?.fps ?: 30}fps"
        } else {
            "PHOTO shot=${ctx.activeShot?.name ?: "Manual/Auto"} modifiers=${ctx.activeModifiers.joinToString(",") { it.label }}"
        }

        return buildString {
            appendLine("You are an expert Android Camera2 photography & cinematography coach.")
            appendLine("Context: $modeDesc")
            appendLine("Conflict/Issue: ${ctx.conflictOrProblemSummary}")
            appendLine(
                "Hardware: level=${profile.hardwareLevelName}, manual=${photo.canUseManualExposure}, " +
                    "isoRange=${isoRange?.min ?: 0}..${isoRange?.max ?: 0}, " +
                    "shutterNs=${expRange?.min ?: 0}..${photo.maxFrameDurationNs.value ?: expRange?.max ?: 0}, " +
                    "zoom=${String.format(Locale.US, "%.1f..%.1f", zoomRange.min, zoomRange.max)}, " +
                    "ois=${profile.stabilizationCapabilities.hasOis.value}, flash=${photo.flashAvailable.value}"
            )
            appendLine(
                "Telemetry: iso=${ctx.telemetry.confirmedIso ?: 0}, " +
                    "shutterNs=${ctx.telemetry.confirmedExposureTimeNs ?: 0}, " +
                    "evStep=${ctx.currentSettings.exposureCompensationIndex}"
            )
            appendLine(
                "Respond ONLY with strict JSON matching: " +
                    """{"headline":String,"tips":[String,String,String],"fallback_settings":{"iso":Int,"shutter_ns":Long,"ev_step":Int,"focus_diopter":Float,"zoom_ratio":Float}}"""
            )
            append("Keep headline under 70 chars and each tip concise, practical, and grounded in the exact hardware limits above.")
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)
    }

    private fun formatSettingsSummary(settings: CameraRequestedSettings): String {
        val parts = buildList {
            if (settings.isManualExposure && settings.iso != null && settings.exposureTimeNs != null) {
                add("ISO ${settings.iso}")
                add(ExposureController.formatShutterSpeed(settings.exposureTimeNs))
            } else {
                add("Auto AE")
                if (settings.exposureCompensationIndex != 0) {
                    add("EV ${if (settings.exposureCompensationIndex > 0) "+" else ""}${settings.exposureCompensationIndex}")
                }
            }
            add(String.format(Locale.US, "%.1fx", settings.zoomRatio))
            if (settings.isManualFocus && settings.focusDistanceDiopters != null) {
                add(String.format(Locale.US, "MF %.1fD", settings.focusDistanceDiopters))
            }
        }
        return parts.joinToString("  ·  ")
    }

    companion object {
        private const val GEMINI_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
        private const val TIMEOUT_SECONDS = 10L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
