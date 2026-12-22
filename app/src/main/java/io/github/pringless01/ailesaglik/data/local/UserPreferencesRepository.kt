package io.github.pringless01.ailesaglik.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.pringless01.ailesaglik.data.model.UserProfile
import io.github.pringless01.ailesaglik.sync.SecretProtector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "aile_saglik_prefs"
)

class UserPreferencesRepository(
    private val context: Context,
    private val secretProtector: SecretProtector
) {

    private object Keys {
        val MEMBER_NAME = stringPreferencesKey("member_name")
        val NOSTR_PRIV_KEY = stringPreferencesKey("nostr_private_key_hex")
        val NOSTR_PUB_KEY = stringPreferencesKey("nostr_public_key_hex")
        val ELDER_MODE = booleanPreferencesKey("elder_mode_enabled")
        val LIVE_SYNC = booleanPreferencesKey("live_sync_enabled")
        val AUTO_CAPTURE = booleanPreferencesKey("auto_capture_enabled")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
        val LAST_SYNC_EPOCH_SEC = longPreferencesKey("last_sync_epoch_sec")
        val ACTIVE_CIRCLE_ID = stringPreferencesKey("active_circle_id")
        val PREFERRED_SHARE_CIRCLES = stringPreferencesKey("preferred_share_circle_ids_csv")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_epoch_ms")
        val DISMISSED_UPDATE_TAG = stringPreferencesKey("dismissed_update_tag")
    }

    val userProfile: Flow<UserProfile> = context.userPreferencesDataStore.data.map { prefs ->
        UserProfile(
            memberName = prefs[Keys.MEMBER_NAME].orEmpty(),
            nostrPrivateKeyHex = secretProtector.unprotect(prefs[Keys.NOSTR_PRIV_KEY].orEmpty()),
            nostrPublicKeyHex = prefs[Keys.NOSTR_PUB_KEY].orEmpty(),
            elderModeEnabled = prefs[Keys.ELDER_MODE] ?: true,
            liveSyncEnabled = prefs[Keys.LIVE_SYNC] ?: true,
            autoCaptureEnabled = prefs[Keys.AUTO_CAPTURE] ?: true,
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
            lastSyncEpochSec = prefs[Keys.LAST_SYNC_EPOCH_SEC] ?: 0L,
            activeCircleId = prefs[Keys.ACTIVE_CIRCLE_ID].orEmpty(),
            preferredShareCircleIdsCsv = prefs[Keys.PREFERRED_SHARE_CIRCLES].orEmpty(),
            lastUpdateCheckEpochMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            dismissedUpdateTag = prefs[Keys.DISMISSED_UPDATE_TAG].orEmpty()
        )
    }

    suspend fun getProfileSnapshot(): UserProfile = userProfile.first()

    suspend fun ensureKeyPair(generateKeyPair: () -> Pair<String, String>): Pair<String, String> {
        val current = getProfileSnapshot()
        if (current.nostrPrivateKeyHex.length == 64 && current.nostrPublicKeyHex.length == 64) {
            return current.nostrPrivateKeyHex to current.nostrPublicKeyHex
        }
        // Check-and-generate inside a single DataStore transaction: concurrent callers (live
        // collector, push, worker) must never create two different identities, otherwise own
        // measurements would later be treated as another member's (and deleted on leave).
        var result: Pair<String, String>? = null
        context.userPreferencesDataStore.edit { prefs ->
            val storedPriv = secretProtector.unprotect(prefs[Keys.NOSTR_PRIV_KEY].orEmpty())
            val storedPub = prefs[Keys.NOSTR_PUB_KEY].orEmpty()
            if (storedPriv.length == 64 && storedPub.length == 64) {
                result = storedPriv to storedPub
            } else {
                val (privHex, pubHex) = generateKeyPair()
                prefs[Keys.NOSTR_PRIV_KEY] = secretProtector.protect(privHex)
                prefs[Keys.NOSTR_PUB_KEY] = pubHex
                result = privHex to pubHex
            }
        }
        return checkNotNull(result)
    }

    suspend fun completeOnboarding(memberName: String, elderMode: Boolean) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.MEMBER_NAME] = memberName.trim()
            prefs[Keys.ELDER_MODE] = elderMode
            prefs[Keys.LIVE_SYNC] = !elderMode
            prefs[Keys.ONBOARDING_DONE] = true
        }
    }

    suspend fun setElderMode(enabled: Boolean) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.ELDER_MODE] = enabled
        }
    }

    suspend fun setLiveSyncEnabled(enabled: Boolean) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.LIVE_SYNC] = enabled
        }
    }

    suspend fun setAutoCaptureEnabled(enabled: Boolean) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.AUTO_CAPTURE] = enabled
        }
    }

    suspend fun updateMemberName(name: String) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.MEMBER_NAME] = name.trim()
        }
    }

    suspend fun updateLastSyncEpochSec(epochSec: Long) {
        context.userPreferencesDataStore.edit { prefs ->
            val prev = prefs[Keys.LAST_SYNC_EPOCH_SEC] ?: 0L
            if (epochSec > prev) {
                prefs[Keys.LAST_SYNC_EPOCH_SEC] = epochSec
            }
        }
    }

    suspend fun resetLastSyncEpochSec() {
        context.userPreferencesDataStore.edit { prefs ->
            prefs.remove(Keys.LAST_SYNC_EPOCH_SEC)
        }
    }

    suspend fun setActiveCircleId(circleId: String) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_CIRCLE_ID] = circleId
        }
    }

    suspend fun setPreferredShareCircleIds(circleIds: Set<String>) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.PREFERRED_SHARE_CIRCLES] = circleIds
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(",")
        }
    }

    suspend fun setLastUpdateCheckEpochMs(epochMs: Long) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK_MS] = epochMs
        }
    }

    suspend fun setDismissedUpdateTag(tag: String) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[Keys.DISMISSED_UPDATE_TAG] = tag
        }
    }

    suspend fun clearAllPreferences() {
        context.userPreferencesDataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
