package com.example.core.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureTokenStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("taskflow_secure_prefs", Context.MODE_PRIVATE)

    private val _isAuthenticated = MutableStateFlow(getAccessToken() != null)
    val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    private val _activeWorkspaceId = MutableStateFlow(prefs.getString(KEY_WORKSPACE_ID, null))
    val activeWorkspaceId: StateFlow<String?> = _activeWorkspaceId.asStateFlow()

    private val _darkThemeOverride = MutableStateFlow(
        if (prefs.contains(KEY_DARK_THEME)) prefs.getBoolean(KEY_DARK_THEME, false) else null,
    )
    val darkThemeOverride: StateFlow<Boolean?> = _darkThemeOverride.asStateFlow()

    private val _serverBaseUrl = MutableStateFlow(
        prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL,
    )
    val serverBaseUrl: StateFlow<String> = _serverBaseUrl.asStateFlow()

    fun saveSession(
        accessToken: String,
        refreshToken: String,
        userId: String,
        userEmail: String,
        userFullName: String,
    ) {
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, encrypt(accessToken))
            .putString(KEY_REFRESH_TOKEN, encrypt(refreshToken))
            .putString(KEY_USER_ID, userId)
            .putString(KEY_USER_EMAIL, userEmail)
            .putString(KEY_USER_NAME, userFullName)
            .apply()
        _isAuthenticated.value = true
    }

    fun getAccessToken(): String? = prefs.getString(KEY_ACCESS_TOKEN, null)?.let(::decrypt)

    fun getRefreshToken(): String? = prefs.getString(KEY_REFRESH_TOKEN, null)?.let(::decrypt)

    fun getUserId(): String? = prefs.getString(KEY_USER_ID, null)
    fun getUserEmail(): String? = prefs.getString(KEY_USER_EMAIL, null)
    fun getUserFullName(): String? = prefs.getString(KEY_USER_NAME, null)

    fun setActiveWorkspaceId(workspaceId: String?) {
        prefs.edit().putString(KEY_WORKSPACE_ID, workspaceId).apply()
        _activeWorkspaceId.value = workspaceId
    }

    fun isOnboardingCompleted(): Boolean = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
    fun setOnboardingCompleted() {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
    }

    fun setDarkThemeOverride(dark: Boolean?) {
        val edit = prefs.edit()
        if (dark == null) edit.remove(KEY_DARK_THEME) else edit.putBoolean(KEY_DARK_THEME, dark)
        edit.apply()
        _darkThemeOverride.value = dark
    }

    fun setServerBaseUrl(url: String) {
        val trimmed = url.trim()
        val clean = if (trimmed.startsWith("local://")) {
            LOCAL_SERVER_URL
        } else {
            trimmed.trimEnd('/') + "/"
        }
        prefs.edit().putString(KEY_SERVER_URL, clean).apply()
        _serverBaseUrl.value = clean
    }

    fun isLocalMode(): Boolean = _serverBaseUrl.value.startsWith("local://")

    fun clearSession() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_USER_NAME)
            .remove(KEY_WORKSPACE_ID)
            .apply()
        _activeWorkspaceId.value = null
        _isAuthenticated.value = false
    }

    private fun getOrCreateKey(): SecretKey? {
        return runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return@runCatching existing
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        }.getOrNull()
    }

    private fun encrypt(plainText: String): String {
        val key = getOrCreateKey() ?: return "PLAIN:${Base64.encodeToString(plainText.toByteArray(), Base64.NO_WRAP)}"
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            "GCM:${Base64.encodeToString(combined, Base64.NO_WRAP)}"
        }.getOrElse {
            "PLAIN:${Base64.encodeToString(plainText.toByteArray(), Base64.NO_WRAP)}"
        }
    }

    private fun decrypt(encoded: String): String? {
        if (encoded.startsWith("PLAIN:")) {
            return runCatching {
                String(Base64.decode(encoded.removePrefix("PLAIN:"), Base64.NO_WRAP), Charsets.UTF_8)
            }.getOrNull()
        }
        if (!encoded.startsWith("GCM:")) return null
        val key = getOrCreateKey() ?: return null
        return runCatching {
            val combined = Base64.decode(encoded.removePrefix("GCM:"), Base64.NO_WRAP)
            val ivSize = combined[0].toInt()
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val cipherText = combined.copyOfRange(1 + ivSize, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "taskflow_keystore_aes_key"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_WORKSPACE_ID = "active_workspace_id"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_SERVER_URL = "server_base_url"
        const val LOCAL_SERVER_URL = "local://on-device/"
        const val DEFAULT_SERVER_URL = "http://10.0.2.2:4000/"
    }
}
