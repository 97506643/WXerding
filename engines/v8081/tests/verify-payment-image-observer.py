#!/usr/bin/env python3
"""Compile and test the actual image observer against JVM substitutes.

No Android, WeChat, JNI, network, real media, account access or sends run.
"""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile


STUBS = {
    "Handler.kt": """package android.os

import java.util.PriorityQueue

class Handler {
    private class Entry(val at: Long, val sequence: Long, val work: Runnable)

    private val queue = PriorityQueue(compareBy<Entry>({ it.at }, { it.sequence }))
    private var sequence = 0L
    private var now = 0L
    var rejectDelayed = false
    var rejectImmediate = false

    @Synchronized fun post(work: Runnable): Boolean =
        !rejectImmediate && enqueue(work, 0)

    @Synchronized fun postDelayed(work: Runnable, delay: Long): Boolean =
        !rejectDelayed && enqueue(work, delay)

    private fun enqueue(work: Runnable, delay: Long): Boolean =
        queue.add(Entry(now + delay, sequence++, work))

    @Synchronized fun removeCallbacks(work: Runnable) {
        queue.removeIf { it.work === work }
    }

    @Synchronized fun pending(): Int = queue.size

    fun drain() {
        repeat(1000) {
            val next = synchronized(this) {
                if (queue.peek()?.let { it.at <= now } == true) queue.remove() else null
            } ?: return
            next.work.run()
        }
        error("Handler failed to finish draining")
    }

    fun advance(elapsed: Long) {
        synchronized(this) { now += elapsed }
        drain()
    }
}
""",
    "XposedInterface.kt": """package io.github.libxposed.api

import java.lang.reflect.Member

interface XposedInterface {
    fun hook(member: Member): HookBuilder

    interface HookBuilder {
        fun setId(id: String): HookBuilder
        fun intercept(interceptor: (Chain) -> Any?): HookHandle
    }

    interface Chain {
        val args: List<Any?>
        fun proceed(): Any?
    }

    interface HookHandle {
        fun unhook()
    }
}
""",
    "ImageParams.kt": """package wb0

class l(path: String, from: String, to: String, source: String) {
    private val a = path
    private val c = from
    private val d = to
    private val l = source
}

// The obfuscated static field is the ABI. A misleading name on a distinct
// enum member ensures the observer really binds field d.
enum class n {
    NativeSuccess, Success, Cancel, AlreadySendError, CgiError;

    companion object {
        @JvmField val d: n = NativeSuccess
    }
}

class m(status: n?, owner: l, local: Long, image: Long) {
    private val a = status
    private val b = owner
    private val c = local
    private val d = image
}

class h
""",
    "Flow.kt": """package kotlinx.coroutines.flow
interface k
""",
    "ImageManager.kt": """package ac0

import kotlinx.coroutines.flow.k
import wb0.l

class w {
    val flow: k = object : k {}
    val calls = mutableListOf<l>()

    fun tk(params: l): k {
        calls += params
        return flow
    }
}
""",
    "ResultDispatcher.kt": """package jc0

import wb0.h
import wb0.l
import wb0.m

class v1 {
    var calls = 0
    var failure: RuntimeException? = null

    @Suppress("UNUSED_PARAMETER")
    fun a8(params: l, finishEvent: h, sendRawResult: m?, notify: Boolean) {
        calls++
        failure?.let { throw it }
    }
}
""",
    "Outcome.kt": """package com.luckycry.blackearstud.payment

// Only the surrounding sender's result type is substituted.
internal class PaymentMediaReply80 {
    enum class Outcome { ACCEPTED, SUBMITTED_UNKNOWN, NOT_SUBMITTED }
}
""",
}


def artifact(cache, group, name, version):
    candidates = list((cache / group / name / version).glob(f"*/{name}-{version}.jar"))
    if len(candidates) != 1:
        raise RuntimeError(f"Expected one cached {name} {version} jar")
    return str(candidates[0])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache", type=Path, required=True)
    cache = parser.parse_args().cache
    project = Path(__file__).resolve().parents[1]
    observer = (
        project / "app/src/main/java/com/luckycry/blackearstud/payment"
        / "PaymentImageResultObserver80.kt"
    )
    test = project / "tests/payment-image-observer.test.kt"
    source_hash = hashlib.sha256(observer.read_bytes()).hexdigest()
    kotlin = "org.jetbrains.kotlin"
    version = "2.4.20"
    stdlib = artifact(cache, kotlin, "kotlin-stdlib", version)
    annotations = artifact(cache, "org.jetbrains", "annotations", "13.0")
    compiler = os.pathsep.join([
        artifact(cache, kotlin, "kotlin-compiler-embeddable", version),
        stdlib,
        annotations,
        artifact(cache, "org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"),
        artifact(cache, kotlin, "kotlin-reflect", "1.6.10"),
    ])
    dependencies = os.pathsep.join([stdlib, annotations])

    with tempfile.TemporaryDirectory(prefix="blackearstud-image-observer-") as directory:
        work = Path(directory)
        substitutes = []
        for name, content in STUBS.items():
            path = work / name
            path.write_text(content, encoding="utf-8")
            substitutes.append(str(path))

        classes = work / "classes"
        subprocess.run([
            "java", "-Xmx512m", "-cp", compiler,
            "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
            "-no-stdlib", "-no-reflect", "-jvm-target", "17",
            "-classpath", dependencies, "-d", str(classes),
            str(observer), *substitutes, str(test),
        ], check=True, timeout=120)
        subprocess.run([
            "java", "-Xmx256m", "-cp", os.pathsep.join([str(classes), dependencies]),
            "com.luckycry.blackearstud.payment.Payment_image_observer_testKt",
        ], check=True, timeout=30)

    if hashlib.sha256(observer.read_bytes()).hexdigest() != source_hash:
        raise RuntimeError("Observer changed during verification. Rerun on the current source.")
    print("Real observer compiled with synthetic JVM hooks and host classes. No device or send verification.")


if __name__ == "__main__":
    main()
