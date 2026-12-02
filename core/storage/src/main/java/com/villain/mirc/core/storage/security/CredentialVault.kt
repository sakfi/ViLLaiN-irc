package com.villain.mirc.core.storage.security

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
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
    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            VAULT_FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun setNickServPassword(network: String, nick: String, password: String) {
        prefs.edit { putString(nickServKey(network, nick), password) }
    }

    fun getNickServPassword(network: String, nick: String): String? =
        prefs.getString(nickServKey(network, nick), null)

    fun removeNickServPassword(network: String, nick: String) {
        prefs.edit { remove(nickServKey(network, nick)) }
    }

    fun setSaslCredentials(network: String, username: String, password: String) {
        prefs.edit {
            putString(saslUserKey(network), username)
            putString(saslPassKey(network), password)
        }
    }

    fun getSaslCredentials(network: String): Pair<String, String>? {
        val u = prefs.getString(saslUserKey(network), null) ?: return null
        val p = prefs.getString(saslPassKey(network), null) ?: return null
        return u to p
    }

    fun removeSaslCredentials(network: String) {
        prefs.edit {
            remove(saslUserKey(network))
            remove(saslPassKey(network))
        }
    }

    fun setOperCredentials(network: String, operUser: String, operPassword: String) {
        prefs.edit {
            putString(operUserKey(network), operUser)
            putString(operPassKey(network), operPassword)
        }
    }

    fun getOperCredentials(network: String): Pair<String, String>? {
        val u = prefs.getString(operUserKey(network), null) ?: return null
        val p = prefs.getString(operPassKey(network), null) ?: return null
        return u to p
    }

    fun setServerIdentifyPassword(serverId: Long, password: String) {
        if (serverId <= 0L) return
        if (password.isBlank()) {
            removeServerIdentifyPassword(serverId)
        } else {
            prefs.edit { putString(serverIdentifyPassKey(serverId), password) }
        }
    }

    fun getServerIdentifyPassword(serverId: Long): String? {
        if (serverId <= 0L) return null
        return prefs.getString(serverIdentifyPassKey(serverId), null)?.takeIf { it.isNotBlank() }
    }

    fun removeServerIdentifyPassword(serverId: Long) {
        if (serverId <= 0L) return
        prefs.edit { remove(serverIdentifyPassKey(serverId)) }
    }

    fun hasServerIdentifyPassword(serverId: Long): Boolean =
        !getServerIdentifyPassword(serverId).isNullOrBlank()

    fun listServerIdsWithPassword(): Set<Long> {
        val keys = runCatching { prefs.all.keys }.getOrDefault(emptySet())
        return keys.asSequence()
            .filter { it.startsWith("srv_id:") }
            .mapNotNull { it.removePrefix("srv_id:").toLongOrNull() }
            .toSet()
    }

    /**
     * Returns non-sensitive metadata labels for stored vault entries (never returns passwords).
     */
    fun listEntrySummaries(): List<String> {
        val keys = runCatching { prefs.all.keys }.getOrDefault(emptySet())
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
        prefs.edit { clear() }
    }

    private fun nickServKey(network: String, nick: String) =
        "ns:${network.lowercase()}:${nick.lowercase()}"

    private fun saslUserKey(network: String) = "sasl_u:${network.lowercase()}"
    private fun saslPassKey(network: String) = "sasl_p:${network.lowercase()}"
    private fun operUserKey(network: String) = "oper_u:${network.lowercase()}"
    private fun operPassKey(network: String) = "oper_p:${network.lowercase()}"
    private fun serverIdentifyPassKey(serverId: Long) = "srv_id:$serverId"

    companion object {
        private const val VAULT_FILE_NAME = "villain_mirc_keystore_vault"
    }
}
