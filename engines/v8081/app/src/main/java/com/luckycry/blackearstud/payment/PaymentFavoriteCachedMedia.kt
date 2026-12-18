package com.luckycry.blackearstud.payment

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.LinkOption

/** Existing ordinary files only, beneath the current account's verified favorite-data root.
 * Mirrors official80 a3.s/y's closed type3/4 names without calling its mkdir/VFS helpers.
 * No native favorite sender, remote URI, download, polling or original-file write is used.
 * Returned files remain ordinary voice/video inputs, not native favorite-forward objects.
 */
internal object PaymentFavoriteCachedMedia {
    data class Data(val type:Int,val dataId:String,val extension:String,val md5:String,val size:Long)
    private val id=Regex("[A-Za-z0-9_-]{1,128}")
    private val extension=Regex("[A-Za-z0-9]{0,12}")
    private val hash=Regex("[a-fA-F0-9]{32}")
    private const val MAX_CACHE_BYTES=128L*1024*1024
    private const val MAX_ENTRIES=4096

    /** Zero-write probe. No directory is created in the native cache, including on misses.
     * The root is supplied only by the captured current-account host root contract, not settings.
     */
    fun source(root:File,data:Data):File? = runCatching {
        require(data.type in setOf(3,4) && id.matches(data.dataId) && extension.matches(data.extension))
        require(hash.matches(data.md5) && data.size in 1L..PaymentOwnedMediaFile.MAX_BYTES)
        if(data.type==3)require(data.size<=PaymentAmrNb.MAX_BYTES)
        require(root.isAbsolute && root.path.length<=4096 && root.isDirectory)
        // Legitimate /sdcard aliases belong to the trusted native root only. All descendants
        // must be canonical ordinary files; never normalize a metadata-supplied path traversal.
        val canonical=root.canonicalFile
        require(canonical.parentFile!=null && canonical.isDirectory)
        val bucket=File(canonical,(data.dataId.hashCode() and 255).toString())
        require(bucket.isDirectory && bucket.absoluteFile==bucket.canonicalFile && bucket.parentFile==canonical)
        val suffix=if(data.extension.isEmpty())"" else ".${data.extension}"
        val primary=File(bucket,data.dataId+suffix)
        val fallback=File(bucket,digest("MD5",(data.md5+data.dataId).toByteArray(Charsets.UTF_8))+suffix)
        // Follow the exact native precedence. An existing but corrupt primary is not permission
        // to silently choose a different object, and symlinks are rejected before opening.
        val candidate=if(Files.exists(primary.toPath(),LinkOption.NOFOLLOW_LINKS))primary else fallback
        require(candidate.absoluteFile==candidate.canonicalFile && candidate.parentFile==bucket)
        require(candidate.isFile && candidate.length()==data.size)
        candidate
    }.getOrNull()

    /** Bounded read/hash, then materialize a content-addressed private copy. Call from IO.
     * Original cache files and directories are never changed, created, removed or downloaded.
     * False/throwing context checks reject; a copy already created can remain after cancellation.
     */
    fun materialize(filesDir:File,root:File,data:Data,isCurrent:()->Boolean):File? = runCatching {
        fun current(){check(!Thread.currentThread().isInterrupted && isCurrent()){"Favorite preparation cancelled"}}
        current()
        val file=source(root,data)?:return null
        val stamp=file.lastModified()
        val bytes=ByteArrayOutputStream(minOf(data.size,65536L).toInt()).use { output ->
            FileInputStream(file).use { input ->
                val buffer=ByteArray(16384)
                while(true) {
                    current()
                    val n=input.read(buffer)
                    if(n<0)break
                    require(n>0 && output.size().toLong()+n<=data.size)
                    output.write(buffer,0,n)
                }
            }
            output.toByteArray()
        }
        current()
        require(bytes.size.toLong()==data.size && source(root,data)==file && file.lastModified()==stamp)
        require(digest("MD5",bytes).equals(data.md5,true))
        if(data.type==3)require(PaymentAmrNb.durationMillis(bytes)!=null)
        else require(bytes.size>=12 && bytes.copyOfRange(4,8).contentEquals("ftyp".toByteArray(Charsets.US_ASCII)))
        // Magic-only prefilter, NOT proof of a valid MP4. Materialization can succeed for an
        // invalid container; the existing video bridge validates real tracks/time before send.
        current()
        store(filesDir,bytes,if(data.type==3)"amr" else "mp4",::current)
    }.getOrNull()

    @Synchronized private fun store(filesDir:File,bytes:ByteArray,ext:String,current:()->Unit):File {
        current()
        val parent=filesDir.canonicalFile
        require(parent.isDirectory)
        val root=File(parent,PaymentOwnedMediaFile.DIRECTORY)
        require(root.absoluteFile==root.canonicalFile && root.parentFile==parent)
        require((root.isDirectory||root.mkdir())&&root.isDirectory)
        val target=File(root,"${digest("SHA-256",bytes)}.$ext")
        require(target.absoluteFile==target.canonicalFile && target.parentFile==root)
        if(target.exists()) {
            val existing=PaymentOwnedMediaFile.resolve(filesDir,target.path)?:error("Existing private media invalid")
            require(existing.length()==bytes.size.toLong());current();return existing
        }
        val entries=root.listFiles()?:error("Private media unreadable")
        require(entries.size<MAX_ENTRIES)
        var used=0L
        for(entry in entries) {
            current()
            require(entry.isFile && entry.absoluteFile==entry.canonicalFile && entry.name.matches(Regex("[a-f0-9]{64}\\.[a-z0-9]{1,12}")))
            used=Math.addExact(used,entry.length())
        }
        require(used<=MAX_CACHE_BYTES-bytes.size)
        current();require(target.createNewFile())
        try {
            require(target.absoluteFile==target.canonicalFile)
            FileOutputStream(target).use{stream->current();stream.write(bytes);stream.flush();stream.fd.sync()}
            require(target.length()==bytes.size.toLong() && target.absoluteFile==target.canonicalFile)
            current()
        } catch(error:Throwable) {
            // Only a just-created module-owned file is eligible for cleanup, never a cache source.
            if(target.absoluteFile==target.canonicalFile && target.parentFile==root && target.isFile)target.delete()
            throw error
        }
        return PaymentOwnedMediaFile.resolve(filesDir,target.path)?:error("Private copy verification failed")
    }
    private fun digest(algorithm:String,bytes:ByteArray)=MessageDigest.getInstance(algorithm).digest(bytes)
        .joinToString(""){"%02x".format(it.toInt() and 255)}
}
