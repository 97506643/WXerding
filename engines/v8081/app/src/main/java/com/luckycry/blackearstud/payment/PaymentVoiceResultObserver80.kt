package com.luckycry.blackearstud.payment

import android.content.ContentValues
import android.os.Handler
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.IdentityHashMap

/** Exact80 read-only voice observation. Never opens a database, creates a name, sends,
 * retries, edits a record, or equates local pipeline completion with recipient delivery.
 * A positive non-replacing SQL insert anchors freshness; a name is NOT a unique ticket.
 */
internal class PaymentVoiceResultObserver80(
    private val api:XposedInterface, private val loader:ClassLoader, private val main:Handler,
    private val account:()->String, private val report:(String,Throwable?)->Unit
) {
    internal data class Snapshot(val name:String,val user:String,val human:String,val created:Long,
        val state:Int,val local:Long,val server:Long,val total:Int,val duration:Int,val offset:Int,val msgTalker:String)
    internal class Lease(val observer:Any,val initial:Snapshot,val current:()->Boolean) {
        var phase=0;var timeout:Runnable?=null
        var ready:Snapshot?=null;var request:Any?=null
        var sent=false;var result:PaymentMediaReply80.Outcome?=null
        var callback:((PaymentMediaReply80.Outcome)->Unit)?=null
    }
    class Ticket internal constructor(internal val lease:Lease)
    class Ready internal constructor(internal val lease:Lease)
    data class Start(val name:String?,val ticket:Ticket?)
    private class Starting(val expected:String,val talker:String,val current:()->Boolean) {
        var entries=0;var bad=false;var fresh:Snapshot?=null
    }
    private class Inserting(val start:Starting,val snap:Snapshot?) {var writes=0;var good=false;var bad=false}
    private class Finishing(val lease:Lease,val duration:Int) {var writes=0;var bad=false;var saved:Snapshot?=null}
    private class Responding(val lease:Lease,val request:Any,val networkOk:Boolean) {
        var bad=false;var writes=0;var terminalWrites=0;var successMark=false;var marks=0
    }
    private val lock=Any()
    private val leases=LinkedHashSet<Lease>()
    private val owned=IdentityHashMap<Any,Lease>()
    private val starting=ThreadLocal<Starting?>()
    private val inserting=ThreadLocal<Inserting?>()
    private val finishing=ThreadLocal<Finishing?>()
    private val responding=ThreadLocal<Responding?>()
    private val handles=ArrayList<XposedInterface.HookHandle>()
    @Volatile private var disposed=false
    private var attempted=false
    @Volatile private var installed=false
    private var contract:Contract?=null
    private val unknown=PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
    private val accepted=PaymentMediaReply80.Outcome.ACCEPTED
    private fun warn(stage:String,error:Throwable?=null) {runCatching{
        report("payment_voice_observer.$stage",error?.let{IllegalStateException(it.javaClass.simpleName)})}}
    private fun valid(expected:String,current:()->Boolean):Boolean=runCatching{
        !disposed&&expected.isNotBlank()&&current()&&account()==expected}.getOrDefault(false)
    private fun valid(l:Lease)=valid(l.initial.human,l.current)
    private inner class Contract {
        val record=loader.loadClass("j91.d1")
        val task=loader.loadClass("j91.o")
        fun field(owner:Class<*>,name:String,type:Class<*>):Field=owner.getDeclaredField(name).apply{
            check(this.type==type);isAccessible=true}
        val mask=field(record,"a",java.lang.Integer.TYPE)
        val name=field(record,"b",String::class.java)
        val user=field(record,"c",String::class.java)
        val human=field(record,"n",String::class.java)
        val created=field(record,"j",java.lang.Long.TYPE)
        val state=field(record,"i",java.lang.Integer.TYPE)
        val local=field(record,"m",java.lang.Long.TYPE)
        val server=field(record,"e",java.lang.Long.TYPE)
        val total=field(record,"h",java.lang.Integer.TYPE)
        val duration=field(record,"l",java.lang.Integer.TYPE)
        val offset=field(record,"f",java.lang.Integer.TYPE)
        val msgTalker=field(record,"x",String::class.java)
        val taskName=field(task,"f",String::class.java)
        val scene=field(task,"i",java.lang.Integer.TYPE)
        val taskLocal=field(task,"g",java.lang.Long.TYPE)
        val taskTalker=field(task,"h",String::class.java)
        val insert=loader.loadClass("j91.n1").getDeclaredMethod("U1",record).apply{
            check(!Modifier.isStatic(modifiers)&&returnType==java.lang.Boolean.TYPE)}
        val databases=listOf("com.tencent.wcdb.database.SQLiteDatabase" to "insert",
            "com.tencent.wcdb.compat.SQLiteDatabase" to "insertOrThrow").map{(name,method)->
            loader.loadClass(name).getDeclaredMethod(method,String::class.java,String::class.java,ContentValues::class.java).apply{
                check(!Modifier.isStatic(modifiers)&&returnType==java.lang.Long.TYPE)}}
        val update=loader.loadClass("j91.e1").getDeclaredMethod("x",record).apply{
            check(Modifier.isStatic(modifiers)&&returnType==java.lang.Boolean.TYPE)}
        val response=task.getDeclaredMethod("onGYNetEnd",java.lang.Integer.TYPE,java.lang.Integer.TYPE,
            java.lang.Integer.TYPE,String::class.java,loader.loadClass("com.tencent.mm.network.y0"),ByteArray::class.java).apply{
            check(!Modifier.isStatic(modifiers)&&returnType==Void.TYPE)}
        val marker=task.getDeclaredMethod("H",java.lang.Integer.TYPE,String::class.java).apply{
            check(!Modifier.isStatic(modifiers)&&returnType==Void.TYPE)}
        fun snapshot(row:Any?):Snapshot?=runCatching{
            if(row==null||row.javaClass!=record)return null
            Snapshot(name.get(row) as? String?:return null,user.get(row) as? String?:return null,
                human.get(row) as? String?:return null,created.getLong(row),state.getInt(row),local.getLong(row),
                server.getLong(row),total.getInt(row),duration.getInt(row),offset.getInt(row),msgTalker.get(row) as? String?:"")
        }.getOrNull()
    }
    @Synchronized private fun install():Boolean {
        if(attempted||disposed)return installed&&!disposed
        attempted=true
        try {
            val c=Contract();contract=c
            handles+=api.hook(c.insert).setId("blackearstud.payment.voice.insert").intercept{chain->
                val s=starting.get()
                if(s==null)chain.proceed() else {
                    s.entries++
                    val prior=inserting.get()
                    if(prior!=null){prior.bad=true;s.bad=true}
                    val snap=c.snapshot(chain.args[0])
                    val scope=Inserting(s,snap)
                    if(s.entries!=1||snap==null||snap.name.isBlank()||snap.name.length>160||
                        snap.user!=s.talker||snap.human!=s.expected||snap.created<=0||snap.state!=1||
                        snap.local!=0L||snap.server!=0L||snap.total!=0||snap.duration!=0||snap.offset!=0||
                        !runCatching{c.mask.getInt(chain.args[0]) == -1}.getOrDefault(false)||!valid(s.expected,s.current))scope.bad=true
                    inserting.set(scope)
                    try {
                        val result=chain.proceed()
                        if(result==true&&!scope.bad&&scope.writes==1&&scope.good&&c.snapshot(chain.args[0])==snap)
                            s.fresh=snap else s.bad=true
                        result
                    } catch(error:Throwable){s.bad=true;throw error}
                    finally{inserting.set(prior)}
                }
            }
            for((index,method)in c.databases.withIndex())handles+=api.hook(method)
                .setId("blackearstud.payment.voice.sql.$index").intercept{chain->
                    val scope=inserting.get()
                    if(scope==null||chain.args[0]!="voiceinfo")chain.proceed() else {
                        scope.writes++
                        val before=sqlMatches(chain.args[2] as? ContentValues,scope.snap)
                        try {
                            val result=chain.proceed()
                            val ok=before&&sqlMatches(chain.args[2] as? ContentValues,scope.snap)&&result is Long&&result>0
                            if(scope.writes==1&&ok)scope.good=true else scope.bad=true
                            result
                        }catch(error:Throwable){scope.bad=true;throw error}
                    }
                }
            handles+=api.hook(c.update).setId("blackearstud.payment.voice.update").intercept{chain->
                val f=finishing.get();val r=responding.get()
                if(f==null&&r==null)chain.proceed() else {
                    if(f!=null&&r!=null){f.bad=true;r.bad=true}
                    val before=c.snapshot(chain.args[0])
                    if(f!=null)f.writes++
                    if(r!=null)r.writes++
                    try {
                        val result=chain.proceed();val after=c.snapshot(chain.args[0])
                        if(f!=null) {
                            if(result==true&&before==after&&before!=null&&sameBase(before,f.lease.initial)&&
                                before.state==3&&before.server==0L&&before.local>0&&before.total>0&&
                                before.duration==f.duration&&before.msgTalker==before.user&&f.writes==1)f.saved=before
                            else f.bad=true
                        }
                        if(r!=null) {
                            val ready=r.lease.ready
                            if(result!=true||before==null||before!=after||ready==null||!sameReady(before,ready))r.bad=true
                            else if(before.state==99&&before.server>0&&before.offset>=before.total)r.terminalWrites++
                            else if(before.state!=3)r.bad=true // Partial uploads may write state3; never accept them.
                        }
                        result
                    }catch(error:Throwable){f?.bad=true;r?.bad=true;throw error}
                }
            }
            handles+=api.hook(c.response).setId("blackearstud.payment.voice.response").intercept{chain->
                val request=chain.thisObject
                val l=synchronized(lock){owned[request]}
                val previous=responding.get()
                if(previous!=null)previous.bad=true
                if(l==null)chain.proceed() else {
                    val r=Responding(l,request!!,chain.args[1] is Int&&chain.args[1]==0&&chain.args[2] is Int&&chain.args[2]==0)
                    if(previous!=null||finishing.get()!=null||starting.get()!=null||!valid(l))r.bad=true
                    if(!runCatching{c.taskName.get(request)==l.initial.name&&c.scene.getInt(request)==0&&
                        c.taskLocal.getLong(request)==l.ready?.local&&c.taskTalker.get(request)==l.initial.user}.getOrDefault(false))r.bad=true
                    responding.set(r)
                    try {
                        val result=chain.proceed()
                        if(!r.networkOk||r.bad)resolve(l,unknown)
                        else if(r.successMark&&r.terminalWrites==1&&valid(l))resolve(l,accepted)
                        result // No marker means partial/wait; leave this exact task pending until terminal/timeout.
                    }catch(error:Throwable){resolve(l,unknown);throw error}
                    finally{responding.set(previous)}
                }
            }
            handles+=api.hook(c.marker).setId("blackearstud.payment.voice.marker").intercept{chain->
                val r=responding.get()
                try {
                    val result=chain.proceed()
                    if(r!=null){
                        r.marks++
                        if(chain.thisObject!==r.request||chain.args[0]!=100||chain.args[1]!=null||
                            !r.networkOk||r.bad||r.terminalWrites!=1||r.marks!=1)r.bad=true
                        else r.successMark=true
                    }
                    result
                }catch(error:Throwable){r?.bad=true;throw error}
            }
            installed=true
        }catch(error:Throwable){handles.asReversed().forEach{runCatching{it.unhook()}};handles.clear();contract=null;warn("unavailable",error)}
        return installed
    }
    private fun poisonScopes(){starting.get()?.bad=true;inserting.get()?.bad=true;finishing.get()?.bad=true;responding.get()?.bad=true}
    private fun sameBase(s:Snapshot,b:Snapshot)=s.name==b.name&&s.user==b.user&&s.human==b.human&&s.created==b.created
    private fun sameReady(s:Snapshot,b:Snapshot)=sameBase(s,b)&&s.local==b.local&&s.total==b.total&&
        s.duration==b.duration&&s.msgTalker==b.msgTalker
    private fun sqlMatches(v:ContentValues?,s:Snapshot?):Boolean=runCatching{
        v!=null&&s!=null&&v.get("FileName")==s.name&&v.get("User")==s.user&&v.get("Human")==s.human&&
            v.get("Status") is Int&&v.get("Status")==1&&v.get("MsgLocalId") is Long&&v.get("MsgLocalId")==0L&&
            v.get("MsgId") is Long&&v.get("MsgId")==0L&&v.get("CreateTime") is Long&&v.get("CreateTime")==s.created
    }.getOrDefault(false)
    fun captureStart(expectedAccount:String,talker:String,isCurrent:()->Boolean,start:()->String?):Start {
        val prior=starting.get()
        val nested=prior!=null||finishing.get()!=null||responding.get()!=null||inserting.get()!=null
        if(nested)poisonScopes()
        val observe=!nested&&install()&&talker.isNotBlank()&&talker.length<=256&&valid(expectedAccount,isCurrent)
        val s=if(observe)Starting(expectedAccount,talker,isCurrent)else null
        starting.set(s)
        val name=try{start()}finally{starting.set(prior)}
        val snap=s?.fresh
        if(s==null||s.bad||s.entries!=1||snap==null||snap.name!=name||!valid(expectedAccount,isCurrent))return Start(name,null)
        val lease=Lease(this,snap,isCurrent)
        if(!synchronized(lock){if(disposed||leases.size>=32)false else {leases.add(lease);true}})return Start(name,null)
        val timeout=Runnable{expire(lease)};lease.timeout=timeout
        if(!runCatching{main.postDelayed(timeout,120_000L)}.getOrDefault(false)){expire(lease);return Start(name,null)}
        return Start(name,Ticket(lease))
    }
    fun captureFinish(ticket:Ticket,duration:Int,finish:()->Boolean):Ready? {
        val l=ticket.lease
        val claimed=synchronized(lock){if(l.observer===this&&l in leases&&l.phase==0){l.phase=1;true}else false}
        val prior=finishing.get()
        val nested=prior!=null||starting.get()!=null||responding.get()!=null||inserting.get()!=null
        if(nested)poisonScopes()
        val enabled=claimed&&!nested&&valid(l)&&duration>0
        val scope=if(enabled)Finishing(l,duration)else null
        finishing.set(scope)
        val result=try{finish()}catch(error:Throwable){if(claimed)expire(l);throw error}finally{finishing.set(prior)}
        val snap=scope?.saved
        if(!result||scope==null||scope.bad||scope.writes!=1||snap==null||!valid(l)){if(claimed)expire(l);return null}
        val ready=synchronized(lock){if(l.phase==1&&l in leases&&!disposed){l.ready=snap;l.phase=2;Ready(l)}else null}
        return ready
    }
    fun observe(ready:Ready,request:Any,complete:(PaymentMediaReply80.Outcome)->Unit,send:()->Boolean) {
        val l=ready.lease
        val claimed=synchronized(lock){if(l.observer===this&&l in leases&&l.phase==2){l.phase=3;l.callback=complete;true}else false}
        if(!claimed){deliverDirect(complete,unknown);return} // Consumed capability cannot cause a second send.
        val c=contract
        val matches=runCatching{c!=null&&request.javaClass==c.task&&c.taskName.get(request)==l.initial.name&&
            c.scene.getInt(request)==0&&valid(l)}.getOrDefault(false)
        val bound=synchronized(lock){if(matches&&l in leases&&l.phase==3&&!owned.containsKey(request)){
            owned[request]=l;l.request=request;true}else false}
        if(!bound){expire(l);return}
        var ok=false
        try{ok=send()}catch(error:Throwable){finishSend(l,false);throw error}
        finally{finishSend(l,ok)}
    }
    private fun resolve(l:Lease,value:PaymentMediaReply80.Outcome) {
        var result:PaymentMediaReply80.Outcome?=null
        synchronized(lock){if(l !in leases||l.phase!=3)return
            if(value!=accepted)l.result=unknown else if(l.result==null)l.result=accepted
            if(l.sent){result=l.result;removeLocked(l)}}
        result?.let{deliver(l,it)}
    }
    private fun finishSend(l:Lease,ok:Boolean){
        val current=valid(l)
        var result:PaymentMediaReply80.Outcome?=null
        synchronized(lock){if(l !in leases||l.phase!=3)return
            l.sent=true
            if(!ok||!current)l.result=unknown
            if(l.result!=null){result=l.result;removeLocked(l)}}
        result?.let{deliver(l,it)}
    }
    private fun removeLocked(l:Lease){leases.remove(l);l.request?.let{if(owned[it]===l)owned.remove(it)};l.phase=4}
    private fun expire(l:Lease){
        val notify=synchronized(lock){if(l !in leases)false else {removeLocked(l);l.callback!=null}}
        l.timeout?.let{runCatching{main.removeCallbacks(it)}}
        if(notify)deliver(l,unknown)
    }
    private fun deliver(l:Lease,value:PaymentMediaReply80.Outcome){
        l.timeout?.let{runCatching{main.removeCallbacks(it)}}
        val callback=l.callback?:return
        if(!runCatching{main.post {runCatching{callback(if(value==accepted&&!valid(l))unknown else value)}.onFailure{warn("callback",it)}}}.getOrDefault(false))
            warn("callback_queue_unavailable")
    }
    private fun deliverDirect(callback:(PaymentMediaReply80.Outcome)->Unit,value:PaymentMediaReply80.Outcome){
        if(!runCatching{main.post {runCatching{callback(value)}.onFailure{warn("callback",it)}}}.getOrDefault(false))warn("callback_queue_unavailable")
    }
    @Synchronized fun dispose(){disposed=true;installed=false
        handles.asReversed().forEach{runCatching{it.unhook()}};handles.clear()
        val remaining=synchronized(lock){leases.toList()};remaining.forEach(::expire)
    }
}
