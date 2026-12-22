package dev.toyai.yozakura.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Small secrets (session and API tokens) are stored AES-GCM encrypted with a
 * device-bound key inside the Android Keystore, so a copied preferences file
 * or an old backup does not hand over a working token. The key never leaves
 * the device and cannot be exported.
 *
 * Both helpers return null instead of throwing: an undecryptable blob simply
 * reads back as "no secret" and the caller falls back to asking again.
 */
object Secrets {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "yozakura_secret_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    /** Returns the Base64(iv || ciphertext) blob, or null if encryption failed. */
    fun encrypt(plain: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, key())
        }
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        Base64.encodeToString(cipher.iv + ct, Base64.NO_WRAP)
    }.getOrNull()

    /** Returns the plaintext, or null if the blob is corrupt or was made on
     *  a different device (Keystore keys are never backed up). */
    fun decrypt(blob: String): String? = runCatching {
        val data = Base64.decode(blob, Base64.NO_WRAP)
        require(data.size > IV_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(
                Cipher.DECRYPT_MODE,
                key(),
                GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES),
            )
        }
        String(cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES), Charsets.UTF_8)
    }.getOrNull()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}