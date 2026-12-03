package com.devekene.haufa.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.devekene.haufa.crypto.E2ECryptoManager
import com.devekene.haufa.crypto.IdentityKeyPair
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.haufaDataStore: DataStore<Preferences> by preferencesDataStore(name = "haufa_prefs")

class PreferencesManager(private val context: Context) {

    fun notificationsEnabledFlow(): Flow<Boolean> =
        context.haufaDataStore.data.map { prefs -> prefs[KEY_NOTIFICATIONS_ENABLED] ?: true }

    fun readReceiptsEnabledFlow(): Flow<Boolean> =
        context.haufaDataStore.data.map { prefs -> prefs[KEY_READ_RECEIPTS_ENABLED] ?: true }

    suspend fun isNotificationsEnabled(): Boolean =
        notificationsEnabledFlow().first()

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.haufaDataStore.edit { it[KEY_NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setReadReceiptsEnabled(enabled: Boolean) {
        context.haufaDataStore.edit { it[KEY_READ_RECEIPTS_ENABLED] = enabled }
    }

    suspend fun getLastNotifiedMessageMs(uid: String): Long {
        val key = longPreferencesKey("last_notified_msg_ms_$uid")
        return context.haufaDataStore.data.first()[key] ?: 0L
    }

    suspend fun setLastNotifiedMessageMs(uid: String, timestampMs: Long) {
        val key = longPreferencesKey("last_notified_msg_ms_$uid")
        context.haufaDataStore.edit { prefs ->
            val current = prefs[key] ?: 0L
            if (timestampMs > current) {
                prefs[key] = timestampMs
            }
        }
    }

    suspend fun getNotifiedCallIds(uid: String): Set<String> {
        val key = stringSetPreferencesKey("notified_calls_$uid")
        return context.haufaDataStore.data.first()[key].orEmpty()
    }

    suspend fun markCallNotified(uid: String, callId: String) {
        if (callId.isBlank()) return
        val key = stringSetPreferencesKey("notified_calls_$uid")
        context.haufaDataStore.edit { prefs ->
            val existing = prefs[key].orEmpty()
            val updated = (existing.toList().takeLast(49) + callId).toSet()
            prefs[key] = updated
        }
    }

    suspend fun getOrCreateIdentityKeyPair(
        uid: String,
        cryptoManager: E2ECryptoManager
    ): IdentityKeyPair {
        val pubKeyPref = stringPreferencesKey("e2e_pub_$uid")
        val privKeyPref = stringPreferencesKey("e2e_priv_$uid")
        val current = context.haufaDataStore.data.first()
        val existingPub = current[pubKeyPref]
        val existingPriv = current[privKeyPref]
        if (!existingPub.isNullOrBlank() && !existingPriv.isNullOrBlank()) {
            return IdentityKeyPair(existingPub, existingPriv)
        }
        val generated = cryptoManager.generateIdentityKeyPair()
        context.haufaDataStore.edit { prefs ->
            prefs[pubKeyPref] = generated.publicKeyBase64
            prefs[privKeyPref] = generated.privateKeyBase64
        }
        return generated
    }

    companion object {
        private val KEY_NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        private val KEY_READ_RECEIPTS_ENABLED = booleanPreferencesKey("read_receipts_enabled")
    }
}
