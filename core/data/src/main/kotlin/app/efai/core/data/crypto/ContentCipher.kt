package app.efai.core.data.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts personal text fields (titles, messages, drafts, objects, memory) before they hit disk. */
interface ContentCipher {
    fun encrypt(plain: String): String
    fun decrypt(stored: String): String

    /**
     * Estimated plaintext size (UTF-8 bytes) of [count] stored values whose stored lengths add up to
     * [storedChars], without decrypting them. Used only for planet sizing.
     */
    fun plainLengthEstimate(storedChars: Long, count: Int): Long = storedChars
}

/**
 * AES-256-GCM with a non-exportable key held in the Android Keystore. Each value gets a fresh
 * 12-byte IV; stored form is `e1:` + base64(iv || ciphertext+tag). If the key is lost (e.g. the
 * user cleared credentials) old values cannot be decrypted and are shown as unreadable — they are
 * never silently replaced with other content.
 */
class KeystoreContentCipher(private val alias: String = "efai_content_v1") : ContentCipher {

    private val key: SecretKey by lazy { loadOrCreate() }

    private fun loadOrCreate(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    override fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key)
        val iv = c.iv
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.encodeToString(iv + ct, Base64.NO_WRAP)
    }

    override fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        if (!stored.startsWith(PREFIX)) return stored
        return try {
            val raw = Base64.decode(stored.substring(PREFIX.length), Base64.NO_WRAP)
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw, 0, 12))
            String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w("EfAiData", "A stored value could not be decrypted (${e.javaClass.simpleName})")
            UNREADABLE
        }
    }

    /** `e1:` + base64(12-byte IV + ciphertext + 16-byte tag): about 3/4 of the base64 minus 31 bytes each. */
    override fun plainLengthEstimate(storedChars: Long, count: Int): Long =
        ((storedChars - PREFIX.length.toLong() * count) * 3 / 4 - 28L * count).coerceAtLeast(0L)

    companion object {
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val PREFIX = "e1:"
        const val UNREADABLE = "⚠"
    }
}

/** Test-only pass-through cipher. */
class PlainCipherForTests : ContentCipher {
    override fun encrypt(plain: String) = plain
    override fun decrypt(stored: String) = stored
}
