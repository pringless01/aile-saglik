package io.github.pringless01.ailesaglik.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.pringless01.ailesaglik.data.local.FamilyCircleEntity
import io.github.pringless01.ailesaglik.data.local.MeasurementEntity
import io.github.pringless01.ailesaglik.data.model.GlucoseContext
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.data.model.UserProfile
import io.github.pringless01.ailesaglik.ocr.AutoCapturePhase
import io.github.pringless01.ailesaglik.ocr.AutoCaptureTracker
import io.github.pringless01.ailesaglik.ocr.AutoCaptureUiState
import io.github.pringless01.ailesaglik.ocr.DeviceOcrEngine
import io.github.pringless01.ailesaglik.ocr.GrayImage
import io.github.pringless01.ailesaglik.ocr.LcdImagePreprocessor
import io.github.pringless01.ailesaglik.ocr.LcdQualityReport
import io.github.pringless01.ailesaglik.ocr.MeasurementDecisionEngine
import io.github.pringless01.ailesaglik.ocr.OcrConfidence
import io.github.pringless01.ailesaglik.ocr.ParsedMeasurementResult
import io.github.pringless01.ailesaglik.sync.FamilySyncRepository
import io.github.pringless01.ailesaglik.sync.RelayPoolStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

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

    private val autoCaptureTracker = AutoCaptureTracker()
    private val _autoCaptureState = MutableStateFlow(AutoCaptureUiState())
    val autoCaptureState: StateFlow<AutoCaptureUiState> = _autoCaptureState.asStateFlow()

    private val _liveQualityReport = MutableStateFlow<LcdQualityReport?>(null)
    val liveQualityReport: StateFlow<LcdQualityReport?> = _liveQualityReport.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val liveBufferLock = Any()
    private val livePreReadBuffer = ArrayDeque<ParsedMeasurementResult>()
    private val lastLiveAnalyzeMs = AtomicLong(0L)
    private val isLiveFrameRunning = AtomicBoolean(false)

    init {
        viewModelScope.launch {
            repository.ensureIdentity()
            repository.startLiveSession()
        }
        viewModelScope.launch {
            repository.userProfile
                .map { it.autoCaptureEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    _autoCaptureState.value = autoCaptureTracker.setEnabled(enabled)
                }
        }
    }

    fun selectMemberFilter(authorName: String?) {
        _selectedMemberFilter.value = authorName
    }

    fun clearFeedbackMessage() {
        _feedbackMessage.value = null
    }

    fun clearLivePreReads() {
        synchronized(liveBufferLock) {
            livePreReadBuffer.clear()
        }
        _liveQualityReport.value = null
    }

    fun resetCaptureSession() {
        clearLivePreReads()
        _autoCaptureState.value = autoCaptureTracker.reset()
    }

    fun setAutoCaptureEnabled(enabled: Boolean) {
        _autoCaptureState.value = autoCaptureTracker.setEnabled(enabled)
        viewModelScope.launch {
            repository.setAutoCaptureEnabled(enabled)
        }
    }

    fun onLiveFrameAnalyzed(gray: GrayImage, type: MeasurementType) {
        if (_isAnalyzingPhoto.value) return
        if (_autoCaptureState.value.phase == AutoCapturePhase.TRIGGERED) return
        val now = System.currentTimeMillis()
        if (now - lastLiveAnalyzeMs.get() < LIVE_THROTTLE_MS) return
        if (!isLiveFrameRunning.compareAndSet(false, true)) return
        lastLiveAnalyzeMs.set(now)

        viewModelScope.launch(Dispatchers.Default) {
            try {
                val outcome = ocrEngine.recognizeLiveGuideFrame(gray, type)
                _liveQualityReport.value = outcome.quality

                val parsed = outcome.parsed
                if (parsed != null && parsed.confidence != OcrConfidence.LOW) {
                    synchronized(liveBufferLock) {
                        livePreReadBuffer.addLast(parsed)
                        while (livePreReadBuffer.size > MAX_LIVE_SNAPSHOTS) {
                            livePreReadBuffer.removeFirst()
                        }
                    }
                }

                if (!_isAnalyzingPhoto.value) {
                    val nextState = autoCaptureTracker.onFrame(
                        quality = outcome.quality,
                        parsed = parsed,
                        observedIntegers = outcome.observedIntegers,
                        nowMs = System.currentTimeMillis()
                    )
                    if (nextState.phase == AutoCapturePhase.TRIGGERED && nextState.lockedResult != null) {
                        _pendingOcrResult.value = nextState.lockedResult
                    }
                    _autoCaptureState.value = nextState
                }
            } finally {
                isLiveFrameRunning.set(false)
            }
        }
    }

    fun completeFromLockedLiveSnapshotsOrError(
        type: MeasurementType,
        errorMessage: String?,
        onComplete: () -> Unit
    ) {
        val snapshots = consumeLiveSnapshots()
        if (snapshots.isNotEmpty()) {
            val decided = MeasurementDecisionEngine.decideConsensus(
                passResults = snapshots,
                globalRawText = snapshots.joinToString("\n") { it.rawText },
                quality = _liveQualityReport.value,
                type = type
            )
            if (decided.confidence != OcrConfidence.LOW) {
                _pendingOcrResult.value = decided
                onComplete()
                return
            }
        }
        _autoCaptureState.value = autoCaptureTracker.reset()
        if (!errorMessage.isNullOrBlank()) {
            _feedbackMessage.value = errorMessage
        }
    }

    private fun consumeLiveSnapshots(): List<ParsedMeasurementResult> =
        synchronized(liveBufferLock) {
            val copy = livePreReadBuffer.toList()
            livePreReadBuffer.clear()
            copy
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
        previewAspectRatio: Float? = null,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            _isAnalyzingPhoto.value = true
            val snapshots = consumeLiveSnapshots()
            try {
                val parsed = ocrEngine.recognizeFromBitmap(
                    bitmap = bitmap,
                    type = type,
                    cropToGuideBox = cropToGuideBox,
                    previewAspectRatio = previewAspectRatio,
                    liveConsensusSnapshots = snapshots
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
                    cropToGuideBox = false,
                    previewAspectRatio = null,
                    liveConsensusSnapshots = emptyList()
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

    fun deleteAllLocalData(onCleared: () -> Unit) {
        viewModelScope.launch {
            repository.deleteAllLocalData()
            clearLivePreReads()
            _pendingOcrResult.value = null
            _selectedMemberFilter.value = null
            _feedbackMessage.value = null
            onCleared()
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

    companion object {
        private const val LIVE_THROTTLE_MS = 120L
        private const val MAX_LIVE_SNAPSHOTS = 6
    }
}
