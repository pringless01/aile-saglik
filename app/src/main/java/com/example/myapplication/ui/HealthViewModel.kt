package com.example.myapplication.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.local.FamilyCircleEntity
import com.example.myapplication.data.local.MeasurementEntity
import com.example.myapplication.data.model.GlucoseContext
import com.example.myapplication.data.model.MeasurementType
import com.example.myapplication.data.model.UserProfile
import com.example.myapplication.ocr.DeviceOcrEngine
import com.example.myapplication.ocr.LcdImagePreprocessor
import com.example.myapplication.ocr.OcrConfidence
import com.example.myapplication.ocr.ParsedMeasurementResult
import com.example.myapplication.sync.FamilySyncRepository
import com.example.myapplication.sync.RelayPoolStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HealthViewModel(
    private val repository: FamilySyncRepository,
    private val ocrEngine: DeviceOcrEngine
) : ViewModel() {

    val userProfile: StateFlow<UserProfile?> = repository.userProfile.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null
    )

    val activeCircle: StateFlow<FamilyCircleEntity?> = repository.activeCircle.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null
    )

    val measurements: StateFlow<List<MeasurementEntity>> = repository.allMeasurements.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val relayPoolStatus: StateFlow<RelayPoolStatus> = repository.relayPoolStatus

    private val _selectedMemberFilter = MutableStateFlow<String?>(null)
    val selectedMemberFilter: StateFlow<String?> = _selectedMemberFilter.asStateFlow()

    private val _pendingOcrResult = MutableStateFlow<ParsedMeasurementResult?>(null)
    val pendingOcrResult: StateFlow<ParsedMeasurementResult?> = _pendingOcrResult.asStateFlow()

    private val _isAnalyzingPhoto = MutableStateFlow(false)
    val isAnalyzingPhoto: StateFlow<Boolean> = _isAnalyzingPhoto.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureIdentity()
            repository.startLiveSession()
        }
    }

    fun selectMemberFilter(authorName: String?) {
        _selectedMemberFilter.value = authorName
    }

    fun clearFeedbackMessage() {
        _feedbackMessage.value = null
    }

    fun completeOnboarding(memberName: String, elderMode: Boolean) {
        viewModelScope.launch {
            repository.completeOnboarding(memberName, elderMode)
        }
    }

    fun setElderMode(enabled: Boolean) {
        viewModelScope.launch {
            repository.setElderMode(enabled)
        }
    }

    fun setLiveSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setLiveSyncEnabled(enabled)
        }
    }

    fun analyzeBitmap(
        bitmap: Bitmap,
        type: MeasurementType,
        cropToGuideBox: Boolean,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            _isAnalyzingPhoto.value = true
            try {
                val parsed = ocrEngine.recognizeFromBitmap(
                    bitmap = bitmap,
                    type = type,
                    cropToGuideBox = cropToGuideBox
                )
                _pendingOcrResult.value = parsed
                onComplete()
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
                _isAnalyzingPhoto.value = false
            }
        }
    }

    fun analyzeGalleryUri(
        contentResolver: ContentResolver,
        uri: Uri,
        type: MeasurementType,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            _isAnalyzingPhoto.value = true
            val bitmap = withContext(Dispatchers.IO) {
                LcdImagePreprocessor.decodeDownsampledBitmap(contentResolver, uri)
            }
            if (bitmap == null) {
                _isAnalyzingPhoto.value = false
                _feedbackMessage.value = "Fotoğraf okunamadı"
                return@launch
            }
            try {
                val parsed = ocrEngine.recognizeFromBitmap(
                    bitmap = bitmap,
                    type = type,
                    cropToGuideBox = false
                )
                _pendingOcrResult.value = parsed
                onComplete()
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
                _isAnalyzingPhoto.value = false
            }
        }
    }

    fun prepareManualEntry(type: MeasurementType) {
        _pendingOcrResult.value = ParsedMeasurementResult(
            type = type,
            confidence = OcrConfidence.LOW
        )
    }

    fun saveMeasurement(
        type: MeasurementType,
        systolic: Int? = null,
        diastolic: Int? = null,
        pulse: Int? = null,
        glucoseMgDl: Int? = null,
        glucoseContext: GlucoseContext? = null,
        note: String? = null,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            repository.saveLocalMeasurement(
                type = type,
                systolic = systolic,
                diastolic = diastolic,
                pulse = pulse,
                glucoseMgDl = glucoseMgDl,
                glucoseContext = glucoseContext,
                note = note
            )
            _pendingOcrResult.value = null
            _feedbackMessage.value = "Ölçüm kaydedildi"
            onSaved()
        }
    }

    fun deleteMeasurement(id: String) {
        viewModelScope.launch {
            repository.deleteMeasurement(id)
        }
    }

    fun createCircle(circleName: String) {
        viewModelScope.launch {
            repository.createFamilyCircle(circleName)
            _feedbackMessage.value = "Aile çemberi oluşturuldu"
        }
    }

    fun joinCircleFromQr(rawQr: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val result = repository.joinFamilyCircleFromQr(rawQr)
            result.onSuccess { circle ->
                _feedbackMessage.value = "${circle.circleName} çemberine katıldınız"
                onSuccess()
            }.onFailure { err ->
                _feedbackMessage.value = err.message ?: "QR kod okunamadı"
            }
        }
    }

    fun leaveCircle() {
        viewModelScope.launch {
            repository.leaveFamilyCircle()
            _feedbackMessage.value = "Çemberden ayrıldınız"
        }
    }

    fun buildInviteUri(circle: FamilyCircleEntity): String =
        repository.buildInviteUri(circle)

    fun syncNow() {
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                repository.startLiveSession()
                repository.syncOnceNow(notifyNewIncoming = false)
                _feedbackMessage.value = "Eşitleme tamamlandı"
            } finally {
                _isSyncing.value = false
            }
        }
    }

    class Factory(
        private val repository: FamilySyncRepository,
        private val ocrEngine: DeviceOcrEngine
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HealthViewModel(repository, ocrEngine) as T
        }
    }
}
