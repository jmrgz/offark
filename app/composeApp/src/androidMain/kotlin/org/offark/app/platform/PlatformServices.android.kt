package org.offark.app.platform

import android.content.Intent
import android.content.res.Resources
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

actual fun nowMillis(): Long = System.currentTimeMillis()

actual fun todayEpochDay(): Long = LocalDate.now().toEpochDay()

actual fun utcOffsetMillis(millis: Long): Long = java.util.TimeZone.getDefault().getOffset(millis).toLong()

actual fun formatDateTime(millis: Long, lang: String): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
        .withLocale(Locale.forLanguageTag(lang))
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

actual fun formatDate(millis: Long, lang: String): String =
    DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.forLanguageTag(lang))
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

actual fun formatTime(millis: Long, lang: String): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .withLocale(Locale.forLanguageTag(lang))
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

actual fun systemRegion(): String? =
    Resources.getSystem().configuration.locales.get(0)?.country?.takeIf { it.length == 2 }?.uppercase()

actual fun shareText(title: String, text: String): Boolean {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    AndroidPlatform.appContext.startActivity(
        Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    return false
}

actual object SecurePlanStore {
    actual val encrypted: Boolean = true
    private const val KEY_ALIAS = "offark_plans_v1"

    private fun dir() = File(AndroidPlatform.appContext.filesDir, "plans").apply { mkdirs() }
    private fun file(id: String) = File(dir(), id.replace(Regex("[^A-Za-z0-9_.-]"), "_") + ".bin")

    /** AES-256 key generated inside the Android Keystore; the key material never leaves it. */
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return gen.generateKey()
    }

    actual suspend fun read(id: String): String? = withContext(Dispatchers.IO) {
        val f = file(id)
        if (!f.exists()) return@withContext null
        runCatching { PlanCipher.open(key(), id, f.readBytes()) }.getOrNull()
    }

    actual suspend fun write(id: String, plain: String) = withContext(Dispatchers.IO) {
        val bytes = PlanCipher.seal(key(), id, plain)
        val target = file(id)
        val tmp = File(dir(), target.name + ".tmp")
        tmp.outputStream().use { it.write(bytes) }
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
        Unit
    }

    actual suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        file(id).delete()
        Unit
    }

    actual suspend fun deleteAll() = withContext(Dispatchers.IO) {
        dir().listFiles()?.forEach { it.delete() }
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS) }
        Unit
    }
}

/**
 * File format of [SecurePlanStore]: [1][12-byte IV][AES-256-GCM ciphertext + 16-byte tag], with the
 * document id as additional authenticated data (a file renamed to another id does not decrypt).
 * Separate from the Keystore so it can be unit-tested with a software key.
 */
internal object PlanCipher {
    const val FORMAT: Byte = 1

    fun seal(key: SecretKey, id: String, plain: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key) // the provider picks a fresh random IV
        cipher.updateAAD(id.toByteArray())
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        check(iv.size == 12)
        return byteArrayOf(FORMAT) + iv + ct
    }

    /** Throws if the data was altered, belongs to another id or another key. */
    fun open(key: SecretKey, id: String, bytes: ByteArray): String {
        require(bytes.size > 13 && bytes[0] == FORMAT)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 1, 12))
        cipher.updateAAD(id.toByteArray())
        return String(cipher.doFinal(bytes, 13, bytes.size - 13), Charsets.UTF_8)
    }
}
