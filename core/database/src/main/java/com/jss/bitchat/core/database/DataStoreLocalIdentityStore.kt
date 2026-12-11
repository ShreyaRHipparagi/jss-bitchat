package com.jss.bitchat.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jss.bitchat.core.identity.LocalIdentityStore
import com.jss.bitchat.core.mesh.PeerId
import com.jss.bitchat.core.protocol.ProtocolLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.SecureRandom

/**
 * DataStore-backed installation identity.
 *
 * The identity is a random 128-bit value generated on first launch. It is not
 * derived from the Bluetooth MAC address, Android ID, phone number, or user
 * name. A corrupt or malformed stored value is replaced with a fresh identity.
 */
class DataStoreLocalIdentityStore(
    private val dataStore: DataStore<Preferences>,
    private val secureRandom: SecureRandom = SecureRandom()
) : LocalIdentityStore {

    override suspend fun getOrCreate(): PeerId = withContext(Dispatchers.IO) {
        readStoredPeerId()?.let { return@withContext it }

        val updated = dataStore.edit { preferences ->
            if (parsePeerId(preferences[PEER_ID_KEY]) == null) {
                preferences[PEER_ID_KEY] = generatePeerId().value
            }
        }

        parsePeerId(updated[PEER_ID_KEY])
            ?: error("Local identity could not be persisted")
    }

    private suspend fun readStoredPeerId(): PeerId? {
        val preferences = dataStore.data
            .catch { error ->
                if (error is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw error
                }
            }
            .first()
        return parsePeerId(preferences[PEER_ID_KEY])
    }

    private fun generatePeerId(): PeerId {
        while (true) {
            val bytes = ByteArray(ProtocolLimits.ID_SIZE_BYTES)
            secureRandom.nextBytes(bytes)
            val candidate = PeerId.fromByteArray(bytes)
            if (candidate != PeerId.BROADCAST) {
                return candidate
            }
        }
    }

    private fun parsePeerId(raw: String?): PeerId? {
        if (raw == null) return null
        return try {
            val parsed = PeerId(raw)
            if (parsed == PeerId.BROADCAST) null else parsed
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

internal val PEER_ID_KEY = stringPreferencesKey("peer_id")

internal val Context.localIdentityDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "local_identity",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)
