package org.offark.app.kit.pc

import com.android.apksig.ApkVerifier
import com.android.apksig.apk.ApkUtils
import com.android.apksig.internal.apk.AndroidBinXmlParser
import com.android.apksig.util.DataSources
import org.offark.app.kit.KitManifest
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * APK facts on the PC, what PackageManager gives the phone (KitEngine.apkFactsOf): package, version and the
 * SHA-256 of the signing certificate(s), as `apksigner verify --print-certs` prints them. Uses apksig, the
 * library behind apksigner (Apache-2.0): the signature is really verified (v1 to v3.1), so a damaged or
 * altered APK has no signers and fails the catalogue's pinned signer check, as on the phone.
 */
object PcApk {
    private const val VERSION_NAME_ATTR = 0x0101021c
    private const val MIN_SDK = 26

    /** Facts of [file], or null when it is not an APK at all. */
    fun facts(file: File): KitManifest.ApkFacts? {
        if (!file.isFile) return null
        val manifest = runCatching { RandomAccessFile(file, "r").use { ApkUtils.getAndroidManifest(DataSources.asDataSource(it)) } }.getOrNull()
        val signers = runCatching {
            val b = ApkVerifier.Builder(file)
            // Without a readable manifest (never in a real APK) check as the oldest phone OffArk runs on.
            if (manifest == null) b.setMinCheckedPlatformVersion(MIN_SDK)
            val r = b.build().verify()
            if (r.isVerified) r.signerCertificates.map { sha256(it.encoded) } else emptyList()
        }.getOrDefault(emptyList())
        if (manifest == null && signers.isEmpty()) return null
        val pkg = manifest?.let { runCatching { ApkUtils.getPackageNameFromBinaryAndroidManifest(it.duplicate()) }.getOrNull() }
        val code = manifest?.let { runCatching { ApkUtils.getLongVersionCodeFromBinaryAndroidManifest(it.duplicate()) }.getOrNull() }
        val name = manifest?.let { runCatching { versionName(it.duplicate()) }.getOrNull() }
        return KitManifest.ApkFacts(pkg, code, name, signers)
    }

    /** android:versionName of the <manifest> element (a plain string in every release build). */
    private fun versionName(xml: ByteBuffer): String? {
        val p = AndroidBinXmlParser(xml)
        while (true) {
            when (p.next()) {
                AndroidBinXmlParser.EVENT_END_DOCUMENT -> return null
                AndroidBinXmlParser.EVENT_START_ELEMENT -> if (p.depth == 1 && p.name == "manifest") {
                    for (i in 0 until p.attributeCount) {
                        if (p.getAttributeNameResourceId(i) == VERSION_NAME_ATTR &&
                            p.getAttributeValueType(i) == AndroidBinXmlParser.VALUE_TYPE_STRING) return p.getAttributeStringValue(i)
                    }
                    return null
                }
            }
        }
    }

    private fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}
