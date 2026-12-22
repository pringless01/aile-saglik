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
import io.github.pringless01.ailesaglik.reminder.ReminderRules
import io.github.pringless01.ailesaglik.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private val remoteInvite = RemoteCircleInvite()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val userProfile: Flow<UserProfile> = prefs.userProfile
    val allCircles: Flow<List<FamilyCircleEntity>> = healthDao.observeAllCircles()
    val activeCircle: Flow<FamilyCircleEntity?> = combine(allCircles, prefs.userProfile) { circles, profile ->
        circles.firstOrNull { it.circleId == profile.activeCircleId } ?: circles.lastOrNull()
    }
    val allMeasurements: Flow<List<MeasurementEntity>> = healthDao.observeAllMeasurements()
    val relayPoolStatus: StateFlow<RelayPoolStatus> = relayPool.poolStatus

    suspend fun ensureIdentity(): Pair<String, String> =
        prefs.ensureKeyPair { NostrProtocol.generateKeyPair() }

    suspend fun completeOnboarding(memberName: String, elderMode: Boolean) {
        ensureIdentity()
        prefs.completeOnboarding(memberName, elderMode)
    }

    suspend fun setElderMode(enabled: Boolean) {
        prefs.setElderMode(enabled)
    }

    suspend fun updateMemberName(name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) {
            prefs.updateMemberName(clean)
        }
    }

    suspend fun setAutoCaptureEnabled(enabled: Boolean) {
        prefs.setAutoCaptureEnabled(enabled)
    }

    suspend fun setReminder(morning: Boolean, enabled: Boolean, minuteOfDay: Int) {
        prefs.setReminder(morning, enabled, minuteOfDay)
        ReminderScheduler.update(context, morning, enabled, minuteOfDay)
    }

    suspend fun setMissedAlertEnabled(enabled: Boolean) {
        prefs.setMissedAlertEnabled(enabled)
    }

    suspend fun setLastUpdateCheckEpochMs(epochMs: Long) {
        prefs.setLastUpdateCheckEpochMs(epochMs)
    }

    suspend fun setDismissedUpdateTag(tag: String) {
        prefs.setDismissedUpdateTag(tag)
    }

    suspend fun selectActiveCircle(circleId: String) {
        if (healthDao.getCircleById(circleId) != null) {
            prefs.setActiveCircleId(circleId)
        }
    }

    suspend fun setLiveSyncEnabled(enabled: Boolean) {
        prefs.setLiveSyncEnabled(enabled)
        val hasCircles = healthDao.getAllCircles().isNotEmpty()
        if (enabled && hasCircles) {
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
        note: String? = null,
        targetCircleIds: List<String>? = null
    ): MeasurementEntity {
        val (_, pubKey) = ensureIdentity()
        val profile = prefs.getProfileSnapshot()
        val circles = healthDao.getAllCircles()
        val authorName = profile.memberName.ifBlank { "Üye" }
        val nowMillis = System.currentTimeMillis()
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }

        val selectedCircles = when {
            circles.isEmpty() -> emptyList()
            targetCircleIds != null -> {
                val chosen = circles.filter { it.circleId in targetCircleIds }
                if (circles.size > 1 && chosen.isNotEmpty()) {
                    prefs.setPreferredShareCircleIds(chosen.map { it.circleId }.toSet())
                }
                chosen
            }
            else -> listOfNotNull(resolveCurrentActiveCircle(circles, profile))
        }

        if (selectedCircles.isEmpty()) {
            val localOnly = MeasurementEntity(
                id = UUID.randomUUID().toString(),
                circleId = "",
                authorPubKey = pubKey,
                authorName = authorName,
                type = type,
                systolic = systolic,
                diastolic = diastolic,
                pulse = pulse,
                glucoseMgDl = glucoseMgDl,
                glucoseContext = glucoseContext,
                timestampMillis = nowMillis,
                note = cleanNote,
                syncStatus = SyncStatus.PENDING
            )
            healthDao.upsertMeasurement(localOnly)
            return localOnly
        }

        val createdPairs = selectedCircles.map { target ->
            val entity = MeasurementEntity(
                id = UUID.randomUUID().toString(),
                circleId = target.circleId,
                authorPubKey = pubKey,
                authorName = authorName,
                type = type,
                systolic = systolic,
                diastolic = diastolic,
                pulse = pulse,
                glucoseMgDl = glucoseMgDl,
                glucoseContext = glucoseContext,
                timestampMillis = nowMillis,
                note = cleanNote,
                syncStatus = SyncStatus.PENDING
            )
            healthDao.upsertMeasurement(entity)
            entity to target
        }

        scope.launch {
            var anyFailed = false
            for ((entity, target) in createdPairs) {
                val pushed = pushSingleMeasurement(entity, target)
                if (!pushed) anyFailed = true
            }
            if (anyFailed) {
                SyncWorker.enqueueImmediateSync(context)
            }
        }
        return createdPairs.first().first
    }

    suspend fun deleteMeasurement(id: String) {
        healthDao.deleteMeasurement(id)
    }

    suspend fun createFamilyCircle(circleName: String): FamilyCircleEntity {
        ensureIdentity()
        val hadNoCircles = healthDao.getAllCircles().isEmpty()
        val circle = FamilyCircleEntity(
            circleId = CircleCrypto.generateCircleId(),
            circleName = circleName.trim().ifBlank { "Ailem" },
            sharedKeyBase64 = secretProtector.protect(CircleCrypto.generateSharedKeyBase64()),
            relaysCsv = FamilyCircleEntity.DEFAULT_NOSTR_RELAYS.joinToString(","),
            createdAtMillis = System.currentTimeMillis()
        )
        healthDao.upsertCircle(circle)
        prefs.setActiveCircleId(circle.circleId)
        if (hadNoCircles) {
            healthDao.assignLocalMeasurementsToCircle(circle.circleId)
        }

        startLiveSession()
        val profile = prefs.getProfileSnapshot()
        if (profile.liveSyncEnabled) {
            FamilySyncService.start(context)
        }
        SyncWorker.schedulePeriodicSync(context)
        scope.launch { pushPendingMeasurements(healthDao.getAllCircles()) }
        return circle
    }

    suspend fun joinFamilyCircleFromQr(rawQr: String): Result<FamilyCircleEntity> {
        val invite = CircleCrypto.parseInviteUri(rawQr)
            ?: return Result.failure(IllegalArgumentException("Geçersiz Aile Çemberi QR kodu"))

        return Result.success(joinFamilyCircle(invite))
    }

    internal suspend fun offerRemoteInvite(circleId: String, onCode: (String) -> Unit): RemoteInviteStatus =
        withContext(Dispatchers.IO) {
            val circle = healthDao.getCircleById(circleId) ?: return@withContext RemoteInviteStatus.UNAVAILABLE
            val uri = buildInviteUri(circle)
            if (CircleCrypto.parseInviteUri(uri) == null) return@withContext RemoteInviteStatus.UNAVAILABLE
            remoteInvite.offer(uri) { code -> withContext(Dispatchers.Main.immediate) { onCode(code) } }
        }

    internal suspend fun joinFamilyCircleFromCode(code: String): FamilyCircleEntity =
        withContext(Dispatchers.IO) { joinFamilyCircle(remoteInvite.redeem(code)) }

    private suspend fun joinFamilyCircle(invite: CircleInvite): FamilyCircleEntity {
        ensureIdentity()
        val existing = healthDao.getCircleById(invite.circleId)
        val hadNoCircles = healthDao.getAllCircles().isEmpty()
        val circle = FamilyCircleEntity(
            circleId = invite.circleId,
            circleName = invite.circleName,
            sharedKeyBase64 = secretProtector.protect(invite.sharedKeyBase64),
            relaysCsv = invite.relays.joinToString(","),
            createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis()
        )
        healthDao.upsertCircle(circle)
        prefs.setActiveCircleId(circle.circleId)
        if (hadNoCircles) {
            healthDao.assignLocalMeasurementsToCircle(circle.circleId)
        }

        startLiveSession(pullFullHistory = true)
        val profile = prefs.getProfileSnapshot()
        if (profile.liveSyncEnabled) {
            FamilySyncService.start(context)
        }
        SyncWorker.schedulePeriodicSync(context)
        scope.launch { pushPendingMeasurements(healthDao.getAllCircles()) }
        return circle
    }

    suspend fun leaveFamilyCircle(circleId: String? = null) {
        val circles = healthDao.getAllCircles()
        val profile = prefs.getProfileSnapshot()
        val targetId = circleId ?: resolveCurrentActiveCircle(circles, profile)?.circleId ?: return
        val (_, myPubKey) = ensureIdentity()

        healthDao.deleteCircleById(targetId)
        healthDao.deleteForeignMeasurementsForCircle(targetId, myPubKey)
        healthDao.detachOwnMeasurementsFromCircle(targetId, myPubKey)

        val remaining = healthDao.getAllCircles()
        if (remaining.isEmpty()) {
            stopLiveSession()
            FamilySyncService.stop(context)
            SyncWorker.cancelAllSync(context)
            prefs.setActiveCircleId("")
            prefs.setPreferredShareCircleIds(emptySet())
        } else {
            val nextActive = remaining.firstOrNull { it.circleId == profile.activeCircleId }
                ?: remaining.last()
            prefs.setActiveCircleId(nextActive.circleId)
            val remainingIds = remaining.map { it.circleId }.toSet()
            val cleanedPreferred = profile.preferredShareCircleIdsCsv
                .split(",")
                .filter { it in remainingIds }
                .toSet()
            prefs.setPreferredShareCircleIds(cleanedPreferred)
            startLiveSession()
        }
    }

    suspend fun deleteAllLocalData() {
        stopLiveSession()
        FamilySyncService.stop(context)
        WorkManager.getInstance(context).cancelAllWork()
        ReminderScheduler.cancelAll(context)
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
        val circles = healthDao.getAllCircles()
        if (circles.isEmpty()) {
            stopLiveSession()
            return
        }
        ensureIdentity()
        SyncWorker.schedulePeriodicSync(context)

        val cursor = sanitizedSyncCursor()
        val relays = circles.flatMap { it.relayList() }.distinct().take(MAX_COMBINED_RELAYS)
        val topicTags = circles.map { CircleCrypto.circleTopicTag(it.circleId) }.distinct()
        val sinceSec = sinceFromCursor(cursor, pullFullHistory)

        ensureIncomingCollector()
        relayPool.connectAndSubscribe(
            relays = relays,
            topicTags = topicTags,
            sinceEpochSec = sinceSec
        )
    }

    fun stopLiveSession() {
        incomingCollectorJob?.cancel()
        incomingCollectorJob = null
        relayPool.disconnect()
    }

    suspend fun syncOnceNow(notifyNewIncoming: Boolean = true): Boolean {
        val circles = healthDao.getAllCircles()
        if (circles.isEmpty()) return true
        val (_, myPubKey) = ensureIdentity()
        val cursor = sanitizedSyncCursor()

        pushPendingMeasurements(circles)

        val relays = circles.flatMap { it.relayList() }.distinct().take(MAX_COMBINED_RELAYS)
        val topicTags = circles.map { CircleCrypto.circleTopicTag(it.circleId) }.distinct()

        val events = relayPool.fetchOnce(
            relays = relays,
            topicTags = topicTags,
            sinceEpochSec = sinceFromCursor(cursor, pullFullHistory = false)
        )

        val nowSec = System.currentTimeMillis() / 1000L
        var nextCursor = cursor
        for (event in events) {
            val accepted = handleIncomingEvent(
                event = event,
                circles = circles,
                myPubKey = myPubKey,
                shouldNotify = notifyNewIncoming && cursor > 0L
            )
            if (accepted) {
                nextCursor = SyncCursor.advance(nextCursor, event.createdAt, nowSec)
            }
        }

        if (nextCursor > cursor) {
            prefs.updateLastSyncEpochSec(nextCursor)
        } else if (cursor == 0L) {
            prefs.updateLastSyncEpochSec(nowSec)
        }
        return true
    }

    /**
     * Notifies once per day about family members who usually measure but have not recorded
     * anything today (evaluated from 20:00 local time; see [ReminderRules.findMissedMembers]).
     */
    suspend fun checkMissedMeasurements() {
        val profile = prefs.getProfileSnapshot()
        if (!profile.missedAlertEnabled || profile.nostrPublicKeyHex.isBlank()) return
        if (healthDao.getAllCircles().isEmpty()) return
        val nowMillis = System.currentTimeMillis()
        val readings = healthDao.getMeasurementsSince(nowMillis - MISSED_LOOKBACK_MS).map {
            ReminderRules.MemberReading(it.authorPubKey, it.authorName, it.timestampMillis)
        }
        val missed = ReminderRules.findMissedMembers(
            readings = readings,
            myPubKey = profile.nostrPublicKeyHex,
            nowMillis = nowMillis,
            alreadyNotified = prefs.getMissedAlertSentKeys()
        )
        if (missed.isEmpty()) return
        missed.forEach { notificationHelper.showMissedMeasurementAlert(it.authorName, it.authorPubKey) }
        prefs.addMissedAlertSentKeys(missed.map { it.dedupeKey })
    }

    /**
     * Returns the stored sync cursor, resetting it when an older app version let an unverified
     * far-future event push it ahead of the local clock (which would hide every newer event).
     */
    private suspend fun sanitizedSyncCursor(): Long {
        val stored = prefs.getProfileSnapshot().lastSyncEpochSec
        val nowSec = System.currentTimeMillis() / 1000L
        if (stored > nowSec + SyncCursor.CLOCK_SKEW_TOLERANCE_SEC) {
            Log.w(TAG, "Resetting sync cursor that was ahead of the local clock")
            prefs.resetLastSyncEpochSec()
            return 0L
        }
        return stored
    }

    private fun sinceFromCursor(cursor: Long, pullFullHistory: Boolean): Long {
        val nowSec = System.currentTimeMillis() / 1000L
        return if (pullFullHistory || cursor <= 0L) {
            nowSec - HISTORY_WINDOW_SEC
        } else {
            (cursor - CURSOR_OVERLAP_SEC).coerceAtLeast(0L)
        }
    }

    private fun ensureIncomingCollector() {
        if (incomingCollectorJob?.isActive == true) return
        incomingCollectorJob = scope.launch {
            val (_, myPubKey) = ensureIdentity()
            relayPool.incomingEvents.collect { incoming ->
                val circles = healthDao.getAllCircles()
                if (circles.isEmpty()) return@collect
                val profile = prefs.getProfileSnapshot()
                val shouldNotify = incoming.isAfterEose ||
                    (profile.lastSyncEpochSec > 0L && incoming.event.createdAt > profile.lastSyncEpochSec)

                val accepted = handleIncomingEvent(
                    event = incoming.event,
                    circles = circles,
                    myPubKey = myPubKey,
                    shouldNotify = shouldNotify
                )
                if (accepted) {
                    val nowSec = System.currentTimeMillis() / 1000L
                    prefs.updateLastSyncEpochSec(
                        SyncCursor.advance(profile.lastSyncEpochSec, incoming.event.createdAt, nowSec)
                    )
                }
            }
        }
    }

    private suspend fun handleIncomingEvent(
        event: NostrEvent,
        circles: List<FamilyCircleEntity>,
        myPubKey: String,
        shouldNotify: Boolean
    ): Boolean {
        val eventTopics = event.tags
            .filter { it.size >= 2 && it[0] == "t" }
            .map { it[1] }
            .toSet()

        val candidateCircles = if (eventTopics.isNotEmpty()) {
            circles.filter { CircleCrypto.circleTopicTag(it.circleId) in eventTopics }
        } else {
            circles
        }
        if (candidateCircles.isEmpty()) return false

        for (circle in candidateCircles) {
            val rawKey = secretProtector.unprotect(circle.sharedKeyBase64)
            if (rawKey.isBlank()) {
                Log.w(TAG, "Cannot decrypt event ${event.id}: family key unavailable")
                continue
            }
            val plainJson = runCatching {
                CircleCrypto.decrypt(event.content, rawKey)
            }.getOrNull() ?: continue

            val payload = runCatching {
                json.decodeFromString(SyncPayloadDto.serializer(), plainJson)
            }.getOrNull() ?: continue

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
                notificationHelper.showMeasurementNotification(
                    measurement = entity,
                    circleName = if (circles.size > 1) circle.circleName else null
                )
            }
            return true
        }
        Log.d(TAG, "Ignoring undecryptable event ${event.id}")
        return false
    }

    private suspend fun pushPendingMeasurements(circles: List<FamilyCircleEntity>) {
        if (circles.isEmpty()) return
        val profile = prefs.getProfileSnapshot()
        val fallbackCircle = resolveCurrentActiveCircle(circles, profile) ?: circles.last()
        val unsynced = healthDao.getUnsyncedMeasurements()
        for (item in unsynced) {
            val target = if (item.circleId.isBlank()) {
                fallbackCircle
            } else {
                circles.firstOrNull { it.circleId == item.circleId } ?: continue
            }
            val withCircle = if (item.circleId.isBlank()) {
                item.copy(circleId = target.circleId).also { healthDao.upsertMeasurement(it) }
            } else {
                item
            }
            pushSingleMeasurement(withCircle, target)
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
            // Publish time, not measurement time: readings saved offline and pushed later must still
            // fall inside other devices' `since` window. The measurement time travels in the payload.
            createdAtSec = System.currentTimeMillis() / 1000L
        )

        val accepted = relayPool.publishEvent(event, fallbackRelays = circle.relayList())
        healthDao.updateSyncStatus(
            id = measurement.id,
            status = if (accepted) SyncStatus.SYNCED else SyncStatus.PENDING,
            eventId = if (accepted) event.id else null
        )
        // Do not advance the receive cursor here: our own publish says nothing about which
        // events from other members we have already fetched.
        return accepted
    }

    private fun resolveCurrentActiveCircle(
        circles: List<FamilyCircleEntity>,
        profile: UserProfile
    ): FamilyCircleEntity? =
        circles.firstOrNull { it.circleId == profile.activeCircleId } ?: circles.lastOrNull()

    companion object {
        private const val TAG = "FamilySyncRepository"
        private const val MAX_COMBINED_RELAYS = 8
        private const val HISTORY_WINDOW_SEC = 30L * 24L * 3600L
        private const val CURSOR_OVERLAP_SEC = 120L
        private const val MISSED_LOOKBACK_MS = 9L * 24L * 3600L * 1000L
    }
}
