package com.mag7pulse.tracker.alpaca

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface CredentialVault {
    fun load(): AlpacaCredentials?
    fun save(credentials: AlpacaCredentials)
    fun clear()
}

class SessionCredentialVault : CredentialVault {
    private var credentials: AlpacaCredentials? = null
    override fun load(): AlpacaCredentials? = credentials
    override fun save(credentials: AlpacaCredentials) { this.credentials = credentials }
    override fun clear() { credentials = null }
}

/**
 * AES-256-GCM vault backed by Android Keystore. The key never leaves the
 * Keystore. Only the encrypted blob is stored in private preferences.
 */
class KeystoreCredentialVault(private val context: Context) : CredentialVault {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): AlpacaCredentials? {
        val encoded = prefs.getString(KEY_BLOB, null) ?: return null
        return try {
            val parts = encoded.split(':', limit = 3)
            if (parts.size != 3) return null.also { clear() }
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val json = String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            val obj = JSONObject(json)
            AlpacaCredentials(obj.getString("keyId"), obj.getString("secret"))
        } catch (_: KeyPermanentlyInvalidatedException) {
            clear()
            null
        } catch (_: Exception) {
            clear()
            null
        }
    }

    override fun save(credentials: AlpacaCredentials) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val payload = JSONObject()
            .put("keyId", credentials.keyId)
            .put("secret", credentials.secret)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val ciphertext = cipher.doFinal(payload)
        val encoded = "v1:${Base64.encodeToString(cipher.iv, Base64.NO_WRAP)}:${Base64.encodeToString(ciphertext, Base64.NO_WRAP)}"
        prefs.edit().putString(KEY_BLOB, encoded).apply()
    }

    override fun clear() {
        prefs.edit().remove(KEY_BLOB).apply()
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(ALIAS)) keyStore.deleteEntry(ALIAS)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    setUnlockedDeviceRequired(true)
                }
            }
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "mag7pulse_alpaca_credentials_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PREFS = "mag7pulse_secure_credentials"
        const val KEY_BLOB = "alpaca_blob_v1"
    }
}

/**
 * Session-only by default. Persistent storage is used only when the user
 * explicitly opts in. The manager never exposes the secret in state or logs.
 */
class AlpacaCredentialManager(private val persistentVault: CredentialVault? = null) {
    private var session: AlpacaCredentials? = null
    private var persisted: AlpacaCredentials? = null
    var isPersistent: Boolean = false
        private set

    init {
        persisted = persistentVault?.load()
        isPersistent = persisted != null
    }

    fun current(): AlpacaCredentials? = session ?: persisted

    fun isConfigured(): Boolean = current() != null

    fun keyHint(): String? = current()?.keyHint

    fun save(keyId: String, secret: String, remember: Boolean) {
        val cleanId = keyId.trim()
        val cleanSecret = secret.trim()
        require(cleanId.isNotEmpty() && cleanSecret.isNotEmpty()) { "Key ID and secret are required" }
        val credentials = AlpacaCredentials(cleanId, cleanSecret)
        if (remember) {
            persistentVault?.save(credentials)
            persisted = credentials
            session = null
            isPersistent = true
        } else {
            session = credentials
            persisted = null
            isPersistent = false
            persistentVault?.clear()
        }
    }

    fun clear() {
        session = null
        persisted = null
        isPersistent = false
        persistentVault?.clear()
    }
}
