package com.luckycry.blackearstud.payment

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/** Real bounded file/path/copy code with generated local fixtures, not Android/VFS/host tests. */
fun main(){
    var checks=0
    fun case(ok:Boolean,label:String){check(ok){"Favorite cache $checks: $label"};checks++}
    fun md5(b:ByteArray)=MessageDigest.getInstance("MD5").digest(b).joinToString(""){"%02x".format(it.toInt() and 255)}
    val work=Files.createTempDirectory("blackearstud-favorite-cache-").toFile()
    var fixture=0
    data class Fixture(val files:File,val native:File,val data:PaymentFavoriteCachedMedia.Data,val file:File,val bytes:ByteArray)
    val voice="#!AMR\n".toByteArray()+byteArrayOf(0x3c)+ByteArray(31)
    // Deliberately NOT a playable MP4: helper tests only copy/hash plus weak magic prefilter.
    // The Android video sender's track/container validation is not executed by these JVM fixtures.
    val video=byteArrayOf(0,0,0,24)+"ftypisom".toByteArray()+ByteArray(20)
    fun make(type:Int=3,bytes:ByteArray=voice,extension:String=if(type==3)"amr" else "mp4",fallback:Boolean=false):Fixture {
        val base=File(work,"case-${fixture++}").apply{check(mkdir())}
        val files=File(base,"files").apply{check(mkdir())};val root=File(base,"favorite").apply{check(mkdir())}
        val data=PaymentFavoriteCachedMedia.Data(type,"favoriteId-123",extension,md5(bytes),bytes.size.toLong())
        val bucket=File(root,(data.dataId.hashCode() and 255).toString()).apply{check(mkdir())}
        val name=(if(fallback)md5((data.md5+data.dataId).toByteArray())else data.dataId)+(if(extension.isEmpty())"" else ".$extension")
        val file=File(bucket,name).apply{writeBytes(bytes)}
        return Fixture(files,root,data,file,bytes)
    }
    for(type in listOf(3,4))for(fallback in listOf(false,true))for(ext in listOf("","AMR","bin")){
        val f=make(type,if(type==3)voice else video,ext,fallback)
        val before=f.file.readBytes();val stamp=f.file.lastModified()
        case(PaymentFavoriteCachedMedia.source(f.native,f.data)==f.file,"closed primary/fallback name resolution")
        val owned=PaymentFavoriteCachedMedia.materialize(f.files,f.native,f.data){true}
        case(owned!=null&&owned.extension==(if(type==3)"amr" else "mp4"),"materialized correct output kind")
        case(owned?.readBytes()?.contentEquals(f.bytes)==true,"exact bytes copied")
        case(owned!=null&&PaymentOwnedMediaFile.resolve(f.files,owned.path)==owned,"existing owned resolver accepts copy")
        case(f.file.readBytes().contentEquals(before)&&f.file.lastModified()==stamp,"native source unchanged")
        case(owned==PaymentFavoriteCachedMedia.materialize(f.files,f.native,f.data){true},"duplicate content reuses validated owned file")
    }
    val safe=make()
    for(id in listOf("","../escape","path/child","file:name","x\\y","x\u0000","x".repeat(129),"中文"))
        case(PaymentFavoriteCachedMedia.source(safe.native,safe.data.copy(dataId=id))==null,"data ID cannot be a path")
    for(ext in listOf("../amr","amr/other",".amr","amr\u0000","x".repeat(13),"a:b","amr "))
        case(PaymentFavoriteCachedMedia.source(safe.native,safe.data.copy(extension=ext))==null,"extension closed alphabet")
    for(hash in listOf("","x".repeat(32),"../escape",safe.data.md5+"0"))
        case(PaymentFavoriteCachedMedia.source(safe.native,safe.data.copy(md5=hash))==null,"requires trustworthy full hash metadata")
    for(size in listOf(0L,-1L,safe.data.size+1,PaymentOwnedMediaFile.MAX_BYTES+1))
        case(PaymentFavoriteCachedMedia.source(safe.native,safe.data.copy(size=size))==null,"actual declared length must agree")
    for(type in listOf(0,1,2,5,8,16))
        case(PaymentFavoriteCachedMedia.source(safe.native,safe.data.copy(type=type))==null,"only limited voice/video subset")
    val missing=File(work,"not-created")
    case(PaymentFavoriteCachedMedia.source(missing,safe.data)==null&&!missing.exists(),"probe never creates missing source root")
    val noBucket=File(work,"no-bucket").apply{mkdir()}
    case(PaymentFavoriteCachedMedia.source(noBucket,safe.data)==null&&noBucket.listFiles()!!.isEmpty(),"probe never creates bucket")
    val primaryBad=make(fallback=true)
    val primary=File(primaryBad.file.parentFile,primaryBad.data.dataId+".amr").apply{writeBytes(ByteArray(voice.size))}
    case(PaymentFavoriteCachedMedia.materialize(primaryBad.files,primaryBad.native,primaryBad.data){true}==null,"bad primary cannot select valid alternate")
    case(primaryBad.file.readBytes().contentEquals(voice)&&primary.readBytes().all{it==0.toByte()},"both native files untouched")
    val tampered=make();tampered.file.writeBytes(ByteArray(voice.size))
    case(PaymentFavoriteCachedMedia.materialize(tampered.files,tampered.native,tampered.data){true}==null,"digest mismatch rejects same-size bytes")
    case(!File(tampered.files,PaymentOwnedMediaFile.DIRECTORY).exists(),"failed verification no private file")
    val silk=make(bytes="#!SILK_V3fake".toByteArray())
    case(PaymentFavoriteCachedMedia.materialize(silk.files,silk.native,silk.data){true}==null,"SILK not renamed as AMR")
    val notMp4=make(type=4,bytes=ByteArray(128))
    case(PaymentFavoriteCachedMedia.materialize(notMp4.files,notMp4.native,notMp4.data){true}==null,"video must have MP4 file-type box before sender validation")
    val cancelled=make();var calls=0
    case(PaymentFavoriteCachedMedia.materialize(cancelled.files,cancelled.native,cancelled.data){false}==null,"cancel before read")
    case(cancelled.files.listFiles()!!.isEmpty(),"initial cancellation no private writes")
    case(PaymentFavoriteCachedMedia.materialize(cancelled.files,cancelled.native,cancelled.data){++calls<3}==null,"cancel during reading")
    case(cancelled.file.readBytes().contentEquals(voice),"cancellation never removes original")
    case(PaymentFavoriteCachedMedia.materialize(cancelled.files,cancelled.native,cancelled.data){error("unavailable-context")}==null,"context errors fail closed")
    Thread.currentThread().interrupt()
    case(PaymentFavoriteCachedMedia.materialize(cancelled.files,cancelled.native,cancelled.data){true}==null,"interrupted worker rejects")
    Thread.interrupted()
    val linkFile=make();val genuine=File(linkFile.file.parentFile,"genuine").apply{writeBytes(voice)}
    check(linkFile.file.delete());Files.createSymbolicLink(linkFile.file.toPath(),genuine.toPath())
    case(PaymentFavoriteCachedMedia.source(linkFile.native,linkFile.data)==null,"source file symlink rejected")
    val dangling=make(fallback=true)
    val danglingPrimary=File(dangling.file.parentFile,dangling.data.dataId+".amr")
    Files.createSymbolicLink(danglingPrimary.toPath(),File(dangling.file.parentFile,"absent-target").toPath())
    case(PaymentFavoriteCachedMedia.source(dangling.native,dangling.data)==null,"dangling primary symlink must not fall through to valid alternate")
    case(PaymentFavoriteCachedMedia.materialize(dangling.files,dangling.native,dangling.data){true}==null,"dangling primary fails before any copy")
    case(dangling.files.listFiles()!!.isEmpty()&&dangling.file.readBytes().contentEquals(voice),"dangling primary rejection leaves fallback source and owned directory untouched")
    val linkBucket=make();val moved=File(linkBucket.native,"moved-bucket")
    check(linkBucket.file.parentFile.renameTo(moved));Files.createSymbolicLink(linkBucket.file.parentFile.toPath(),moved.toPath())
    case(PaymentFavoriteCachedMedia.source(linkBucket.native,linkBucket.data)==null,"source bucket symlink rejected")
    val ownedLink=make();val outside=File(ownedLink.files.parentFile,"outside").apply{mkdir()}
    Files.createSymbolicLink(File(ownedLink.files,PaymentOwnedMediaFile.DIRECTORY).toPath(),outside.toPath())
    case(PaymentFavoriteCachedMedia.materialize(ownedLink.files,ownedLink.native,ownedLink.data){true}==null&&outside.listFiles()!!.isEmpty(),"private root symlink rejected without outside write")
    val corruptOwned=make();val first=PaymentFavoriteCachedMedia.materialize(corruptOwned.files,corruptOwned.native,corruptOwned.data){true}!!
    first.writeBytes(ByteArray(first.length().toInt()))
    case(PaymentFavoriteCachedMedia.materialize(corruptOwned.files,corruptOwned.native,corruptOwned.data){true}==null,"existing private copy never overwritten on corruption")
    case(first.readBytes().all{it==0.toByte()},"corrupt existing file preserved, not truncated/replaced")
    val quota=make();val cache=File(quota.files,PaymentOwnedMediaFile.DIRECTORY).apply{mkdir()}
    java.io.RandomAccessFile(File(cache,"0".repeat(64)+".mp4"),"rw").use{it.setLength(128L*1024*1024)}
    case(PaymentFavoriteCachedMedia.materialize(quota.files,quota.native,quota.data){true}==null,"128MiB cache bound")
    case(cache.listFiles()!!.size==1,"full cache not evicted to make room")
    val unknownEntry=make();File(unknownEntry.files,PaymentOwnedMediaFile.DIRECTORY).apply{mkdir();File(this,"foreign").writeText("x")}
    case(PaymentFavoriteCachedMedia.materialize(unknownEntry.files,unknownEntry.native,unknownEntry.data){true}==null,"unrecognized private entries fail closed")
    println("PASS $checks actual favorite-cache materialization checks; generated local fixtures only, no Android/VFS/host/financial execution")
    println("Synthetic fixture directory: $work")
}
