package com.villain.mirc.core.storage.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hardware-backed Android Keystore credential vault using [EncryptedSharedPreferences].
 * Intentionally initialized EMPTY — legacy plaintext credentials from perform.ini,
 * Vars.ini, or V-Auto ID are NEVER imported or bundled.
 */
@Singleton
class CredentialVault @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val vaultLock = Any()

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    private fun getOrInitPrefs(): SharedPreferences? {
        cachedPrefs?.let { return it }
        return synchronized(vaultLock) {
            cachedPrefs?.let { return@synchronized it }
            val firstAttempt = runCatching { createEncryptedPrefs() }
            if (firstAttempt.isSuccess) {
                return@synchronized firstAttempt.getOrNull()?.also { cachedPrefs = it }
            }

            // Keystore entry or encrypted prefs XML may be corrupted (e.g. after backup/restore).
            // Wipe the corrupted vault and retry once with a fresh MasterKey.
            logWarn("CredentialVault init failed; attempting Keystore recovery", firstAttempt.exceptionOrNull())
            resetCorruptedVaultStorageLocked()

            val retryAttempt = runCatching { createEncryptedPrefs() }
            if (retryAttempt.isSuccess) {
                retryAttempt.getOrNull()?.also { cachedPrefs = it }
            } else {
                logWarn("CredentialVault recovery failed; vault unavailable", retryAttempt.exceptionOrNull())
                null
            }
        }
    }

    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            VAULT_FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private fun resetCorruptedVaultStorageLocked() {
        cachedPrefs = null
        runCatching { context.deleteSharedPreferences(VAULT_FILE_NAME) }
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
            keyStore.load(null)
            if (keyStore.containsAlias(MasterKey.DEFAULT_MASTER_KEY_ALIAS)) {
                keyStore.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            }
        }
    }

    private fun recoverVaultIfCorrupted(failedPrefs: SharedPreferences, error: Throwable): Boolean {
        val isCorruption = error is GeneralSecurityException ||
            error is SecurityException ||
            error is IllegalArgumentException ||
            error is IOException
        if (!isCorruption) return false
        synchronized(vaultLock) {
            if (cachedPrefs !== failedPrefs) {
                // Another thread already recovered/replaced the vault; do not wipe the fresh instance.
                return true
            }
            logWarn("CredentialVault operation failed due to corruption; resetting vault", error)
            resetCorruptedVaultStorageLocked()
        }
        return true
    }

    private inline fun <T> withVaultRead(default: T, block: (SharedPreferences) -> T): T {
        val prefs = getOrInitPrefs() ?: return default
        return runCatching { block(prefs) }.getOrElse { error ->
            recoverVaultIfCorrupted(prefs, error)
            default
        }
    }

    private inline fun withVaultWrite(block: (SharedPreferences) -> Unit) {
        val prefs = getOrInitPrefs() ?: return
        runCatching { block(prefs) }.onFailure { error ->
            if (recoverVaultIfCorrupted(prefs, error)) {
                getOrInitPrefs()?.let { fresh ->
                    runCatching { block(fresh) }
                }
            }
        }
    }

    private fun logWarn(message: String, throwable: Throwable?) {
        runCatching { Log.w(TAG, message, throwable) }
    }

    fun setNickServPassword(network: String, nick: String, password: String) {
        withVaultWrite { prefs ->
            prefs.edit { putString(nickServKey(network, nick), password) }
        }
    }

    fun getNickServPassword(network: String, nick: String): String? =
        withVaultRead(null) { prefs ->
            prefs.getString(nickServKey(network, nick), null)
        }

    fun removeNickServPassword(network: String, nick: String) {
        withVaultWrite { prefs ->
            prefs.edit { remove(nickServKey(network, nick)) }
        }
    }

    fun setSaslCredentials(network: String, username: String, password: String) {
        withVaultWrite { prefs ->
            prefs.edit {
                putString(saslUserKey(network), username)
                putString(saslPassKey(network), password)
            }
        }
    }

    fun getSaslCredentials(network: String): Pair<String, String>? =
        withVaultRead(null) { prefs ->
            val u = prefs.getString(saslUserKey(network), null) ?: return@withVaultRead null
            val p = prefs.getString(saslPassKey(network), null) ?: return@withVaultRead null
            u to p
        }

    fun removeSaslCredentials(network: String) {
        withVaultWrite { prefs ->
            prefs.edit {
                remove(saslUserKey(network))
                remove(saslPassKey(network))
            }
        }
    }

    fun setOperCredentials(network: String, operUser: String, operPassword: String) {
        withVaultWrite { prefs ->
            prefs.edit {
                putString(operUserKey(network), operUser)
                putString(operPassKey(network), operPassword)
            }
        }
    }

    fun getOperCredentials(network: String): Pair<String, String>? =
        withVaultRead(null) { prefs ->
            val u = prefs.getString(operUserKey(network), null) ?: return@withVaultRead null
            val p = prefs.getString(operPassKey(network), null) ?: return@withVaultRead null
            u to p
        }

    fun setServerIdentifyPassword(serverId: Long, password: String) {
        if (serverId <= 0L) return
        if (password.isBlank()) {
            removeServerIdentifyPassword(serverId)
        } else {
            withVaultWrite { prefs ->
                prefs.edit { putString(serverIdentifyPassKey(serverId), password) }
            }
        }
    }

    fun getServerIdentifyPassword(serverId: Long): String? {
        if (serverId <= 0L) return null
        return withVaultRead(null) { prefs ->
            prefs.getString(serverIdentifyPassKey(serverId), null)?.takeIf { it.isNotBlank() }
        }
    }

    fun removeServerIdentifyPassword(serverId: Long) {
        if (serverId <= 0L) return
        withVaultWrite { prefs ->
            prefs.edit { remove(serverIdentifyPassKey(serverId)) }
        }
    }

    fun hasServerIdentifyPassword(serverId: Long): Boolean =
        !getServerIdentifyPassword(serverId).isNullOrBlank()

    fun listServerIdsWithPassword(): Set<Long> {
        val keys = withVaultRead(emptySet()) { prefs -> prefs.all.keys }
        return keys.asSequence()
            .filter { it.startsWith("srv_id:") }
            .mapNotNull { it.removePrefix("srv_id:").toLongOrNull() }
            .toSet()
    }

    /**
     * Returns non-sensitive metadata labels for stored vault entries (never returns passwords).
     */
    fun listEntrySummaries(): List<String> {
        val keys = withVaultRead(emptySet()) { prefs -> prefs.all.keys }
        val out = mutableListOf<String>()
        for (key in keys.sorted()) {
            when {
                key.startsWith("ns:") -> {
                    val parts = key.removePrefix("ns:").split(':', limit = 2)
                    if (parts.size == 2) out.add("NickServ • ${parts[0]} (${parts[1]})")
                }
                key.startsWith("sasl_u:") -> {
                    val net = key.removePrefix("sasl_u:")
                    out.add("SASL • $net")
                }
                key.startsWith("oper_u:") -> {
                    val net = key.removePrefix("oper_u:")
                    out.add("Oper • $net")
                }
                key.startsWith("srv_id:") -> {
                    val id = key.removePrefix("srv_id:")
                    out.add("Server Auto-ID • #$id")
                }
            }
        }
        return out
    }

    fun clearAll() {
        val prefs = getOrInitPrefs()
        val cleared = if (prefs != null) {
            runCatching {
                prefs.edit { clear() }
                true
            }.getOrDefault(false)
        } else {
            false
        }
        if (!cleared) {
            synchronized(vaultLock) {
                if (prefs == null || cachedPrefs === prefs) {
                    resetCorruptedVaultStorageLocked()
                }
            }
        }
    }

    private fun nickServKey(network: String, nick: String) =
        "ns:${network.lowercase()}:${nick.lowercase()}"

    private fun saslUserKey(network: String) = "sasl_u:${network.lowercase()}"
    private fun saslPassKey(network: String) = "sasl_p:${network.lowercase()}"
    private fun operUserKey(network: String) = "oper_u:${network.lowercase()}"
    private fun operPassKey(network: String) = "oper_p:${network.lowercase()}"
    private fun serverIdentifyPassKey(serverId: Long) = "srv_id:$serverId"

    companion object {
        private const val TAG = "CredentialVault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val VAULT_FILE_NAME = "villain_mirc_keystore_vault"
    }
}
