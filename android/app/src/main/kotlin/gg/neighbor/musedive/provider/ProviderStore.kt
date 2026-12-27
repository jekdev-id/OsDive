package gg.neighbor.musedive.provider

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** What the owner picked on the Provider AI screen. The key itself is never in here. */
data class ProviderConfig(
    val presetId: String,
    val model: String,
    val endpoint: String,
)

/**
 * Provider choice + API keys. Provider/model/endpoint live in SharedPreferences;
 * each preset's API key is stored only as AES-GCM ciphertext under a key that
 * never leaves the Android Keystore, so the preferences file alone reveals
 * nothing. The manifest sets allowBackup=false, and keys are never logged or
 * shown again after saving.
 */
class ProviderStore(context: Context) {
    private val prefs = context.getSharedPreferences("provider_ai", Context.MODE_PRIVATE)

    fun load(): ProviderConfig {
        val preset = Providers.byId(prefs.getString(KEY_PRESET, null) ?: Providers.presets.first().id)
        return ProviderConfig(
            presetId = preset.id,
            model = prefs.getString(modelKey(preset.id), null)?.takeIf { it.isNotBlank() } ?: preset.defaultModel,
            endpoint = prefs.getString(endpointKey(preset.id), null)?.takeIf { it.isNotBlank() } ?: preset.endpoint,
        )
    }

    /** Saved model/endpoint for [preset], or its defaults when never saved. */
    fun configFor(preset: ProviderPreset): ProviderConfig = ProviderConfig(
        presetId = preset.id,
        model = prefs.getString(modelKey(preset.id), null)?.takeIf { it.isNotBlank() } ?: preset.defaultModel,
        endpoint = prefs.getString(endpointKey(preset.id), null)?.takeIf { it.isNotBlank() } ?: preset.endpoint,
    )

    /**
     * Saves the choice. [newApiKey] null or blank keeps the key already stored
     * for this preset (the field is never pre-filled, so blank means "unchanged").
     */
    fun save(config: ProviderConfig, newApiKey: String?) {
        val edit = prefs.edit()
            .putString(KEY_PRESET, config.presetId)
            .putString(modelKey(config.presetId), config.model.trim())
            .putString(endpointKey(config.presetId), config.endpoint.trim())
        val key = newApiKey?.trim().orEmpty()
        if (key.isNotEmpty()) {
            val (iv, cipherText) = encrypt(key)
            edit.putString(ivKey(config.presetId), iv)
                .putString(secretKey(config.presetId), cipherText)
        }
        edit.apply()
    }

    fun hasKey(presetId: String): Boolean = prefs.contains(secretKey(presetId))

    /** Decrypted key for [presetId], or null when none is stored or it no longer decrypts. */
    fun apiKey(presetId: String): String? {
        val iv = prefs.getString(ivKey(presetId), null) ?: return null
        val cipherText = prefs.getString(secretKey(presetId), null) ?: return null
        return runCatching { decrypt(iv, cipherText) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun clearKey(presetId: String) {
        prefs.edit().remove(ivKey(presetId)).remove(secretKey(presetId)).apply()
    }

    private fun encrypt(plain: String): Pair<String, String> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) to
            Base64.encodeToString(cipherText, Base64.NO_WRAP)
    }

    private fun decrypt(iv: String, cipherText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE, keystoreKey(),
            GCMParameterSpec(GCM_TAG_BITS, Base64.decode(iv, Base64.NO_WRAP)),
        )
        return String(cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    private fun keystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun modelKey(id: String) = "model_$id"
    private fun endpointKey(id: String) = "endpoint_$id"
    private fun ivKey(id: String) = "key_iv_$id"
    private fun secretKey(id: String) = "key_enc_$id"

    private companion object {
        const val KEY_PRESET = "preset_id"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "osdive_provider_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
