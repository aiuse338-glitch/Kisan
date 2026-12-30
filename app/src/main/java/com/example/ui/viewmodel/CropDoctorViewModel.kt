package com.example.ui.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.DiagnosisException
import com.example.data.ai.DiagnosisFailureReason
import com.example.data.repository.CropDoctorRepository
import com.example.model.AnalysisUiState
import com.example.model.AppLanguage
import com.example.model.MainTab
import com.example.model.SUPPORTED_CROPS
import com.example.model.ScanHistoryItem
import com.example.model.copyFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "CropDoctorViewModel"

class CropDoctorViewModel(
    private val repository: CropDoctorRepository
) : ViewModel() {

    val language: StateFlow<AppLanguage> = repository.languageFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppLanguage.EN)

    val historyItems: StateFlow<List<ScanHistoryItem>> = repository.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedCropId = MutableStateFlow<String?>(null)
    val selectedCropId: StateFlow<String?> = _selectedCropId.asStateFlow()

    private val _activeTab = MutableStateFlow(MainTab.SCAN)
    val activeTab: StateFlow<MainTab> = _activeTab.asStateFlow()

    private val _analysisState = MutableStateFlow<AnalysisUiState>(AnalysisUiState.Idle)
    val analysisState: StateFlow<AnalysisUiState> = _analysisState.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private var activeAnalysisJob: Job? = null

    fun selectLanguage(newLanguage: AppLanguage) {
        viewModelScope.launch {
            repository.setLanguage(newLanguage)
        }
    }

    fun selectCrop(cropId: String?) {
        _selectedCropId.value = if (_selectedCropId.value == cropId) null else cropId
    }

    fun selectTab(tab: MainTab) {
        _activeTab.value = tab
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun showCameraPermissionMessage() {
        _bannerMessage.value = copyFor(language.value).cameraPermissionDenied
    }

    fun showBannerMessage(message: String) {
        _bannerMessage.value = message
    }

    fun onPhotoSelected(uri: Uri) {
        activeAnalysisJob?.cancel()
        _bannerMessage.value = null
        val currentLang = language.value
        val copy = copyFor(currentLang)
        val cropName = _selectedCropId.value?.let { id ->
            SUPPORTED_CROPS.firstOrNull { it.id == id }?.englishName
        }

        activeAnalysisJob = viewModelScope.launch {
            var savedPath: String? = null
            try {
                savedPath = repository.prepareScanPhoto(uri)
                _analysisState.value = AnalysisUiState.Analyzing(photoPath = savedPath)

                val saved = repository.analyzeAndSave(
                    photoPath = savedPath,
                    cropEnglishName = cropName,
                    language = currentLang
                )
                _analysisState.value = AnalysisUiState.Result(
                    scanId = saved.scanId,
                    photoPath = saved.photoPath,
                    diagnosis = saved.diagnosis,
                    language = currentLang
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: DiagnosisException) {
                Log.e(TAG, "Diagnosis error: ${e.reason}", e)
                val userMessage = when (e.reason) {
                    DiagnosisFailureReason.TIMEOUT -> copy.errorTimeout
                    DiagnosisFailureReason.NETWORK -> copy.errorNetwork
                    DiagnosisFailureReason.APP_CHECK -> copy.errorAppCheck
                    DiagnosisFailureReason.EMPTY -> copy.errorEmptyResponse
                    DiagnosisFailureReason.GENERIC -> copy.errorGeneric
                }
                _analysisState.value = AnalysisUiState.Error(
                    message = userMessage,
                    photoPath = savedPath,
                    debugDetail = e.detail
                )
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected photo/analysis error", e)
                _analysisState.value = AnalysisUiState.Error(
                    message = copy.errorGeneric,
                    photoPath = savedPath,
                    debugDetail = "${e.javaClass.simpleName}: ${e.message.orEmpty()}"
                )
            }
        }
    }

    fun retryLastPhoto(photoPath: String) {
        activeAnalysisJob?.cancel()
        _bannerMessage.value = null
        val currentLang = language.value
        val copy = copyFor(currentLang)
        val cropName = _selectedCropId.value?.let { id ->
            SUPPORTED_CROPS.firstOrNull { it.id == id }?.englishName
        }

        activeAnalysisJob = viewModelScope.launch {
            _analysisState.value = AnalysisUiState.Analyzing(photoPath = photoPath)
            try {
                val saved = repository.analyzeAndSave(
                    photoPath = photoPath,
                    cropEnglishName = cropName,
                    language = currentLang
                )
                _analysisState.value = AnalysisUiState.Result(
                    scanId = saved.scanId,
                    photoPath = saved.photoPath,
                    diagnosis = saved.diagnosis,
                    language = currentLang
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: DiagnosisException) {
                Log.e(TAG, "Retry diagnosis error: ${e.reason}", e)
                val userMessage = when (e.reason) {
                    DiagnosisFailureReason.TIMEOUT -> copy.errorTimeout
                    DiagnosisFailureReason.NETWORK -> copy.errorNetwork
                    DiagnosisFailureReason.APP_CHECK -> copy.errorAppCheck
                    DiagnosisFailureReason.EMPTY -> copy.errorEmptyResponse
                    DiagnosisFailureReason.GENERIC -> copy.errorGeneric
                }
                _analysisState.value = AnalysisUiState.Error(
                    message = userMessage,
                    photoPath = photoPath,
                    debugDetail = e.detail
                )
            } catch (e: Exception) {
                Log.e(TAG, "Retry unexpected error", e)
                _analysisState.value = AnalysisUiState.Error(
                    message = copy.errorGeneric,
                    photoPath = photoPath,
                    debugDetail = "${e.javaClass.simpleName}: ${e.message.orEmpty()}"
                )
            }
        }
    }

    fun cancelAnalysis() {
        activeAnalysisJob?.cancel()
        activeAnalysisJob = null
        _analysisState.value = AnalysisUiState.Idle
    }

    fun dismissAnalysisOverlay() {
        activeAnalysisJob?.cancel()
        activeAnalysisJob = null
        _analysisState.value = AnalysisUiState.Idle
    }

    fun openHistoryItem(item: ScanHistoryItem) {
        _analysisState.value = AnalysisUiState.Result(
            scanId = item.id,
            photoPath = item.photoPath,
            diagnosis = item.diagnosis,
            language = AppLanguage.fromCode(item.languageCode)
        )
    }

    fun deleteHistoryItem(item: ScanHistoryItem) {
        viewModelScope.launch {
            repository.deleteScan(item)
            val current = _analysisState.value
            if (current is AnalysisUiState.Result && current.scanId == item.id) {
                _analysisState.value = AnalysisUiState.Idle
            }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.clearAllHistory()
        }
    }

    class Factory(
        private val repository: CropDoctorRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CropDoctorViewModel(repository) as T
        }
    }
}
