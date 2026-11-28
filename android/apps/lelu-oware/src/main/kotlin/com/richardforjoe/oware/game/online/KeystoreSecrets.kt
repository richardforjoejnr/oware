package com.richardforjoe.oware.game.online

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The phone's own safe for small secrets, the twin of the iOS `Keychain`: each value is
 * encrypted (AES-256, GCM) with a key that the Android Keystore makes and never gives out, and
 * the encrypted bytes are kept in a file in the app's own folder. The key stays on this phone:
 * a copy of the file on another phone cannot be read. (The app is not backed up either:
 * `allowBackup` is off.)
 *
 * Anything that goes wrong (no Keystore, a key lost after a restore, a damaged file) reads as
 * "nothing kept" and writes as "could not be kept": the callers then keep nothing, as on iOS.
 */
class KeystoreSecrets(private val folder: File, private val alias: String = "lelu-oware-online") : SecretStore {
    private fun file(key: String) = File(folder, "$key.secret")

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    override fun read(key: String): ByteArray? = try {
        val bytes = file(key).takeIf { it.isFile }?.readBytes()
        if (bytes == null || bytes.size <= IV_BYTES) {
            null
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
        }
    } catch (_: Exception) {
        null
    }

    override fun write(data: ByteArray, key: String): Boolean = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        // The Keystore chooses the 12 bytes that start each message; they are kept in front of it.
        val iv = cipher.iv
        iv.size == IV_BYTES && writeWhole(file(key), iv + cipher.doFinal(data))
    } catch (_: Exception) {
        false
    }

    override fun remove(key: String) {
        file(key).delete()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
