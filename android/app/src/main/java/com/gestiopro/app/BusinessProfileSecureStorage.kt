package com.gestiopro.app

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

/**
 * Encrypts the locally persisted business profile with an app-scoped AES-256 key
 * protected by Android Keystore. The key is never exported or included in backups.
 *
 * Existing plaintext SharedPreferences values are migrated only after encryption
 * succeeds; a present but unreadable encrypted value fails closed and is never
 * silently replaced with defaults or regenerated key material.
 */
internal object BusinessProfileSecureStorage {
    internal const val PREFERENCES_NAME = "nexora_business_profile"
    internal const val ENCRYPTED_PROFILE_KEY = "profile_encrypted_v1"

    private const val KEY_ALIAS = "com.gestiopro.app.business-profile.aes256.v1"
    private const val ENVELOPE_VERSION = "v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val AAD = "com.gestiopro.app|business-profile|v1"
    private val lock = Any()

    private val legacyKeys = arrayOf(
        "businessName",
        "ownerName",
        "phone",
        "whatsapp",
        "address",
        "email",
        "taxId",
        "currencyCode",
        "productionModuleEnabled"
    )

    fun save(context: Context, profile: BusinessProfile) = synchronized(lock) {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val currentEnvelope = preferences.getString(ENCRYPTED_PROFILE_KEY, null)

        // Do not overwrite an existing encrypted profile if its key or authentication
        // tag is unavailable. This protects the only recoverable copy from silent loss.
        val key = if (currentEnvelope != null) {
            decrypt(currentEnvelope, requireExistingKey()).fill(0)
            requireExistingKey()
        } else {
            getOrCreateKey()
        }

        val envelope = encrypt(serialize(profile), key)
        val editor = preferences.edit().putString(ENCRYPTED_PROFILE_KEY, envelope)
        legacyKeys.forEach(editor::remove)
        check(editor.commit()) { "No se pudieron guardar de forma segura los datos del negocio." }
    }

    fun load(context: Context): BusinessProfile = synchronized(lock) {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val encryptedProfile = preferences.getString(ENCRYPTED_PROFILE_KEY, null)

        if (encryptedProfile != null) {
            return@synchronized deserialize(decrypt(encryptedProfile, requireExistingKey()))
        }

        val hasLegacyProfile = legacyKeys.any(preferences::contains)
        if (!hasLegacyProfile) return@synchronized BusinessProfile()

        // One-way migration: retain the old values unless ciphertext has been created
        // successfully and the single SharedPreferences commit succeeds.
        val legacyProfile = BusinessProfile(
            businessName = preferences.getString("businessName", "").orEmpty(),
            ownerName = preferences.getString("ownerName", "").orEmpty(),
            phone = preferences.getString("phone", "").orEmpty(),
            whatsapp = preferences.getString("whatsapp", "").orEmpty(),
            address = preferences.getString("address", "").orEmpty(),
            email = preferences.getString("email", "").orEmpty(),
            taxId = preferences.getString("taxId", "").orEmpty(),
            currencyCode = preferences.getString("currencyCode", "DOP").orEmpty()
                .takeIf { it in setOf("DOP", "USD") } ?: "DOP",
            productionModuleEnabled = preferences.getBoolean("productionModuleEnabled", false)
        )
        val envelope = encrypt(serialize(legacyProfile), getOrCreateKey())
        val editor = preferences.edit().putString(ENCRYPTED_PROFILE_KEY, envelope)
        legacyKeys.forEach(editor::remove)
        check(editor.commit()) {
            "No se pudieron proteger los datos antiguos del negocio. Los datos originales se conservaron."
        }
        legacyProfile
    }

    private fun serialize(profile: BusinessProfile): ByteArray =
        JSONObject()
            .put("businessName", profile.businessName)
            .put("ownerName", profile.ownerName)
            .put("phone", profile.phone)
            .put("whatsapp", profile.whatsapp)
            .put("address", profile.address)
            .put("email", profile.email)
            .put("taxId", profile.taxId)
            .put("currencyCode", profile.currencyCode)
            .put("productionModuleEnabled", profile.productionModuleEnabled)
            .toString()
            .toByteArray(StandardCharsets.UTF_8)

    private fun deserialize(plaintext: ByteArray): BusinessProfile {
        try {
            val json = JSONObject(String(plaintext, StandardCharsets.UTF_8))
            return BusinessProfile(
                businessName = json.optString("businessName"),
                ownerName = json.optString("ownerName"),
                phone = json.optString("phone"),
                whatsapp = json.optString("whatsapp"),
                address = json.optString("address"),
                email = json.optString("email"),
                taxId = json.optString("taxId"),
                currencyCode = json.optString("currencyCode", "DOP")
                    .takeIf { it in setOf("DOP", "USD") } ?: "DOP",
                productionModuleEnabled = json.optBoolean("productionModuleEnabled", false)
            )
        } finally {
            plaintext.fill(0)
        }
    }

    private fun encrypt(plaintext: ByteArray, key: SecretKey): String {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(AAD.toByteArray(StandardCharsets.UTF_8))
            val iv = cipher.iv
            check(iv != null && iv.size == IV_BYTES) { "El proveedor criptográfico generó un IV no válido." }
            val ciphertext = cipher.doFinal(plaintext)
            return listOf(
                ENVELOPE_VERSION,
                Base64.encodeToString(iv, Base64.NO_WRAP),
                Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            ).joinToString(":")
        } catch (error: Exception) {
            throw SecurityException("No se pudieron cifrar los datos del negocio.", error)
        } finally {
            plaintext.fill(0)
        }
    }

    private fun decrypt(envelope: String, key: SecretKey): ByteArray {
        try {
            val parts = envelope.split(':')
            require(parts.size == 3 && parts[0] == ENVELOPE_VERSION) {
                "El formato cifrado del perfil empresarial no es compatible."
            }
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
            require(iv.size == IV_BYTES && ciphertext.size >= TAG_BITS / 8) {
                "El perfil empresarial cifrado está incompleto."
            }
            return Cipher.getInstance(TRANSFORMATION).run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
                updateAAD(AAD.toByteArray(StandardCharsets.UTF_8))
                doFinal(ciphertext)
            }
        } catch (error: Exception) {
            throw SecurityException(
                "No se pudo autenticar o descifrar el perfil empresarial. No se modificaron los datos; recupera el negocio desde un respaldo válido.",
                error
            )
        }
    }

    private fun requireExistingKey(): SecretKey =
        findKey() ?: throw SecurityException(
            "La clave segura del perfil empresarial no está disponible. No se generó otra clave ni se sobrescribieron los datos cifrados."
        )

    private fun getOrCreateKey(): SecretKey {
        findKey()?.let { return it }
        try {
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(
                    KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setRandomizedEncryptionRequired(true)
                        .build()
                )
                generateKey()
            }
        } catch (error: Exception) {
            throw SecurityException("Android Keystore no pudo crear la clave segura del negocio.", error)
        }
    }

    private fun findKey(): SecretKey? {
        try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)
            return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        } catch (error: Exception) {
            throw SecurityException("Android Keystore no pudo recuperar la clave segura del negocio.", error)
        }
    }
}
