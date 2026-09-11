package com.tiebalite.watch.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.credentialsDataStore by preferencesDataStore("credentials")

data class Credentials(
    val bduss: String = "",
    val stoken: String = "",
    val tbs: String = "",
    val cuid: String = "",
    val uid: String = "",
)

class CredentialStore(private val context: Context) {
    private object Keys {
        val bduss = stringPreferencesKey("bduss")
        val stoken = stringPreferencesKey("stoken")
        val tbs = stringPreferencesKey("tbs")
        val cuid = stringPreferencesKey("cuid")
        val deviceId = stringPreferencesKey("device_id")
        val uid = stringPreferencesKey("uid")
        val fontSize = androidx.datastore.preferences.core.intPreferencesKey("font_size")
        val crownInverted = androidx.datastore.preferences.core.booleanPreferencesKey("crown_inverted")
    }

    val credentials: Flow<Credentials> = context.credentialsDataStore.data.map { prefs ->
        Credentials(
            bduss = prefs[Keys.bduss].orEmpty(), stoken = prefs[Keys.stoken].orEmpty(),
            tbs = prefs[Keys.tbs].orEmpty(), cuid = prefs[Keys.cuid].orEmpty(), uid = prefs[Keys.uid].orEmpty(),
        )
    }

    val fontSize: Flow<Int> = context.credentialsDataStore.data.map { prefs ->
        prefs[Keys.fontSize] ?: 16
    }

    val crownInverted: Flow<Boolean> = context.credentialsDataStore.data.map { prefs ->
        prefs[Keys.crownInverted] ?: false
    }

    suspend fun saveBduss(value: String) = context.credentialsDataStore.edit {
        it[Keys.bduss] = value.trim().removePrefix("BDUSS=").substringBefore(';')
        it.remove(Keys.tbs)
    }
    suspend fun saveSession(tbs: String, cuid: String, uid: String) = context.credentialsDataStore.edit {
        it[Keys.tbs] = tbs; it[Keys.cuid] = cuid; it[Keys.uid] = uid
    }
    suspend fun saveStoken(value: String) = context.credentialsDataStore.edit { it[Keys.stoken] = value }
    suspend fun saveFontSize(size: Int) = context.credentialsDataStore.edit {
        it[Keys.fontSize] = size.coerceIn(12, 22)
    }
    suspend fun saveCrownInverted(inverted: Boolean) = context.credentialsDataStore.edit {
        it[Keys.crownInverted] = inverted
    }
    suspend fun clear() = context.credentialsDataStore.edit { it.clear() }

    suspend fun deviceId(): String {
        var id = ""
        context.credentialsDataStore.edit { prefs ->
            id = prefs[Keys.deviceId].orEmpty()
            if (id.isEmpty()) {
                id = UUID.randomUUID().toString().replace("-", "")
                prefs[Keys.deviceId] = id
            }
        }
        return id
    }
}
