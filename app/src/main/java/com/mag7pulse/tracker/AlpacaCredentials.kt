package com.mag7pulse.tracker

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class AlpacaCredentials(val keyId: String, val secret: String) {
    val configured: Boolean get() = keyId.isNotBlank() && secret.isNotBlank()
}

interface CredentialStore {
    fun load(): AlpacaCredentials?
    fun save(credentials: AlpacaCredentials?)
    fun clear()
}

/**
 * Runtime-only credential storage. Nothing is placed in BuildConfig, source,
 * resources, logs or the repository. The AES key lives in Android Keystore.
 */
class KeystoreCredentialStore(context: Context) : CredentialStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): AlpacaCredentials? {
        val iv = prefs.getString(KEY_IV, null) ?: return null
        val ciphertext = prefs.getString(KEY_CT, null) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)),
            )
            val json = String(
                cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)),
                StandardCharsets.UTF_8,
            )
            val o = JSONObject(json)
            AlpacaCredentials(o.getString("key"), o.getString("secret"))
        }.getOrNull()?.takeIf { it.configured }
    }

    override fun save(credentials: AlpacaCredentials?) {
        if (credentials == null || !credentials.configured) {
            clear()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val plain = JSONObject()
            .put("key", credentials.keyId)
            .put("secret", credentials.secret)
            .toString()
        val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        prefs.edit()
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(KEY_CT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    override fun clear() {
        prefs.edit().remove(KEY_IV).remove(KEY_CT).apply()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "mag7_alpaca_credentials"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PREFS = "mag7_secure"
        const val KEY_IV = "iv"
        const val KEY_CT = "ct"
    }
}
