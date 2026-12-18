package com.luckycry.blackearstud.payment

import android.os.Handler
import com.luckycry.blackearstud.payment.PaymentMediaReply80.Outcome
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Member
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import wb0.h as c
import wb0.l as g
import wb0.m as h
import wb0.n as i

private class FakeApi : XposedInterface {
    private val hooks = mutableMapOf<Member, (XposedInterface.Chain) -> Any?>()
    var failAt: String? = null
    var installs = 0
        private set
    var unhooks = 0
        private set
    val active get() = hooks.size

    override fun hook(member: Member): XposedInterface.HookBuilder =
        object : XposedInterface.HookBuilder {
            private lateinit var id: String

            override fun setId(id: String): XposedInterface.HookBuilder = apply { this.id = id }

            override fun intercept(interceptor: (XposedInterface.Chain) -> Any?): XposedInterface.HookHandle {
                installs++
                if (id == failAt) error("injected hook installation failure")
                check(hooks.put(member, interceptor) == null)
                return object : XposedInterface.HookHandle {
                    override fun unhook() {
                        check(hooks.remove(member) === interceptor)
                        unhooks++
                    }
                }
            }
        }

    fun fire(member: Member, args: List<Any?>, original: () -> Any?): Any? {
        val hook = hooks[member] ?: return original()
        var originalCalls = 0
        val chain = object : XposedInterface.Chain {
            override val args = args

            override fun proceed(): Any? {
                check(++originalCalls == 1)
                return original()
            }
        }
        try {
            return hook(chain)
        } finally {
            check(originalCalls == 1) { "Observer did not preserve original invocation" }
        }
    }
}

private const val ACCOUNT = "test-account"
private const val TALKER = "test-chat"
private const val PATH = "/synthetic/image.png"
private const val SOURCE = "msg_mgr_send_img"
private const val TIMEOUT = 120_000L
private val unknown = Outcome.SUBMITTED_UNKNOWN
private val accepted = Outcome.ACCEPTED

private fun request(
    path: String = PATH,
    from: String = ACCOUNT,
    to: String = TALKER,
    source: String = SOURCE
): g = g(path, from, to, source)

private fun success(owner: g): h = h(i.d, owner, 101L, 102L)

private class Fixture {
    val api = FakeApi()
    val handler = Handler()
    val manager = ac0.w()
    val dispatcher = jc0.v1()
    val outcomes = mutableListOf<Outcome>()
    val warnings = mutableListOf<String>()
    var account = ACCOUNT
    var current = true
    var sends = 0
        private set

    val observer = PaymentImageResultObserver80(
        api, g::class.java.classLoader, handler, { account }
    ) { stage, _ -> warnings += stage }

    private val enter = ac0.w::class.java.getDeclaredMethod("tk", g::class.java)
    private val finish = jc0.v1::class.java.getDeclaredMethod(
        "a8", g::class.java, c::class.java, h::class.java, Boolean::class.javaPrimitiveType
    )

    fun enter(params: g) {
        val result = api.fire(enter, listOf(params)) { manager.tk(params) }
        check(result === manager.flow) { "Observer changed the original flow return value" }
    }

    fun finish(params: g, result: h? = success(params), notify: Boolean = false) {
        val event = c()
        api.fire(finish, listOf(params, event, result, notify)) {
            dispatcher.a8(params, event, result, notify)
            null
        }
    }

    fun observe(onOutcome: (Outcome) -> Unit = { outcomes += it }, send: () -> Unit) {
        observer.observe(ACCOUNT, TALKER, PATH, { current }, onOutcome) {
            sends++
            send()
        }
    }

    fun expect(vararg values: Outcome) {
        handler.drain()
        check(outcomes == values.toList()) { "Expected ${values.toList()}, observed $outcomes" }
    }
}

fun main() {
    var cases = 0
    fun scenario(name: String, run: Fixture.() -> Unit) {
        val fixture = Fixture()
        try {
            fixture.run()
            cases++
        } catch (failure: Throwable) {
            throw AssertionError("Image observer case failed: $name", failure)
        } finally {
            fixture.observer.dispose()
        }
    }

    scenario("synchronous result waits for the original send to return") {
        val params = request()
        observe {
            enter(params)
            finish(params)
            expect()
        }
        check(sends == 1 && manager.calls.single() === params && dispatcher.calls == 1)
        expect(accepted)
        check(handler.pending() == 0)
    }

    scenario("async result correlates by reference, not equal request fields") {
        val params = request()
        val unrelated = request()
        observe { enter(params) }
        finish(unrelated)
        expect()
        val result = FutureTask<Unit> { finish(params, notify = true) }
        Thread(result).apply { isDaemon = true; start() }
        result.get(5, TimeUnit.SECONDS)
        check(outcomes.isEmpty()) { "Result callback ran inline on the producer thread" }
        expect(accepted)
        finish(params)
        handler.advance(TIMEOUT)
        expect(accepted)
    }

    val rejected: List<Pair<String, (g) -> h?>> = listOf(
        "cancel with positive IDs" to { h(i.Cancel, it, 101L, 102L) },
        "already-send error with positive IDs" to { h(i.AlreadySendError, it, 101L, 102L) },
        "success-shaped enum outside field d" to { h(i.Success, it, 101L, 102L) },
        "unknown status" to { h(i.CgiError, it, 101L, 102L) },
        "null status" to { h(null, it, 101L, 102L) },
        "result owner is another instance" to { success(request()) },
        "null result" to { null },
        "zero local ID" to { h(i.d, it, 0L, 102L) },
        "zero image ID" to { h(i.d, it, 101L, 0L) }
    )

    for ((label, invalidResult) in rejected) {
        scenario(label) {
            val params = request()
            observe { enter(params) }
            finish(params, invalidResult(params))
            expect(unknown)
            finish(params)
            expect(unknown)
        }
    }

    for ((label, params) in listOf(
        "wrong path" to request(path = "/synthetic/other.png"),
        "wrong account" to request(from = "other-account"),
        "empty auxiliary string is not the account populated by Lj" to request(from = ""),
        "wrong recipient" to request(to = "other-chat"),
        "wrong source" to request(source = "unrelated_pipeline")
    )) {
        scenario(label) {
            observe {
                enter(params)
                finish(params)
            }
            expect(unknown)
        }
    }

    scenario("original send bypasses Uj") {
        observe {}
        check(sends == 1)
        expect(unknown)
    }

    scenario("second Uj invalidates a synchronous success") {
        val params = request()
        observe {
            enter(params)
            finish(params)
            enter(request())
        }
        check(manager.calls.size == 2)
        expect(unknown)
    }

    scenario("synchronous result followed by original send exception") {
        val params = request()
        val original = IllegalStateException("synthetic send failure")
        val caught = runCatching {
            observe {
                enter(params)
                finish(params)
                throw original
            }
        }.exceptionOrNull()
        check(caught === original)
        expect(unknown)
    }

    scenario("original result dispatch exception is forwarded and cannot accept") {
        val params = request()
        val original = IllegalStateException("synthetic dispatch failure")
        observe { enter(params) }
        dispatcher.failure = original
        check(runCatching { finish(params) }.exceptionOrNull() === original)
        expect()
        handler.advance(TIMEOUT)
        expect(unknown)
    }

    scenario("already stale observation never sends") {
        account = "other-account"
        observe { error("stale send ran") }
        check(sends == 0 && api.installs == 0)
        expect(Outcome.NOT_SUBMITTED)
    }

    scenario("switch account after result and before callback delivery") {
        val params = request()
        observe { enter(params) }
        finish(params)
        account = "other-account"
        expect(unknown)
    }

    scenario("invalidated configuration cannot continue") {
        val params = request()
        observe { enter(params) }
        current = false
        finish(params)
        expect(unknown)
    }

    scenario("timeout completes once and ignores late duplicates") {
        val params = request()
        observe { enter(params) }
        handler.advance(TIMEOUT - 1)
        expect()
        handler.advance(1)
        expect(unknown)
        repeat(2) { finish(params) }
        expect(unknown)
        check(handler.pending() == 0)
    }

    scenario("failed timeout registration never accepts an untracked send") {
        handler.rejectDelayed = true
        val params = request()
        observe {
            enter(params)
            finish(params)
        }
        check(sends == 1)
        expect(unknown)
        check(handler.pending() == 0)
    }

    scenario("callback queue rejection does not continue or replay") {
        val params = request()
        observe { enter(params) }
        handler.rejectImmediate = true
        finish(params)
        handler.rejectImmediate = false
        finish(params)
        handler.advance(TIMEOUT)
        expect()
        check(sends == 1 && handler.pending() == 0)
        check(warnings.single() == "payment_image_observer.callback_queue_unavailable")
    }

    scenario("failed second hook rolls back the first without retrying the send") {
        val params = request()
        api.failAt = "blackearstud.payment.image.observe_result"
        observe { enter(params) }
        expect(unknown)
        check(sends == 1 && manager.calls.size == 1)
        check(api.installs == 2 && api.active == 0 && api.unhooks == 1)
        check(warnings.single() == "payment_image_observer.unavailable")
        observe {}
        expect(unknown, unknown)
        check(sends == 2 && api.installs == 2)
    }

    scenario("full pending queue sends overflow once and frees finished slots") {
        val pending = List(32) { request() }
        for (params in pending) observe { enter(params) }
        expect()
        check(handler.pending() == 32)
        val overflow = request()
        observe { enter(overflow) }
        check(sends == 32) { "Queue overflow must not send an untracked extra image" }
        expect(Outcome.NOT_SUBMITTED)

        finish(pending.first())
        expect(Outcome.NOT_SUBMITTED, accepted)
        val next = request()
        observe { enter(next) }
        finish(next)
        expect(Outcome.NOT_SUBMITTED, accepted, accepted)
        observer.dispose()
        expect(Outcome.NOT_SUBMITTED, accepted, accepted, *Array(31) { unknown })
        check(handler.pending() == 0)
    }

    scenario("dispose unhooks and settles pending and queued outcomes once") {
        val first = request()
        val second = request()
        observe { enter(first) }
        observe { enter(second) }
        finish(first)
        observer.dispose()
        expect(unknown, unknown)
        check(api.active == 0 && api.unhooks == 2 && handler.pending() == 0)
        finish(second)
        observe { error("disposed send ran") }
        expect(unknown, unknown, Outcome.NOT_SUBMITTED)
        check(sends == 2)
    }

    println("PASS $cases actual image observer scenarios with synthetic hook, Android and host classes")
}
