package com.vijay.view

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Suggested settings returned by the coach, already clamped to the hardware range. */
@Serializable
data class FallbackSettings(
    @SerialName("iso") val iso: Int,
    @SerialName("shutter_ns") val shutterNs: Long,
    @SerialName("ev_step") val evStep: Float,
    @SerialName("focus_diopter") val focusDiopter: Float,
    @SerialName("zoom_ratio") val zoomRatio: Float
)

/** UI-facing advice shown in the Shot Coach bottom sheet. */
data class CoachAdvice(
    val headline: String,
    val tips: List<String>,
    val settings: FallbackSettings,
    val fromAi: Boolean
)

/** Payload posted to the Gemini REST endpoint. */
@Serializable
data class AdvisorPayload(
    @SerialName("device_hardware") val deviceHardware: HardwareProfile,
    @SerialName("selected_shot") val selectedShot: String,
    @SerialName("modifiers") val modifiers: List<String>,
    @SerialName("conflict_reason") val conflictReason: List<String>
)

/**
 * Calls the Gemini REST API for coaching, with a mathematically-computed offline fallback.
 *
 * We deliberately avoid the `com.google.ai.client.generativeai` SDK and talk to the REST
 * endpoint with OkHttp + kotlinx.serialization, requesting STRICT JSON output.
 */
object GeminiAdvisorService {

    private const val ENDPOINT =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    // ---- Gemini REST envelope ----
    @Serializable private data class Part(val text: String)
    @Serializable private data class Content(val parts: List<Part>)
    @Serializable private data class GenConfig(val responseMimeType: String, val temperature: Double)
    @Serializable private data class Envelope(val contents: List<Content>, val generationConfig: GenConfig)

    // ---- Model response (defensive defaults) ----
    @Serializable private data class CoachJson(
        @SerialName("headline") val headline: String = "Adjust and reshoot",
        @SerialName("tips") val tips: List<String> = emptyList(),
        @SerialName("fallback_settings") val fallbackSettings: FallbackSettings? = null
    )

    /**
     * Returns advice for [payload]. Never throws; falls back to the offline heuristic when
     * there's no key, no network, an HTTP error or an unparseable body.
     */
    suspend fun advise(
        apiKey: String?,
        payload: AdvisorPayload,
        profile: HardwareProfile,
        request: ShotRequest
    ): CoachAdvice = withContext(Dispatchers.IO) {
        if (apiKey.isNullOrBlank()) {
            return@withContext heuristic(payload, profile, request)
        }
        try {
            callGemini(apiKey, payload, profile, request) ?: heuristic(payload, profile, request)
        } catch (t: Throwable) {
            heuristic(payload, profile, request)
        }
    }

    private fun callGemini(
        apiKey: String,
        payload: AdvisorPayload,
        profile: HardwareProfile,
        request: ShotRequest
    ): CoachAdvice? {
        val prompt = buildPrompt(payload)
        val envelope = Envelope(
            contents = listOf(Content(listOf(Part(prompt)))),
            generationConfig = GenConfig(responseMimeType = "application/json", temperature = 0.4)
        )
        val body = json.encodeToString(Envelope.serializer(), envelope)
            .toRequestBody("application/json; charset=utf-8".toMediaType())

        val httpRequest = Request.Builder()
            .url("$ENDPOINT?key=$apiKey")
            .post(body)
            .build()

        client.newCall(httpRequest).execute().use { response ->
            if (!response.isSuccessful) return null
            val text = response.body?.string() ?: return null
            val modelText = extractModelText(text) ?: return null
            val parsed = json.decodeFromString(CoachJson.serializer(), modelText)
            val settings = parsed.fallbackSettings ?: return null
            return CoachAdvice(
                headline = parsed.headline.take(60).ifBlank { "Shot Coach" },
                tips = parsed.tips.take(3).ifEmpty { listOf("Hold steady and pinch to zoom.") },
                settings = clamp(settings, profile),
                fromAi = true
            )
        }
    }

    /** Defensively walks candidates[0].content.parts[0].text. */
    private fun extractModelText(raw: String): String? = try {
        val root = json.parseToJsonElement(raw).jsonObject
        root["candidates"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("content")
            ?.jsonObject?.get("parts")
            ?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("text")
            ?.jsonPrimitive?.content
    } catch (t: Throwable) {
        null
    }

    private fun buildPrompt(payload: AdvisorPayload): String {
        val hardware = json.encodeToString(HardwareProfile.serializer(), payload.deviceHardware)
        return buildString {
            appendLine("You are a principal camera engineer coaching a phone photographer.")
            appendLine("Given the device hardware and the shot they picked, return STRICT JSON only.")
            appendLine("Schema: {\"headline\": string(<=6 words), \"tips\": [3 short strings],")
            appendLine("\"fallback_settings\": {\"iso\": int, \"shutter_ns\": int, \"ev_step\": float, \"focus_diopter\": float, \"zoom_ratio\": float}}")
            appendLine("Respect the hardware ISO and exposure-time ranges exactly.")
            appendLine("device_hardware: $hardware")
            appendLine("selected_shot: ${payload.selectedShot}")
            appendLine("modifiers: ${payload.modifiers}")
            appendLine("conflict_reason: ${payload.conflictReason}")
        }
    }

    /** Clamps every value to the hardware ranges so the live session never receives junk. */
    fun clamp(settings: FallbackSettings, profile: HardwareProfile): FallbackSettings {
        val iso = settings.iso.coerceIn(profile.isoMin, profile.isoMax)
        val shutter = settings.shutterNs.coerceIn(profile.exposureTimeMinNs, profile.exposureTimeMaxNs)
        val ev = settings.evStep.coerceIn(profile.aeCompMin, profile.aeCompMax)
        val focus = settings.focusDiopter.coerceIn(0f, profile.minFocusDistanceDiopters.coerceAtLeast(0f))
        val zoom = settings.zoomRatio.coerceIn(profile.minZoom, profile.maxZoom)
        return FallbackSettings(iso, shutter, ev, focus, zoom)
    }

    /**
     * Offline heuristic: computes safe settings from the exposure triangle and the
     * reciprocal rule, then clamps to hardware.
     */
    fun heuristic(payload: AdvisorPayload, profile: HardwareProfile, request: ShotRequest): CoachAdvice {
        val tripod = payload.modifiers.contains(Modifier.TRIPOD.label)
        val handheld = payload.modifiers.contains(Modifier.HANDHELD.label)

        // 1. Shutter: honour the preset, else pick a tripod/handheld default.
        val desiredShutter = request.shutterNs
            ?: if (tripod) 1_000_000_000L else 8_333_333L // 1s tripod, 1/120s handheld
        // 2. Reciprocal rule guard for handheld freezes.
        val guarded = if (handheld && !tripod) minOf(desiredShutter, 16_666_667L) else desiredShutter
        val shutter = guarded.coerceIn(profile.exposureTimeMinNs, profile.exposureTimeMaxNs)

        // 3. ISO: long exposures want base ISO; freezes want headroom.
        val defaultIso = when {
            shutter >= 1_000_000_000L -> profile.isoMin
            shutter >= 100_000_000L -> (profile.isoMin * 2).coerceAtMost(profile.isoMax)
            else -> (profile.isoMax / 2).coerceAtLeast(profile.isoMin)
        }
        val iso = (request.iso ?: defaultIso).coerceIn(profile.isoMin, profile.isoMax)

        val settings = clamp(
            FallbackSettings(
                iso = iso,
                shutterNs = shutter,
                evStep = request.ev,
                focusDiopter = request.focusDiopter ?: 0f,
                zoomRatio = request.zoomRatio ?: 1f
            ),
            profile
        )

        val tips = mutableListOf<String>()
        if (payload.conflictReason.isNotEmpty()) {
            tips.add("Hardware limit: ${payload.conflictReason.first()}")
        }
        if (shutter >= 1_000_000_000L) {
            tips.add("Long exposure - plant the phone on something solid.")
        } else if (shutter <= 8_333_333L) {
            tips.add("Fast shutter - brace your elbows and tap to focus.")
        } else {
            tips.add("Use the 3s timer to avoid shake from your thumb.")
        }
        tips.add("Swipe down on the preview to dim, up to brighten.")

        return CoachAdvice(
            headline = if (payload.conflictReason.isEmpty()) "Safe settings ready" else "Adjusted for your hardware",
            tips = tips.take(3),
            settings = settings,
            fromAi = false
        )
    }
}

/** Stores the user's Google AI Studio key in EncryptedSharedPreferences. Never logged. */
object ApiKeyStore {

    private const val FILE = "vijay_secure_prefs"
    private const val KEY = "gemini_api_key"

    private fun prefs(context: Context) = EncryptedSharedPreferences.create(
        context,
        FILE,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun get(context: Context): String? = try {
        prefs(context).getString(KEY, null)?.takeIf { it.isNotBlank() }
    } catch (t: Throwable) {
        null
    }

    fun set(context: Context, key: String) {
        try {
            prefs(context).edit().putString(KEY, key.trim()).apply()
        } catch (t: Throwable) {
            // Ignore storage failures - the app simply runs without a key.
        }
    }

    fun clear(context: Context) {
        try {
            prefs(context).edit().remove(KEY).apply()
        } catch (t: Throwable) {
            // Ignore.
        }
    }
}
