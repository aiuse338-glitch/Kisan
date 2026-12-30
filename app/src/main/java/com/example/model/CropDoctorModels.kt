package com.example.model

enum class AppLanguage(
    val code: String,
    val nativeLabel: String,
    val geminiLanguageName: String
) {
    KN("kn", "ಕನ್ನಡ", "Kannada (ಕನ್ನಡ)"),
    EN("en", "EN", "English"),
    HI("hi", "हिंदी", "Hindi (हिंदी)");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: EN
    }
}

enum class Severity(val wireValue: String) {
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high");

    companion object {
        fun fromWire(value: String?): Severity = when (value?.trim()?.lowercase()) {
            "high" -> HIGH
            "medium" -> MEDIUM
            else -> LOW
        }
    }
}

data class CropOption(
    val id: String,
    val englishName: String,
    val kannadaName: String,
    val hindiName: String
) {
    fun label(language: AppLanguage): String = when (language) {
        AppLanguage.KN -> kannadaName
        AppLanguage.EN -> englishName
        AppLanguage.HI -> hindiName
    }
}

val SUPPORTED_CROPS: List<CropOption> = listOf(
    CropOption("paddy", "Paddy", "ಭತ್ತ", "धान"),
    CropOption("tomato", "Tomato", "ಟೊಮೆಟೊ", "टमाटर"),
    CropOption("chilli", "Chilli", "ಮೆಣಸಿನಕಾಯಿ", "मिर्च"),
    CropOption("cotton", "Cotton", "ಹತ್ತಿ", "कपास"),
    CropOption("maize", "Maize", "ಮೆಕ್ಕೆಜೋಳ", "मक्का"),
    CropOption("onion", "Onion", "ಈರುಳ್ಳಿ", "प्याज"),
    CropOption("groundnut", "Groundnut", "ಶೇಂಗಾ", "मूँगफली"),
    CropOption("banana", "Banana", "ಬಾಳೆ", "केला"),
    CropOption("sugarcane", "Sugarcane", "ಕಬ್ಬು", "गन्ना"),
    CropOption("arecanut", "Arecanut", "ಅಡಿಕೆ", "सुपारी"),
    CropOption("coffee", "Coffee", "ಕಾಫಿ", "कॉफ़ी"),
    CropOption("coconut", "Coconut", "ತೆಂಗು", "नारियल")
)

data class DiagnosisResult(
    val isPlant: Boolean,
    val crop: String,
    val healthy: Boolean,
    val diseaseName: String,
    val severity: Severity,
    val confidence: Int,
    val symptoms: List<String>,
    val cause: String,
    val organic: String,
    val chemical: String,
    val dose: String,
    val quantity: String,
    val shop: String,
    val price: String,
    val prevention: List<String>,
    val note: String
)

data class ScanHistoryItem(
    val id: Long,
    val title: String,
    val cropLabel: String,
    val isPlant: Boolean,
    val healthy: Boolean,
    val severity: Severity,
    val confidence: Int,
    val photoPath: String,
    val timestampMillis: Long,
    val languageCode: String,
    val diagnosis: DiagnosisResult
)

enum class MainTab {
    SCAN,
    HISTORY,
    GUIDE
}

sealed interface AnalysisUiState {
    data object Idle : AnalysisUiState
    data class Analyzing(val photoPath: String) : AnalysisUiState
    data class Result(
        val scanId: Long?,
        val photoPath: String,
        val diagnosis: DiagnosisResult,
        val language: AppLanguage
    ) : AnalysisUiState
    data class Error(
        val message: String,
        val photoPath: String?,
        val debugDetail: String? = null
    ) : AnalysisUiState
}
