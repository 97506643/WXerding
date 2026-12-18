package com.luckycry.blackearstud.payment

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/** Synthetic local files only, no user document or Android execution. */
fun main() {
    val fixture = Files.createTempDirectory("blackearstud-owned-media-").toFile()
    val root = File(fixture, PaymentOwnedMediaFile.DIRECTORY).apply { mkdir() }
    val bytes = "non-sensitive fixture bytes".toByteArray()
    val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    val valid = File(root, "$hash.txt").apply { writeBytes(bytes) }
    var count = 0
    fun case(ok: Boolean) { check(ok) { "owned-path case $count" }; count++ }
    case(PaymentOwnedMediaFile.resolve(fixture,valid.absolutePath) == valid)
    for(value in listOf("", "content://fixture/document/7", "file://${valid.absolutePath}",
        "${root.name}/${valid.name}", File(root,"../${root.name}/${valid.name}").absolutePath,
        valid.absolutePath+"\u0000")) case(PaymentOwnedMediaFile.resolve(fixture,value)==null)
    val wrong = File(root,"${"0".repeat(64)}.txt").apply { writeBytes(bytes) }
    case(PaymentOwnedMediaFile.resolve(fixture,wrong.absolutePath) == null)
    val noExtension = File(root,hash).apply { writeBytes(bytes) }
    case(PaymentOwnedMediaFile.resolve(fixture,noExtension.absolutePath) == null)
    val uppercase = File(root,"${hash.uppercase()}.txt").apply { writeBytes(bytes) }
    case(PaymentOwnedMediaFile.resolve(fixture,uppercase.absolutePath) == null)
    val longExtension = File(root,"$hash.abcdefghijklmnop").apply { writeBytes(bytes) }
    case(PaymentOwnedMediaFile.resolve(fixture,longExtension.absolutePath) == null)
    val empty = File(root,"${"1".repeat(64)}.txt").apply { writeBytes(byteArrayOf()) }
    case(PaymentOwnedMediaFile.resolve(fixture,empty.absolutePath) == null)
    val outside = File(fixture,"$hash.txt").apply { writeBytes(bytes) }
    case(PaymentOwnedMediaFile.resolve(fixture,outside.absolutePath) == null)
    val directory = File(root,"${"2".repeat(64)}.txt").apply { mkdir() }
    case(PaymentOwnedMediaFile.resolve(fixture,directory.absolutePath) == null)
    val link = File(root,"${"3".repeat(64)}.txt")
    Files.createSymbolicLink(link.toPath(),valid.toPath())
    case(PaymentOwnedMediaFile.resolve(fixture,link.absolutePath) == null)
    valid.appendText("tampered")
    case(PaymentOwnedMediaFile.resolve(fixture,valid.absolutePath) == null)
    valid.writeBytes(bytes)
    case(PaymentOwnedMediaFile.resolve(fixture,valid.absolutePath) == valid)
    val otherFiles = Files.createTempDirectory("blackearstud-owned-root-").toFile()
    Files.createSymbolicLink(File(otherFiles,PaymentOwnedMediaFile.DIRECTORY).toPath(),root.toPath())
    case(PaymentOwnedMediaFile.resolve(otherFiles,File(otherFiles,"${PaymentOwnedMediaFile.DIRECTORY}/${valid.name}").absolutePath) == null)
    val oversized = File(root,"${"4".repeat(64)}.bin")
    java.io.RandomAccessFile(oversized,"rw").use { it.setLength(PaymentOwnedMediaFile.MAX_BYTES+1L) }
    case(PaymentOwnedMediaFile.resolve(fixture,oversized.absolutePath) == null)
    val alias=File(fixture.parentFile,fixture.name+"-alias")
    Files.createSymbolicLink(alias.toPath(),fixture.toPath())
    case(PaymentOwnedMediaFile.resolve(alias,valid.absolutePath)==valid)
    println("PASS $count real owned-media file guards; synthetic local fixtures, no Android/host execution")
}
