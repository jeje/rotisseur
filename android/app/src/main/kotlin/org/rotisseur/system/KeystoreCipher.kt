// The key that seals the gateways' passwords: `gateway-pairing` › Password kept encrypted.
package org.rotisseur.system

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.rotisseur.pairing.PasswordCipher

private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "gateway-passwords"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val NONCE_BYTES = 12
private const val TAG_BITS = 128

/**
 * Seals with an AES-GCM key that never leaves the Android Keystore. What it seals starts with the nonce the Keystore
 * chose.
 */
object KeystoreCipher : PasswordCipher {
    override fun seal(clear: ByteArray): ByteArray? =
        orNull { sealWith(key() ?: newKey(), clear) } ?: orNull { sealWith(newKey(), clear) }

    override fun open(sealed: ByteArray): ByteArray? = orNull {
        val key = key()
        if (key == null || sealed.size <= NONCE_BYTES) {
            null
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES))
            cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
        }
    }

    private fun sealWith(key: SecretKey, clear: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == NONCE_BYTES) { "the Keystore chose a nonce of ${cipher.iv.size} bytes" }
        return cipher.iv + cipher.doFinal(clear)
    }

    private fun key(): SecretKey? =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.getKey(KEY_ALIAS, null) as SecretKey?

    /** Replaces the key, if there was one: what it sealed can no longer be read, and the app asks for it again. */
    private fun newKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    /** The Keystore fails in three ways: its contents, its file, and its service. */
    private inline fun orNull(operation: () -> ByteArray?): ByteArray? = try {
        operation()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IOException) {
        null
    } catch (_: ProviderException) {
        null
    }
}
