package org.offark.app.kit.pc

import java.io.RandomAccessFile
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The PC reads APK signers like the phone's PackageManager: verified, or none. */
class PcApkTest {
    @Test
    fun signerOfASignedApkAndNoneWhenAltered() {
        val dir = Files.createTempDirectory("pcapk").toFile()
        try {
            val key = PcTestSupport.signingKey(dir)
            val apk = PcTestSupport.signedApk(dir, key)
            val facts = PcApk.facts(apk)!!
            assertEquals(listOf(key.certSha256), facts.signerSha256)
            assertEquals("org.offark.test", facts.packageName)
            assertEquals(12L, facts.versionCode)
            assertEquals("1.2", facts.versionName)

            // One byte changed inside the signed content: no signer at all (fails a pinned check)
            val bad = apk.copyTo(dir.resolve("bad.apk"))
            RandomAccessFile(bad, "rw").use { f -> f.seek(60); val b = f.read(); f.seek(60); f.write(b xor 0xff) }
            assertTrue(PcApk.facts(bad)?.signerSha256.orEmpty().isEmpty())

            // Not an APK
            assertNull(PcApk.facts(dir.resolve("x.p12").apply { writeText("nope") }))
        } finally { dir.deleteRecursively() }
    }
}
