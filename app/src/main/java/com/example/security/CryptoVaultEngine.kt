package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedEnvelope(
    val ciphertextBase64: String,
    val ivBase64: String
)

data class PassphraseWrappedKey(
    val saltBase64: String,
    val wrappedDekBase64: String,
    val wrappedDekIvBase64: String
)

/**
 * Zero-knowledge cryptographic engine using:
 * 1) Random 256-bit Data Encryption Key (DEK) per user.
 * 2) AES-256-GCM for encrypting all sensitive message excerpts, pattern quotes, and digests.
 * 3) PBKDF2-HMAC-SHA256 (120,000 iterations) to wrap the DEK with the user's Recovery Passphrase for E2EE cloud sync.
 * 4) Hardware-backed Android Keystore AES-256-GCM key to wrap the DEK locally for offline quick-unlock.
 */
class CryptoVaultEngine {

    private var activeDek: SecretKey? = null
    private val secureRandom = SecureRandom()

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    fun isVaultUnlocked(): Boolean = activeDek != null

    fun lockVault() {
        activeDek = null
        _isUnlocked.value = false
    }

    fun generateNewDekAndWrap(passphrase: String): PassphraseWrappedKey {
        require(passphrase.length >= 6) { "Passphrase must be at least 6 characters." }
        val rawDek = ByteArray(KEY_BYTES).also { secureRandom.nextBytes(it) }
        val dek = SecretKeySpec(rawDek, "AES")
        activeDek = dek
        _isUnlocked.value = true
        return wrapDekWithPassphrase(dek, passphrase)
    }

    fun wrapCurrentDekWithNewPassphrase(newPassphrase: String): PassphraseWrappedKey {
        val dek = activeDek ?: throw IllegalStateException("Vault must be unlocked before rotating passphrase.")
        require(newPassphrase.length >= 6) { "Passphrase must be at least 6 characters." }
        return wrapDekWithPassphrase(dek, newPassphrase)
    }

    fun unlockWithPassphrase(passphrase: String, wrapped: PassphraseWrappedKey): Boolean {
        return try {
            val salt = Base64.decode(wrapped.saltBase64, Base64.NO_WRAP)
            val kek = derivePassphraseKey(passphrase, salt)
            val cipherBytes = Base64.decode(wrapped.wrappedDekBase64, Base64.NO_WRAP)
            val iv = Base64.decode(wrapped.wrappedDekIvBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_BITS, iv))
            val rawDek = cipher.doFinal(cipherBytes)
            activeDek = SecretKeySpec(rawDek, "AES")
            _isUnlocked.value = true
            true
        } catch (_: Exception) {
            false
        }
    }

    fun wrapCurrentDekForLocalKeystore(userId: String): EncryptedEnvelope {
        val dek = activeDek ?: throw IllegalStateException("Vault must be unlocked first.")
        val keystoreKey = getOrCreateKeystoreMasterKey(userId)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey)
        val encrypted = cipher.doFinal(dek.encoded)
        return EncryptedEnvelope(
            ciphertextBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        )
    }

    fun unlockFromLocalKeystore(userId: String, localEnvelope: EncryptedEnvelope): Boolean {
        return try {
            val keystoreKey = getOrCreateKeystoreMasterKey(userId)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            val iv = Base64.decode(localEnvelope.ivBase64, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, keystoreKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val rawDek = cipher.doFinal(Base64.decode(localEnvelope.ciphertextBase64, Base64.NO_WRAP))
            activeDek = SecretKeySpec(rawDek, "AES")
            _isUnlocked.value = true
            true
        } catch (_: Exception) {
            false
        }
    }

    fun encryptText(plaintext: String): EncryptedEnvelope {
        val dek = activeDek ?: throw IllegalStateException("Encrypted vault is locked.")
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, dek, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedEnvelope(
            ciphertextBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        )
    }

    fun decryptText(envelope: EncryptedEnvelope): String {
        val dek = activeDek ?: throw IllegalStateException("Encrypted vault is locked.")
        val iv = Base64.decode(envelope.ivBase64, Base64.NO_WRAP)
        val ciphertext = Base64.decode(envelope.ciphertextBase64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, dek, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintextBytes = cipher.doFinal(ciphertext)
        return String(plaintextBytes, Charsets.UTF_8)
    }

    private fun wrapDekWithPassphrase(dek: SecretKey, passphrase: String): PassphraseWrappedKey {
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val kek = derivePassphraseKey(passphrase, salt)
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_BITS, iv))
        val wrappedBytes = cipher.doFinal(dek.encoded)
        return PassphraseWrappedKey(
            saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
            wrappedDekBase64 = Base64.encodeToString(wrappedBytes, Base64.NO_WRAP),
            wrappedDekIvBase64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        )
    }

    private fun derivePassphraseKey(passphrase: String, salt: ByteArray): SecretKey {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        val keyBytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun getOrCreateKeystoreMasterKey(userId: String): SecretKey {
        val alias = "haventone_vault_master_${userId.take(24)}"
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(alias)) {
            val entry = keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry
            if (entry != null) return entry.secretKey
        }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val KEY_BYTES = 32
        const val SALT_BYTES = 16
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val PBKDF2_ITERATIONS = 120_000
    }
}
