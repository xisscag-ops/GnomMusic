package com.musicgnom.app

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

// Older imports have a timestamp prefix. Never merge different recordings
// merely because their filenames or tags match.
internal fun storePickedAudio(dir: File, name: String, input: InputStream, existing: List<File>): File {
    val tmp = File.createTempFile("pick-", ".tmp", dir)
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        java.security.DigestInputStream(input, digest).use { stream ->
            tmp.outputStream().use { out -> stream.copyTo(out, 65536) }
        }
        require(tmp.length() > 0)
        val hash = digest.digest()
        val prefix = java.math.BigInteger(1, hash).toString(16).padStart(64, '0')
        val target = File(dir, "${prefix}_$name")
        if (target.isFile && target.length() == tmp.length()) return target
        val buffer = ByteArray(65536)
        for (file in existing) {
            if (file.name != name && !file.name.endsWith("_$name")) continue
            if (!file.isFile || file.length() != tmp.length()) continue
            try {
                digest.reset()
                file.inputStream().use { source ->
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                if (hash.contentEquals(digest.digest())) return file
            } catch (_: java.io.IOException) {
                // Scoped storage may only grant access to the selected document.
            }
        }
        check(tmp.renameTo(target))
        return target
    } finally {
        tmp.delete()
    }
}

internal fun Library.addPickedTracks(mixId: String, paths: List<String>): Library {
    val byPath = songs.associateBy { it.path }
    val picked = paths.mapNotNull { byPath[it]?.key }
    if (picked.isEmpty()) return this
    val updated = mixes.map { mix ->
        if (mix.id != mixId || mix.id == FREQUENT) mix
        else mix.copy(keys = (mix.keys + picked).distinct())
    }
    return if (updated == mixes) this else copy(mixes = updated)
}
