package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AppLanguage
import com.example.model.DiagnosisResult
import com.example.model.Severity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "CropDiagnosisService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class DiagnosisFailureReason {
    TIMEOUT,
    NETWORK,
    APP_CHECK,
    EMPTY,
    GENERIC
}

class DiagnosisException(
    val reason: DiagnosisFailureReason,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

class CropDiagnosisService {

    private val diagnosisSchema = Schema.obj(
        properties = mapOf(
            "is_plant" to Schema.boolean(description = "Whether a plant or leaf is clearly visible"),
            "crop" to Schema.string(description = "Detected crop name in the requested language"),
            "healthy" to Schema.boolean(description = "True if no disease or pest is detected"),
            "disease_name" to Schema.string(description = "Most likely disease, pest, or healthy summary"),
            "severity" to Schema.enumeration(
                values = listOf("low", "medium", "high"),
                description = "Severity level"
            ),
            "confidence" to Schema.integer(description = "Confidence score from 0 to 100"),
            "symptoms" to Schema.array(
                items = Schema.string(),
                description = "Short bullet symptoms visible on the leaf"
            ),
            "cause" to Schema.string(description = "Brief cause (fungus, bacteria, virus, pest, deficiency)"),
            "organic" to Schema.string(description = "Practical organic remedy available in India"),
            "chemical" to Schema.string(description = "Recommended chemical product sold in India"),
            "dose" to Schema.string(description = "Mixing dosage per litre of water"),
            "quantity" to Schema.string(description = "Estimated total quantity per acre"),
            "shop" to Schema.string(description = "Where to buy in Karnataka"),
            "price" to Schema.string(description = "Approximate INR price range"),
            "prevention" to Schema.array(
                items = Schema.string(),
                description = "Short practical prevention steps"
            ),
            "note" to Schema.string(description = "One short line reminding this is an AI estimate")
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        temperature = 0.2f
        responseMimeType = "application/json"
        responseSchema = diagnosisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    suspend fun analyzeLeaf(
        bitmap: Bitmap,
        cropEnglishName: String?,
        language: AppLanguage
    ): DiagnosisResult {
        val promptText = buildPrompt(cropEnglishName, language)
        val inputContent = content {
            image(bitmap)
            text(promptText)
        }

        val jsonText = try {
            runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(inputContent).collect { chunk ->
                    val text = chunk.text
                    if (!text.isNullOrEmpty()) {
                        buffer.append(text)
                    }
                }
                buffer.toString()
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Diagnosis timed out after fallback attempt", e)
            throw DiagnosisException(DiagnosisFailureReason.TIMEOUT, "Timed out", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Diagnosis inference failed", e)
            val msg = e.message.orEmpty().lowercase()
            val reason = when {
                "app check" in msg || "403" in msg -> DiagnosisFailureReason.APP_CHECK
                "unable to resolve host" in msg || "network" in msg || "connect" in msg ->
                    DiagnosisFailureReason.NETWORK
                else -> DiagnosisFailureReason.GENERIC
            }
            throw DiagnosisException(reason, e.localizedMessage ?: "Diagnosis failed", e)
        }

        if (jsonText.isBlank()) {
            throw DiagnosisException(DiagnosisFailureReason.EMPTY, "Empty model response")
        }

        return try {
            parseDiagnosisJson(jsonText)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse diagnosis JSON", e)
            throw DiagnosisException(DiagnosisFailureReason.GENERIC, "Invalid diagnosis format", e)
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun buildPrompt(cropEnglishName: String?, language: AppLanguage): String {
        val cropLine = if (!cropEnglishName.isNullOrBlank()) {
            "The farmer says the crop is: $cropEnglishName."
        } else {
            "The farmer did not select a crop name; identify it from the image."
        }
        return """
            You are an expert agronomist for Karnataka, India. Analyse this crop photo carefully.
            $cropLine
            Rules:
            - Identify the crop and the MOST LIKELY disease, pest, or nutrient deficiency from visible symptoms.
            - If the plant looks healthy, set healthy=true, severity="low", and disease_name to a short "no disease detected" line.
            - If there is no plant or leaf in the photo, set is_plant=false, healthy=false, severity="low", and keep other fields short.
            - confidence is an integer 0-100. Be honest: lower it for blurry, distant, or unclear photos.
            - Give remedies actually sold in India. Organic first, then chemical with exact product name, dose per litre of water, and total quantity per acre.
            - shop: type of shop in Karnataka where it is available (Raitha Sampark Kendra, agri input shop, taluk agriculture office).
            - price: realistic INR range (e.g., ₹250–₹400).
            - severity: low, medium, or high.
            - Write ALL text fields in ${language.geminiLanguageName}. Brand/product names may stay in English.
            - Keep every string short, practical, and easy to read for farmers.
            - note: one short line saying it is an AI estimate and to confirm with an agriculture officer.
        """.trimIndent()
    }

    companion object {
        fun parseDiagnosisJson(jsonString: String): DiagnosisResult {
            val obj = JSONObject(jsonString)
            return DiagnosisResult(
                isPlant = obj.optBoolean("is_plant", true),
                crop = obj.optString("crop", ""),
                healthy = obj.optBoolean("healthy", false),
                diseaseName = obj.optString("disease_name", ""),
                severity = Severity.fromWire(obj.optString("severity", "low")),
                confidence = obj.optInt("confidence", 0).coerceIn(0, 100),
                symptoms = obj.optJSONArray("symptoms").toStringList(),
                cause = obj.optString("cause", ""),
                organic = obj.optString("organic", ""),
                chemical = obj.optString("chemical", ""),
                dose = obj.optString("dose", ""),
                quantity = obj.optString("quantity", ""),
                shop = obj.optString("shop", ""),
                price = obj.optString("price", ""),
                prevention = obj.optJSONArray("prevention").toStringList(),
                note = obj.optString("note", "")
            )
        }

        fun serializeDiagnosisJson(result: DiagnosisResult): String {
            val obj = JSONObject()
            obj.put("is_plant", result.isPlant)
            obj.put("crop", result.crop)
            obj.put("healthy", result.healthy)
            obj.put("disease_name", result.diseaseName)
            obj.put("severity", result.severity.wireValue)
            obj.put("confidence", result.confidence)
            obj.put("symptoms", JSONArray(result.symptoms))
            obj.put("cause", result.cause)
            obj.put("organic", result.organic)
            obj.put("chemical", result.chemical)
            obj.put("dose", result.dose)
            obj.put("quantity", result.quantity)
            obj.put("shop", result.shop)
            obj.put("price", result.price)
            obj.put("prevention", JSONArray(result.prevention))
            obj.put("note", result.note)
            return obj.toString()
        }

        private fun JSONArray?.toStringList(): List<String> {
            if (this == null) return emptyList()
            val list = ArrayList<String>(length())
            for (i in 0 until length()) {
                val value = optString(i).trim()
                if (value.isNotEmpty()) list.add(value)
            }
            return list
        }
    }
}
