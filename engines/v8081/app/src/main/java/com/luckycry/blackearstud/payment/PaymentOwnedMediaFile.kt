package com.luckycry.blackearstud.payment

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/** Only materialized, content-addressed private imports are eligible as outbound media. */
internal object PaymentOwnedMediaFile {
    const val DIRECTORY = "blackearstud-reply-media"
    const val MAX_BYTES = 25L * 1024L * 1024L
    private val ownedName = Regex("([0-9a-f]{64})\\.([a-z0-9]{1,12})")

    /** Pure file validation; no URI resolution, filesystem writes, or automatic import. */
    fun resolve(filesDir: File, value: String): File? = runCatching {
        if (value.isBlank() || value.length > 4096 || value.contains('\u0000')) return null
        // Android may expose filesDir through a legitimate /data/data vs /data/user/0 alias.
        // Resolve that trusted parent first; still reject a symlink in our owned subdirectory.
        val root = File(filesDir.canonicalFile, DIRECTORY).absoluteFile
        // Reject symlinks in both root and file, and do not normalize traversal into an accepted path.
        if (!root.isDirectory || root.canonicalFile != root) return null
        val file = File(value)
        if (!file.isAbsolute || file.absoluteFile != file.canonicalFile || file.parentFile != root) return null
        val expected = ownedName.matchEntire(file.name)?.groupValues?.get(1) ?: return null
        val size = file.length()
        if (!file.isFile || size !in 1L..MAX_BYTES) return null
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            var count = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                count += read
                if (count > MAX_BYTES) return null
                digest.update(buffer, 0, read)
            }
            if (count != size) return null
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        if (actual != expected || file.length() != size || file.canonicalFile != file) null else file
    }.getOrNull()
}
