package com.company.callcenter.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureValueStore(context: Context) {
    private val preferences = context.getSharedPreferences("secure_session", Context.MODE_PRIVATE)
    private val key: SecretKey by lazy { getOrCreateKey() }

    fun put(name: String, value: String?) {
        if (value == null) {
            preferences.edit().remove(name).apply()
        } else {
            preferences.edit().putString(name, encrypt(value)).apply()
        }
    }

    fun putAll(values: Map<String, String?>) {
        if (values.isEmpty()) return
        val editor = preferences.edit()
        values.forEach { (name, value) ->
            if (value == null) editor.remove(name) else editor.putString(name, encrypt(value))
        }
        editor.apply()
    }

    fun removeAll(names: Collection<String>) {
        if (names.isEmpty()) return
        val editor = preferences.edit()
        names.forEach(editor::remove)
        editor.apply()
    }

    fun get(name: String): String? {
        val raw = preferences.getString(name, null) ?: return null
        return try {
            decrypt(raw)
        } catch (failure: GeneralSecurityException) {
            Log.w(LOG_TAG, "Unable to decrypt stored entry '$name': ${failure.javaClass.simpleName}")
            preferences.edit().remove(name).apply()
            null
        } catch (failure: IllegalArgumentException) {
            Log.w(LOG_TAG, "Stored entry '$name' is malformed: ${failure.javaClass.simpleName}")
            preferences.edit().remove(name).apply()
            null
        }
    }

    fun clearSession() {
        removeAll(SESSION_KEYS)
    }

    fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val payload = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    fun decrypt(value: String): String {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        require(payload.size > IV_SIZE) { "Encrypted payload is too short" }
        val iv = payload.copyOfRange(0, IV_SIZE)
        val ciphertext = payload.copyOfRange(IV_SIZE, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val LOG_TAG = "CallCenterSecureStore"
        const val KEY_ALIAS = "call_center_local_key_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        val SESSION_KEYS = listOf("access_token", "refresh_token", "access_expires_at", "sync_cursor", "display_name")
    }
}
