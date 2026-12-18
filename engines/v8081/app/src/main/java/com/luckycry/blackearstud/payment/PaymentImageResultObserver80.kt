package com.luckycry.blackearstud.payment

import android.os.Handler
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.IdentityHashMap

/** Read-only exact80 image-pipeline observation, never a sender or delivery receipt.
 * Lj's Uj invocation is synchronous: thread scope captures only its actual params object.
 * jc0.v1.b carries that identity and an explicit result enum; positive local IDs alone do not count.
 */
internal class PaymentImageResultObserver80(
    private val api:XposedInterface, private val loader:ClassLoader, private val main:Handler,
    private val account:()->String, private val report:(String,Throwable?)->Unit
) {
    private class Flight(val expected:String,val talker:String,val path:String,
                         val current:()->Boolean,val callback:(PaymentMediaReply80.Outcome)->Unit) {
        var request:Any?=null;var entries=0;var finished=false;var done=false
        var result:PaymentMediaReply80.Outcome?=null
        var timeout:Runnable?=null
    }
    private val lock=Any()
    private val scope=ThreadLocal<Flight?>()
    private val flights=LinkedHashSet<Flight>()
    private val owned=IdentityHashMap<Any,Flight>()
    private val handles=ArrayList<XposedInterface.HookHandle>()
    @Volatile private var disposed=false
    private var attempted=false
    private var ready=false
    private val unknown=PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
    private val accepted=PaymentMediaReply80.Outcome.ACCEPTED
    private inner class Contract {
        val request=loader.loadClass("wb0.l")
        val result=loader.loadClass("wb0.m")
        val event=loader.loadClass("wb0.h")
        val kind=loader.loadClass("wb0.n")
        val path=request.getDeclaredField("a").apply{check(type==String::class.java);isAccessible=true}
        val from=request.getDeclaredField("c").apply{check(type==String::class.java);isAccessible=true}
        val to=request.getDeclaredField("d").apply{check(type==String::class.java);isAccessible=true}
        val source=request.getDeclaredField("l").apply{check(type==String::class.java);isAccessible=true}
        val owner=result.getDeclaredField("b").apply{check(type==request);isAccessible=true}
        val status=result.getDeclaredField("a").apply{check(type==kind);isAccessible=true}
        val local=result.getDeclaredField("c").apply{check(type==Long::class.javaPrimitiveType);isAccessible=true}
        val image=result.getDeclaredField("d").apply{check(type==Long::class.javaPrimitiveType);isAccessible=true}
        val success=kind.getDeclaredField("d").apply{check(type==kind&&Modifier.isStatic(modifiers))}.get(null)
        val enter=loader.loadClass("ac0.w").getDeclaredMethod("tk",request).apply{
            check(!Modifier.isStatic(modifiers)&&returnType.name=="kotlinx.coroutines.flow.k") }
        val finish=loader.loadClass("jc0.v1").getDeclaredMethod("a8",request,event,result,Boolean::class.javaPrimitiveType).apply{
            check(!Modifier.isStatic(modifiers)&&returnType==Void.TYPE) }
    }
    private var contract:Contract?=null
    private fun valid(f:Flight):Boolean=runCatching{!disposed&&f.current()&&account()==f.expected&&f.expected.isNotBlank()}.getOrDefault(false)
    private fun warn(stage:String,error:Throwable?) { runCatching { report("payment_image_observer.$stage",error?.let{IllegalStateException(it.javaClass.simpleName)}) } }
    @Synchronized private fun install():Boolean {
        if(disposed||attempted)return ready&&!disposed
        attempted=true
        try {
            val c=Contract();contract=c
            handles+=api.hook(c.enter).setId("blackearstud.payment.image.observe_enter").intercept { chain ->
                runCatching{capture(c,chain.args[0])}.onFailure{warn("capture",it);scope.get()?.let{f->resolve(f,unknown)}}
                chain.proceed() // Observe only; original return/exception are not replaced.
            }
            handles+=api.hook(c.finish).setId("blackearstud.payment.image.observe_result").intercept { chain ->
                val returned=chain.proceed()
                runCatching{result(c,chain.args[0],chain.args[2])}.onFailure{warn("result",it)}
                returned
            }
            ready=true
        } catch(error:Throwable) {
            handles.asReversed().forEach{runCatching{it.unhook()}};handles.clear();contract=null
            warn("unavailable",error)
        }
        return ready
    }
    private fun capture(c:Contract,request:Any?) {
        val f=scope.get()?:return
        if(request==null) {
            synchronized(lock) {
                if(f.done||f !in flights)return
                f.entries++;f.request?.let{owned.remove(it)};f.request=null;f.result=unknown
            }
            return
        }
        // Lj obtains fromUsername afresh from o61.z1.u() when constructing wb0.l;
        // its empty auxiliary String arguments are NOT the request's fromUsername.
        val matches=c.request.isInstance(request)&&valid(f)&&c.path.get(request)==f.path&&
            c.from.get(request)==f.expected&&c.to.get(request)==f.talker&&c.source.get(request)=="msg_mgr_send_img"
        synchronized(lock) {
            if(f.done||f !in flights)return
            f.entries++
            if(f.entries==1&&matches) { f.request=request;owned[request]=f }
            else { f.request?.let{owned.remove(it)};f.request=null;f.result=unknown }
        }
    }
    private fun result(c:Contract,request:Any?,result:Any?) {
        if(request==null)return
        val f=synchronized(lock){owned[request]}?:return
        val ok=runCatching {
            valid(f)&&result!=null&&c.result.isInstance(result)&&c.owner.get(result)===request&&
                c.status.get(result)===c.success&&c.local.getLong(result)>0&&c.image.getLong(result)>0
        }.getOrDefault(false)
        resolve(f,if(ok)accepted else unknown)
    }
    /** Signal at most once, but never accept before the entire original send invocation returns.
     * An exception or second Uj after a synchronous success must still override it to unknown.
     */
    private fun resolve(f:Flight,value:PaymentMediaReply80.Outcome) {
        var deliver:PaymentMediaReply80.Outcome?=null
        synchronized(lock) {
            if(f.done||f !in flights)return
            if(value!=accepted) f.result=unknown else if(f.result==null) f.result=accepted
            // Results arriving while the original void call is still running are only
            // recorded. finishInvocation owns the final decision and fail-closed race.
            if(f.finished) {
                f.done=true;flights.remove(f);f.request?.let{owned.remove(it)}
                deliver=f.result?:unknown
            }
        }
        val terminal=deliver?:return
        f.timeout?.let{main.removeCallbacks(it)}
        val callback=Runnable { runCatching{ f.callback(if(terminal==accepted&&!valid(f))unknown else terminal) }.onFailure{warn("callback",it)} }
        if(!main.post(callback))warn("callback_queue_unavailable",null)
    }
    fun observe(expectedAccount:String,talker:String,path:String,isCurrent:()->Boolean,
                complete:(PaymentMediaReply80.Outcome)->Unit,send:()->Unit) {
        val f=Flight(expectedAccount,talker,path,isCurrent,complete)
        if(!valid(f)) { complete(PaymentMediaReply80.Outcome.NOT_SUBMITTED);return }
        val installed=install()
        if(!installed) {
            // Observer unavailable: preserve the single user-requested send, but never infer success.
            val previous=scope.get();scope.remove()
            try { send() } finally { scope.set(previous);complete(unknown) }
            return
        }
        val admitted=synchronized(lock){if(!disposed&&flights.size<32){flights.add(f);true}else false}
        if(!admitted) { complete(PaymentMediaReply80.Outcome.NOT_SUBMITTED);return }
        f.timeout=Runnable{finishInvocation(f,true)}
        val timed=main.postDelayed(f.timeout!!,120_000L)
        val previous=scope.get();scope.set(if(timed)f else null)
        var failed=false
        try { send() } catch(error:Throwable) { failed=true;throw error }
        finally {
            scope.set(previous)
            finishInvocation(f,failed||!timed)
        }
    }
    private fun finishInvocation(f:Flight,failed:Boolean) {
        var deliver:PaymentMediaReply80.Outcome?=null
        synchronized(lock) {
            if(f.done||f !in flights)return
            f.finished=true
            // Commit the fail-closed decision before allowing an async completion to race in.
            val forced=failed||f.entries!=1||f.request==null||!valid(f)
            if(forced)f.result=unknown
            if(forced||f.result!=null) {
                f.done=true;flights.remove(f);f.request?.let{owned.remove(it)}
                deliver=f.result?:unknown
            }
        }
        val terminal=deliver?:return
        f.timeout?.let{main.removeCallbacks(it)}
        if(!main.post { runCatching { f.callback(if(terminal==accepted&&!valid(f))unknown else terminal) }.onFailure{warn("callback",it)} })
            warn("callback_queue_unavailable",null)
    }
    @Synchronized fun dispose() {
        disposed=true;ready=false
        handles.asReversed().forEach{runCatching{it.unhook()}};handles.clear()
        val pending=synchronized(lock){flights.toList()}
        pending.forEach{resolve(it,unknown)}
    }
}
