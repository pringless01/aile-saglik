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
import io.github.pringless01.ailesaglik.sync.RemoteInviteStatus
import io.github.pringless01.ailesaglik.update.AppUpdateManager
import io.github.pringless01.ailesaglik.update.ReleaseUpdateInfo
import io.github.pringless01.ailesaglik.update.UpdateUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class HealthViewModel(
    private val repository: FamilySyncRepository,
    private val ocrEngine: DeviceOcrEngine,
    private val updateManager: AppUpdateManager? = null
) : ViewModel() {

    val userProfile: StateFlow<UserProfile?> = repository.userProfile.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null
    )

    val allCircles: StateFlow<List<FamilyCircleEntity>> = repository.allCircles.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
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

    private val _idleUpdateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateUiState: StateFlow<UpdateUiState> = updateManager?.state ?: _idleUpdateState.asStateFlow()

    private val _selectedMemberFilter = MutableStateFlow<String?>(null)
    val selectedMemberFilter: StateFlow<String?> = _selectedMemberFilter.asStateFlow()

    private val _selectedDashboardCircleId = MutableStateFlow<String?>(null)
    val selectedDashboardCircleId: StateFlow<String?> = _selectedDashboardCircleId.asStateFlow()

    private val _selectedTypeFilter = MutableStateFlow<MeasurementType?>(null)
    val selectedTypeFilter: StateFlow<MeasurementType?> = _selectedTypeFilter.asStateFlow()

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
        viewModelScope.launch {
            val updater = updateManager ?: return@launch
            val profile = repository.userProfile.first()
            val nowMs = System.currentTimeMillis()
            if (profile.onboardingCompleted && nowMs - profile.lastUpdateCheckEpochMs >= AUTO_UPDATE_CHECK_INTERVAL_MS) {
                repository.setLastUpdateCheckEpochMs(nowMs)
                updater.checkForUpdates(manual = false)
            }
        }
    }

    fun selectMemberFilter(authorName: String?) {
        _selectedMemberFilter.value = authorName
    }

    fun selectDashboardGroupFilter(circleId: String?) {
        _selectedDashboardCircleId.value = circleId
    }

    fun selectTypeFilter(type: MeasurementType?) {
        _selectedTypeFilter.value = type
    }

    fun updateMemberName(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.updateMemberName(clean)
            _feedbackMessage.value = "Adınız güncellendi"
        }
    }

    fun selectCircle(circleId: String) {
        viewModelScope.launch {
            repository.selectActiveCircle(circleId)
        }
    }

    fun checkForUpdatesManual() {
        val updater = updateManager ?: return
        viewModelScope.launch {
            repository.setLastUpdateCheckEpochMs(System.currentTimeMillis())
            updater.checkForUpdates(manual = true)
        }
    }

    fun startUpdateDownload(info: ReleaseUpdateInfo) {
        val updater = updateManager ?: return
        viewModelScope.launch {
            updater.downloadAndInstall(info)
        }
    }

    fun installDownloadedUpdate(info: ReleaseUpdateInfo, apkFile: File) {
        updateManager?.promptInstall(info, apkFile)
    }

    fun openInstallPermissionSettings() {
        updateManager?.openUnknownSourcesSettings()
    }

    fun dismissUpdateBanner(tag: String) {
        viewModelScope.launch {
            repository.setDismissedUpdateTag(tag)
        }
    }

    fun onAppResumed() {
        updateManager?.onAppResumed()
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
        targetCircleIds: List<String>? = null,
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
                note = note,
                targetCircleIds = targetCircleIds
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
            _feedbackMessage.value = "Aile grubu oluşturuldu"
        }
    }

    fun joinCircleFromQr(rawQr: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val result = repository.joinFamilyCircleFromQr(rawQr)
            result.onSuccess { circle ->
                _feedbackMessage.value = "${circle.circleName} grubuna katıldınız"
                onSuccess()
            }.onFailure { err ->
                _feedbackMessage.value = err.message ?: "QR kod okunamadı"
            }
        }
    }

    fun leaveCircle(circleId: String? = null) {
        viewModelScope.launch {
            if (circleId != null && _selectedDashboardCircleId.value == circleId) {
                _selectedDashboardCircleId.value = null
            }
            repository.leaveFamilyCircle(circleId)
            _feedbackMessage.value = "Gruptan ayrıldınız"
        }
    }

    fun deleteAllLocalData(onCleared: () -> Unit) {
        viewModelScope.launch {
            repository.deleteAllLocalData()
            clearLivePreReads()
            _pendingOcrResult.value = null
            _selectedMemberFilter.value = null
            _selectedDashboardCircleId.value = null
            _selectedTypeFilter.value = null
            _feedbackMessage.value = null
            onCleared()
        }
    }

    internal suspend fun offerRemoteInvite(circleId: String, onCode: (String) -> Unit): RemoteInviteStatus =
        repository.offerRemoteInvite(circleId, onCode)

    internal suspend fun joinCircleFromCode(code: String) {
        val circle = repository.joinFamilyCircleFromCode(code)
        _feedbackMessage.value = "${circle.circleName} grubuna katıldınız"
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
        private val ocrEngine: DeviceOcrEngine,
        private val updateManager: AppUpdateManager? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HealthViewModel(repository, ocrEngine, updateManager) as T
        }
    }

    companion object {
        private const val LIVE_THROTTLE_MS = 120L
        private const val MAX_LIVE_SNAPSHOTS = 6
        private const val AUTO_UPDATE_CHECK_INTERVAL_MS = 6L * 3600L * 1000L
    }
}
