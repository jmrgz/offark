package org.offark.app.kit.pc

import org.offark.app.BuildConfig
import org.offark.app.kit.FileKitStorage
import org.offark.app.kit.KitManifest
import org.offark.app.kit.KitPlatform
import org.offark.app.kit.KitStorage
import java.io.File
import java.net.NetworkInterface
import java.nio.file.Files

/** Version of the PC kit builder: the app's own (same engine, same catalogue). */
val PC_BUILDER_VERSION: String get() = BuildConfig.VERSION_NAME

/**
 * The phone's KitPlatform on a PC: the OffArk APK to put in the kit is a file given by the user (the phone
 * copies its own installed APK), APK facts come from [PcApk], "online" means some network interface is up.
 */
class PcKitPlatform(
    private val offarkApk: File? = null,
    private val onlineCheck: () -> Boolean = ::anyNetworkUp,
) : KitPlatform {
    private val selfFacts by lazy { offarkApk?.takeIf { it.isFile }?.let { PcApk.facts(it) } }

    /** The version of the OffArk APK that goes into the kit (its file name is apk/offark-<version>.apk). */
    override val appVersionName: String get() = selfFacts?.versionName ?: PC_BUILDER_VERSION
    override val builderName: String get() = "offark-builder-pc $PC_BUILDER_VERSION"

    override fun selfApk(): File? = offarkApk?.takeIf { it.isFile && it.canRead() }

    private val cache = HashMap<String, KitManifest.ApkFacts?>()

    override fun apkFacts(storage: KitStorage, path: String, sha256: String): KitManifest.ApkFacts? = synchronized(cache) {
        cache.getOrPut(sha256) { storage.readablePath(path)?.let { PcApk.facts(File(it)) } }
    }

    override fun online(): Boolean = onlineCheck()

    companion object {
        /** Any interface up that is not loopback (cable, wifi, phone tethering): the run pauses without one. */
        fun anyNetworkUp(): Boolean = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().any { it.isUp && !it.isLoopback && it.inetAddresses.hasMoreElements() }
        }.getOrDefault(true)
    }
}

/**
 * The kit folder on the PC: a plain [FileKitStorage], except that free space is read from the nearest
 * existing folder (a dry run must not create the OffArk folder) and [fileSystem] tells exFAT from FAT32.
 */
class PcKitStorage(val root: File, private val inner: FileKitStorage = FileKitStorage(root)) : KitStorage by inner {
    override val name: String get() = root.absolutePath

    override fun freeBytes(): Long {
        var f: File? = root.absoluteFile
        while (f != null && !f.exists()) f = f.parentFile
        return f?.usableSpace ?: -1
    }

    /** "exFAT", "FAT32", "NTFS", "ext4"…, or null when unknown. */
    val fileSystem: String? get() = runCatching {
        var f: File? = root.absoluteFile
        while (f != null && !f.exists()) f = f.parentFile
        Files.getFileStore(f!!.toPath()).type()
    }.getOrNull()

    val isFat32: Boolean get() = fileSystem?.let { it.equals("FAT32", true) || it.equals("vfat", true) || it.equals("msdos", true) } == true
}
