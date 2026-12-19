package org.offark.app.kit

/** Whether the files in the packs folder still match its manifest (path -> size), F79. */
object PackIndex {
    fun changed(manifest: Map<String, Long>, onDisk: Map<String, Long>): Boolean =
        manifest.keys != onDisk.keys || manifest.any { (path, size) -> size >= 0 && onDisk[path] != size }
}
