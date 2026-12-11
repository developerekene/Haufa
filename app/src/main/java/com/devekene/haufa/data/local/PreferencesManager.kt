package com.devekene.haufa.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.devekene.haufa.crypto.E2ECryptoManager
import com.devekene.haufa.crypto.IdentityKeyPair
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.haufaDataStore: DataStore<Preferences> by preferencesDataStore(name = "haufa_prefs")

class PreferencesManager(private val context: Context) {

    fun currentUserIdFlow(): Flow<String?> =
        context.haufaDataStore.data.map { prefs -> prefs[KEY_CURRENT_USER_ID]?.takeIf { it.isNotBlank() } }

    suspend fun setCurrentUserId(userId: String?) {
        context.haufaDataStore.edit { prefs ->
            if (userId.isNullOrBlank()) {
                prefs.remove(KEY_CURRENT_USER_ID)
            } else {
                prefs[KEY_CURRENT_USER_ID] = userId
            }
        }
    }

    fun notificationsEnabledFlow(): Flow<Boolean> =
        context.haufaDataStore.data.map { prefs -> prefs[KEY_NOTIFICATIONS_ENABLED] ?: true }

    fun readReceiptsEnabledFlow(): Flow<Boolean> =
        context.haufaDataStore.data.map { prefs -> prefs[KEY_READ_RECEIPTS_ENABLED] ?: true }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.haufaDataStore.edit { it[KEY_NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setReadReceiptsEnabled(enabled: Boolean) {
        context.haufaDataStore.edit { it[KEY_READ_RECEIPTS_ENABLED] = enabled }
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
        private val KEY_CURRENT_USER_ID = stringPreferencesKey("current_user_id")
        private val KEY_NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        private val KEY_READ_RECEIPTS_ENABLED = booleanPreferencesKey("read_receipts_enabled")
    }
}
