package io.github.pringless01.ailesaglik.sync

import android.content.Context
import android.util.Log
import androidx.work.WorkManager
import io.github.pringless01.ailesaglik.data.local.FamilyCircleEntity
import io.github.pringless01.ailesaglik.data.local.HealthDao
import io.github.pringless01.ailesaglik.data.local.MeasurementEntity
import io.github.pringless01.ailesaglik.data.local.UserPreferencesRepository
import io.github.pringless01.ailesaglik.data.model.GlucoseContext
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.data.model.SyncPayloadDto
import io.github.pringless01.ailesaglik.data.model.SyncStatus
import io.github.pringless01.ailesaglik.data.model.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.UUID

class FamilySyncRepository(
    private val context: Context,
    private val healthDao: HealthDao,
    private val prefs: UserPreferencesRepository,
    private val relayPool: NostrRelayPool,
    private val notificationHelper: HealthNotificationHelper,
    private val secretProtector: SecretProtector = NoOpSecretProtector
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var incomingCollectorJob: Job? = null

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val userProfile: Flow<UserProfile> = prefs.userProfile
    val activeCircle: Flow<FamilyCircleEntity?> = healthDao.observeActiveCircle()
    val allMeasurements: Flow<List<MeasurementEntity>> = healthDao.observeAllMeasurements()
    val relayPoolStatus: StateFlow<RelayPoolStatus> = relayPool.poolStatus

    suspend fun ensureIdentity(): Pair<String, String> =
        prefs.ensureKeyPair { NostrProtocol.generateKeyPair() }

    suspend fun completeOnboarding(memberName: String, elderMode: Boolean) {
        ensureIdentity()
        prefs.completeOnboarding(memberName, elderMode)
        SyncWorker.schedulePeriodicSync(context)
    }

    suspend fun setElderMode(enabled: Boolean) {
        prefs.setElderMode(enabled)
    }

    suspend fun setAutoCaptureEnabled(enabled: Boolean) {
        prefs.setAutoCaptureEnabled(enabled)
    }

    suspend fun setLiveSyncEnabled(enabled: Boolean) {
        prefs.setLiveSyncEnabled(enabled)
        val circle = healthDao.getActiveCircle()
        if (enabled && circle != null) {
            FamilySyncService.start(context)
        } else {
            FamilySyncService.stop(context)
        }
    }

    suspend fun saveLocalMeasurement(
        type: MeasurementType,
        systolic: Int? = null,
        diastolic: Int? = null,
        pulse: Int? = null,
        glucoseMgDl: Int? = null,
        glucoseContext: GlucoseContext? = null,
        note: String? = null
    ): MeasurementEntity {
        val (_, pubKey) = ensureIdentity()
        val profile = prefs.getProfileSnapshot()
        val circle = healthDao.getActiveCircle()
        val authorName = profile.memberName.ifBlank { "Üye" }

        val entity = MeasurementEntity(
            id = UUID.randomUUID().toString(),
            circleId = circle?.circleId.orEmpty(),
            authorPubKey = pubKey,
            authorName = authorName,
            type = type,
            systolic = systolic,
            diastolic = diastolic,
            pulse = pulse,
            glucoseMgDl = glucoseMgDl,
            glucoseContext = glucoseContext,
            timestampMillis = System.currentTimeMillis(),
            note = note?.trim()?.takeIf { it.isNotEmpty() },
            syncStatus = if (circle != null) SyncStatus.PENDING else SyncStatus.PENDING
        )

        healthDao.upsertMeasurement(entity)

        if (circle != null) {
            scope.launch {
                val pushed = pushSingleMeasurement(entity, circle)
                if (!pushed) {
                    SyncWorker.enqueueImmediateSync(context)
                }
            }
        }
        return entity
    }

    suspend fun deleteMeasurement(id: String) {
        healthDao.deleteMeasurement(id)
    }

    suspend fun createFamilyCircle(circleName: String): FamilyCircleEntity {
        ensureIdentity()
        val circle = FamilyCircleEntity(
            circleId = CircleCrypto.generateCircleId(),
            circleName = circleName.trim().ifBlank { "Ailem" },
            sharedKeyBase64 = secretProtector.protect(CircleCrypto.generateSharedKeyBase64()),
            relaysCsv = FamilyCircleEntity.DEFAULT_NOSTR_RELAYS.joinToString(","),
            createdAtMillis = System.currentTimeMillis()
        )
        healthDao.clearCircles()
        healthDao.upsertCircle(circle)
        healthDao.assignLocalMeasurementsToCircle(circle.circleId)

        startLiveSession()
        val profile = prefs.getProfileSnapshot()
        if (profile.liveSyncEnabled) {
            FamilySyncService.start(context)
        }
        SyncWorker.schedulePeriodicSync(context)
        scope.launch { pushPendingMeasurements(circle) }
        return circle
    }

    suspend fun joinFamilyCircleFromQr(rawQr: String): Result<FamilyCircleEntity> {
        val invite = CircleCrypto.parseInviteUri(rawQr)
            ?: return Result.failure(IllegalArgumentException("Geçersiz Aile Çemberi QR kodu"))

        ensureIdentity()
        val circle = FamilyCircleEntity(
            circleId = invite.circleId,
            circleName = invite.circleName,
            sharedKeyBase64 = secretProtector.protect(invite.sharedKeyBase64),
            relaysCsv = invite.relays.joinToString(","),
            createdAtMillis = System.currentTimeMillis()
        )
        healthDao.clearCircles()
        healthDao.upsertCircle(circle)
        healthDao.assignLocalMeasurementsToCircle(circle.circleId)

        startLiveSession(pullFullHistory = true)
        val profile = prefs.getProfileSnapshot()
        if (profile.liveSyncEnabled) {
            FamilySyncService.start(context)
        }
        SyncWorker.schedulePeriodicSync(context)
        scope.launch { pushPendingMeasurements(circle) }
        return Result.success(circle)
    }

    suspend fun leaveFamilyCircle() {
        stopLiveSession()
        FamilySyncService.stop(context)
        healthDao.clearCircles()
    }

    suspend fun deleteAllLocalData() {
        stopLiveSession()
        FamilySyncService.stop(context)
        WorkManager.getInstance(context).cancelAllWork()
        healthDao.clearAllMeasurements()
        healthDao.clearCircles()
        prefs.clearAllPreferences()
    }

    fun buildInviteUri(circle: FamilyCircleEntity): String =
        CircleCrypto.buildInviteUri(
            CircleInvite(
                circleId = circle.circleId,
                circleName = circle.circleName,
                sharedKeyBase64 = secretProtector.unprotect(circle.sharedKeyBase64),
                relays = circle.relayList()
            )
        )

    suspend fun startLiveSession(pullFullHistory: Boolean = false) {
        val circle = healthDao.getActiveCircle() ?: return
        ensureIdentity()

        val profile = prefs.getProfileSnapshot()
        val topicTag = CircleCrypto.circleTopicTag(circle.circleId)
        val sinceSec = if (pullFullHistory || profile.lastSyncEpochSec <= 0L) {
            // Pull last 30 days on fresh join
            (System.currentTimeMillis() / 1000L) - (30L * 24L * 3600L)
        } else {
            (profile.lastSyncEpochSec - 120L).coerceAtLeast(0L)
        }

        ensureIncomingCollector(circle)
        relayPool.connectAndSubscribe(
            relays = circle.relayList(),
            topicTag = topicTag,
            sinceEpochSec = sinceSec
        )
    }

    fun stopLiveSession() {
        incomingCollectorJob?.cancel()
        incomingCollectorJob = null
        relayPool.disconnect()
    }

    suspend fun syncOnceNow(notifyNewIncoming: Boolean = true): Boolean {
        val circle = healthDao.getActiveCircle() ?: return true
        val (_, myPubKey) = ensureIdentity()
        val profile = prefs.getProfileSnapshot()

        pushPendingMeasurements(circle)

        val topicTag = CircleCrypto.circleTopicTag(circle.circleId)
        val sinceSec = if (profile.lastSyncEpochSec > 0L) {
            (profile.lastSyncEpochSec - 120L).coerceAtLeast(0L)
        } else {
            (System.currentTimeMillis() / 1000L) - (30L * 24L * 3600L)
        }

        val events = relayPool.fetchOnce(
            relays = circle.relayList(),
            topicTag = topicTag,
            sinceEpochSec = sinceSec
        )

        var maxCreated = profile.lastSyncEpochSec
        for (event in events) {
            if (event.createdAt > maxCreated) maxCreated = event.createdAt
            handleDecryptedEvent(
                event = event,
                circle = circle,
                myPubKey = myPubKey,
                shouldNotify = notifyNewIncoming && profile.lastSyncEpochSec > 0L
            )
        }

        if (maxCreated > profile.lastSyncEpochSec) {
            prefs.updateLastSyncEpochSec(maxCreated)
        } else if (profile.lastSyncEpochSec == 0L) {
            prefs.updateLastSyncEpochSec(System.currentTimeMillis() / 1000L)
        }
        return true
    }

    private fun ensureIncomingCollector(circle: FamilyCircleEntity) {
        incomingCollectorJob?.cancel()
        incomingCollectorJob = scope.launch {
            val (_, myPubKey) = ensureIdentity()
            relayPool.incomingEvents.collect { incoming ->
                val currentCircle = healthDao.getActiveCircle() ?: circle
                val profile = prefs.getProfileSnapshot()
                val shouldNotify = incoming.isAfterEose ||
                    (profile.lastSyncEpochSec > 0L && incoming.event.createdAt > profile.lastSyncEpochSec)

                handleDecryptedEvent(
                    event = incoming.event,
                    circle = currentCircle,
                    myPubKey = myPubKey,
                    shouldNotify = shouldNotify
                )
                prefs.updateLastSyncEpochSec(incoming.event.createdAt)
            }
        }
    }

    private suspend fun handleDecryptedEvent(
        event: NostrEvent,
        circle: FamilyCircleEntity,
        myPubKey: String,
        shouldNotify: Boolean
    ) {
        val rawKey = secretProtector.unprotect(circle.sharedKeyBase64)
        if (rawKey.isBlank()) {
            Log.w(TAG, "Cannot decrypt event ${event.id}: family key unavailable")
            return
        }
        val plainJson = runCatching {
            CircleCrypto.decrypt(event.content, rawKey)
        }.onFailure {
            Log.d(TAG, "Ignoring undecryptable event ${event.id}")
        }.getOrNull() ?: return

        val payload = runCatching {
            json.decodeFromString(SyncPayloadDto.serializer(), plainJson)
        }.getOrNull() ?: return

        val entity = MeasurementEntity(
            id = payload.id,
            circleId = circle.circleId,
            authorPubKey = event.pubkey,
            authorName = payload.authorName,
            type = payload.type,
            systolic = payload.systolic,
            diastolic = payload.diastolic,
            pulse = payload.pulse,
            glucoseMgDl = payload.glucoseMgDl,
            glucoseContext = payload.glucoseContext,
            timestampMillis = payload.timestampMillis,
            note = payload.note,
            syncStatus = SyncStatus.SYNCED,
            nostrEventId = event.id
        )

        val rowId = healthDao.insertMeasurementIfAbsent(entity)
        val isNewFromOtherMember = rowId != -1L && event.pubkey != myPubKey
        if (isNewFromOtherMember && shouldNotify) {
            notificationHelper.showMeasurementNotification(entity)
        }
    }

    private suspend fun pushPendingMeasurements(circle: FamilyCircleEntity) {
        val unsynced = healthDao.getUnsyncedMeasurements()
        for (item in unsynced) {
            val withCircle = if (item.circleId.isBlank()) {
                item.copy(circleId = circle.circleId).also { healthDao.upsertMeasurement(it) }
            } else {
                item
            }
            pushSingleMeasurement(withCircle, circle)
        }
    }

    private suspend fun pushSingleMeasurement(
        measurement: MeasurementEntity,
        circle: FamilyCircleEntity
    ): Boolean {
        val (privKey, pubKey) = ensureIdentity()
        val payload = SyncPayloadDto(
            id = measurement.id,
            authorName = measurement.authorName,
            type = measurement.type,
            systolic = measurement.systolic,
            diastolic = measurement.diastolic,
            pulse = measurement.pulse,
            glucoseMgDl = measurement.glucoseMgDl,
            glucoseContext = measurement.glucoseContext,
            timestampMillis = measurement.timestampMillis,
            note = measurement.note
        )
        val rawKey = secretProtector.unprotect(circle.sharedKeyBase64)
        if (rawKey.isBlank()) {
            Log.w(TAG, "Cannot encrypt measurement ${measurement.id}: family key unavailable")
            return false
        }
        val plainJson = json.encodeToString(SyncPayloadDto.serializer(), payload)
        val encrypted = CircleCrypto.encrypt(plainJson, rawKey)
        val topicTag = CircleCrypto.circleTopicTag(circle.circleId)

        val event = NostrProtocol.createSignedEvent(
            privateKeyHex = privKey,
            publicKeyHex = pubKey,
            kind = NostrProtocol.KIND_APP_DATA,
            tags = listOf(
                listOf("d", "m:${measurement.id}"),
                listOf("t", topicTag)
            ),
            content = encrypted,
            createdAtSec = (measurement.timestampMillis / 1000L).coerceAtLeast(1L)
        )

        val accepted = relayPool.publishEvent(event, fallbackRelays = circle.relayList())
        healthDao.updateSyncStatus(
            id = measurement.id,
            status = if (accepted) SyncStatus.SYNCED else SyncStatus.PENDING,
            eventId = if (accepted) event.id else null
        )
        if (accepted) {
            prefs.updateLastSyncEpochSec(event.createdAt)
        }
        return accepted
    }

    companion object {
        private const val TAG = "FamilySyncRepository"
    }
}
