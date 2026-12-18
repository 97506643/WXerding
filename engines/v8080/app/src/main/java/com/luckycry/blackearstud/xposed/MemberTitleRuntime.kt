package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.widget.TextView
import android.view.View
import com.luckycry.blackearstud.config.MemberTitleOptions
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Native nickname-only display decoration. Group roles are local read-only metadata, not permissions. */
internal class MemberTitleRuntime(
    private val api: XposedInterface, private val host: Application,
    private val prefs: SharedPreferences?, private val report: (String, Throwable?) -> Unit
) {
    private val installed=AtomicBoolean()
    private val warned=ConcurrentHashMap.newKeySet<String>()
    private val main=Handler(Looper.getMainLooper())
    private val worker=ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,ArrayBlockingQueue(32),
        { task -> Thread(task,"BlackEarStud-member-title").apply { isDaemon=true } },ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private data class Roles(val account:String,val at:Long,val owner:String,val flags:Map<String,Int>)
    private class Target(view:TextView,val account:String,val room:String,val member:String) { val view=WeakReference(view); val expected=view.text.toString() }
    private val targets=WeakHashMap<TextView,Target>() // main-thread only; Target holds a weak View
    private val cache=LinkedHashMap<String,Roles>(16,.75f,true)
    private val pending=HashSet<String>()
    private var cacheAccount=""
    private val preferenceListener=SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if(key==null || key=="group_member_title_enabled" || key in MemberTitleOptions.allowedKeys) main.post {
            targets.keys.toList().forEach {view -> runCatching {clean(view)}.onFailure {failure("cleanup",it)} }
            targets.clear()
        }
    }

    fun install(loader:ClassLoader) {
        if(!installed.compareAndSet(false,true)) return
        try {
            val h0=loader.loadClass("com.tencent.mm.ui.chatting.viewitems.h0")
            val page=loader.loadClass("wk5.d")
            val message=loader.loadClass("com.tencent.mm.storage.f9")
            val binder=loader.loadClass("com.tencent.mm.ui.chatting.viewitems.b0").getDeclaredMethod("p",h0,page,message,String::class.java)
            check(binder.returnType==Void.TYPE)
            val user=h0.getDeclaredField("userTV").apply { check(type==TextView::class.java);isAccessible=true }
            val room=page.getDeclaredMethod("x").apply { check(returnType==String::class.java) }
            val self=loader.loadClass("w41.z1").getDeclaredMethod("u")
            val provider=loader.loadClass("w12.a")
            val constructProvider=provider.getConstructor()
            val storage=provider.getDeclaredMethod("a")
            val b3=loader.loadClass("com.tencent.mm.storage.b3")
            check(storage.returnType==b3)
            val a3=loader.loadClass("com.tencent.mm.storage.a3")
            val lookup=b3.getDeclaredMethod("I1",String::class.java).apply { check(returnType==a3) }
            val base=loader.loadClass("lm.y1")
            val owner=base.getDeclaredField("field_roomowner").apply { isAccessible=true }
            val members=base.getDeclaredField("field_memberlist").apply { isAccessible=true }
            val bytes=base.getDeclaredField("field_roomdata").apply { isAccessible=true }
            val proto=loader.loadClass("vo.a")
            val parse=loader.loadClass("com.tencent.mm.protobuf.f").getMethod("parseFrom",ByteArray::class.java)
            val entries=proto.getDeclaredField("d").apply { isAccessible=true }
            val member=loader.loadClass("vo.b")
            val id=member.getDeclaredField("d").apply { isAccessible=true }
            val flag=member.getDeclaredField("f").apply { check(type==Int::class.javaPrimitiveType);isAccessible=true }
            // Official a3.M0 uses field_roomowner; a3.F0 tests vo.b.f & 0x800.
            val query:(String,String)->Roles?={ account,group ->
                // w12.a caches its storage field; recreate this tiny provider for each
                // account-checked miss so it cannot retain an earlier account's DB.
                val row=lookup.invoke(storage.invoke(constructProvider.newInstance()),group)
                if(row==null) null else {
                    val ids=(members.get(row) as? String)?.split(';').orEmpty()
                    val chief=owner.get(row) as? String ?: ""
                    val raw=bytes.get(row) as? ByteArray
                    if(ids.size !in 1..5000 || ids.size!=ids.toSet().size || ids.any { !MemberTitleOptions.validId(it) || MemberTitleOptions.isRoom(it) } ||
                        chief !in ids || raw==null || raw.size !in 1..2_000_000) null else {
                        val parsed=parse.invoke(proto.getConstructor().newInstance(),raw.copyOf())
                        val list=entries.get(parsed) as? List<*> ?: emptyList<Any>()
                        val flags=linkedMapOf<String,Int>()
                        var valid=list.size==ids.size
                        for(item in list) {
                            if(item==null || !member.isInstance(item)) { valid=false;break }
                            val who=id.get(item) as? String ?: ""
                            if(flags.put(who,flag.getInt(item))!=null) {valid=false;break}
                        }
                        if(valid && flags.keys==ids.toSet()) Roles(account,System.currentTimeMillis(),chief,flags) else null
                    }
                }
            }
            api.hook(binder).setId("blackearstud.group.member_title.nickname").intercept { chain ->
                val view=runCatching { chain.args.getOrNull(0)?.takeIf(h0::isInstance)?.let { user.get(it) as? TextView } }.getOrNull()
                if(Looper.myLooper()==Looper.getMainLooper() && view!=null) runCatching { targets.remove(view);clean(view) }
                    .onFailure { failure("cleanup",it) }
                val result=chain.proceed() // native exceptions must propagate once
                if(Looper.myLooper()!=Looper.getMainLooper() || !enabled() || view==null || view.visibility!=View.VISIBLE || view.text.isNullOrBlank()) return@intercept result
                try {
                    val context=chain.args.getOrNull(1)?.takeIf(page::isInstance) ?: return@intercept result
                    val group=room.invoke(context) as? String ?: return@intercept result
                    val sender=chain.args.getOrNull(3) as? String ?: return@intercept result
                    val account=self.invoke(null) as? String ?: return@intercept result
                    if(!MemberTitleOptions.isRoom(group) || !MemberTitleOptions.validId(sender) || MemberTitleOptions.isRoom(sender) || !MemberTitleOptions.validId(account)) return@intercept result
                    val target=Target(view,account,group,sender);targets[view]=target
                    val cached=synchronized(cache) {
                        if(cacheAccount!=account) {cache.clear();pending.clear();cacheAccount=account}
                        cache[group]?.takeIf { it.account==account && System.currentTimeMillis()-it.at in 0..30_000 }
                    }
                    if(cached!=null) apply(target,cached) else {
                        val key=account+"\u0000"+group
                        val added=synchronized(cache) {pending.add(key)}
                        if(added) try {
                            worker.execute {
                                val roles=try {
                                    if(self.invoke(null)!=account) null else query(account,group).takeIf { self.invoke(null)==account }
                                } catch(error:Throwable) {failure("lookup",error);null}
                                synchronized(cache) {
                                    pending.remove(key)
                                    if(cacheAccount==account) {
                                        // Negative entries are short-lived too: unknown role must
                                        // not cause one database lookup for every message bind.
                                        cache[group]=roles ?: Roles(account,System.currentTimeMillis(),"",emptyMap())
                                        while(cache.size>128) cache.remove(cache.keys.first())
                                    }
                                }
                                if(roles!=null) main.post {
                                    if(runCatching {self.invoke(null)==account}.getOrDefault(false)) targets.values.toList()
                                        .filter {it.account==account && it.room==group}.forEach {target ->
                                            runCatching {apply(target,roles)}.onFailure {failure("apply",it)}
                                        }
                                }
                            }
                        } catch(error:java.util.concurrent.RejectedExecutionException) {synchronized(cache){pending.remove(key)};failure("queue",error)}
                    }
                } catch(error:Throwable) {failure("bind",error)}
                result
            }
            runCatching {prefs?.registerOnSharedPreferenceChangeListener(preferenceListener)}
                .onFailure {failure("listener",it)}
            runCatching {report("member_title.installed.nickname_only",null)}
        } catch(error:Throwable) {installed.set(false);throw error}
    }

    private fun enabled()=runCatching {prefs?.getBoolean("group_member_title_enabled",false)==true}.getOrDefault(false)
    private fun apply(target:Target,roles:Roles) {
        val view=target.view.get() ?: return
        if(!enabled() || targets[view]!==target || view.visibility!=View.VISIBLE || roles.account!=target.account) return
        val native=view.text ?: return
        if(native.isBlank() || native.toString()!=target.expected) return
        val flags=roles.flags[target.member] ?: return // absent or incomplete role is unknown, not ordinary member
        val options=MemberTitleOptions.fromPreferences(prefs)
        val role=if(target.member==roles.owner) 0 else if(flags and 0x800 !=0) 1 else 2
        val custom=options.customTitle(target.room,target.member)
        val selected=select(options,role,custom) ?: return
        clean(view)
        val text=SpannableStringBuilder("\uFFFC").append(view.text)
        text.setSpan(BadgeSpan(selected.first,selected.second,selected.third,options,host.resources.displayMetrics.density,
            host.resources.displayMetrics.scaledDensity),0,1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        view.text=text
    }
    private fun clean(view:TextView) {
        val text=view.text as? Spanned ?: return
        val spans=text.getSpans(0,text.length,BadgeSpan::class.java)
        if(spans.isEmpty()) return
        val builder=SpannableStringBuilder(text)
        spans.sortedByDescending {text.getSpanStart(it)}.forEach { span ->
            val start=builder.getSpanStart(span);val end=builder.getSpanEnd(span)
            builder.removeSpan(span)
            if(start>=0 && end==start+1 && builder[start]=='\uFFFC') builder.delete(start,end)
        }
        view.text=builder
    }
    private fun failure(stage:String,error:Throwable) {if(warned.add(stage)) runCatching {report("member_title.$stage",IllegalStateException(error.javaClass.name))}}
    companion object {
        /** Role labels remain truthful; custom display overrides member badge only, never owner/admin. */
        internal fun select(options:MemberTitleOptions,role:Int,custom:String?):Triple<String,String,String>? = when(role) {
            0 -> Triple(options.ownerName,options.ownerBackground,options.ownerText)
            1 -> Triple(options.adminName,options.adminBackground,options.adminText)
            2 -> if(custom!=null) Triple(custom,options.customBackground,options.customText) else if(options.showMembers) Triple(options.memberName,options.memberBackground,options.memberText) else null
            else -> null
        }
    }
    private class BadgeSpan(val label:String,val bg:String,val fg:String,val options:MemberTitleOptions,val density:Float,val scaled:Float):ReplacementSpan() {
        private fun painter(source:Paint)=Paint(source).apply {textSize=options.textSize*scaled;isAntiAlias=true}
        override fun getSize(paint:Paint,text:CharSequence,start:Int,end:Int,fm:Paint.FontMetricsInt?):Int {
            val p=painter(paint);val metrics=p.fontMetricsInt
            if(fm!=null) {
                fm.ascent=minOf(paint.fontMetricsInt.ascent,kotlin.math.floor(metrics.ascent-(options.paddingVertical-options.offsetY)*density).toInt())
                fm.descent=maxOf(paint.fontMetricsInt.descent,kotlin.math.ceil(metrics.descent+(options.paddingVertical+options.offsetY)*density).toInt())
                fm.top=fm.ascent;fm.bottom=fm.descent
            }
            return kotlin.math.ceil(p.measureText(label)+2*options.paddingHorizontal*density+options.gap*density).toInt()
        }
        override fun draw(canvas:Canvas,text:CharSequence,start:Int,end:Int,x:Float,top:Int,y:Int,bottom:Int,paint:Paint) {
            val p=painter(paint);val fm=p.fontMetrics;val width=p.measureText(label)+2*options.paddingHorizontal*density
            val baseline=y+options.offsetY*density;val upper=baseline+fm.ascent-options.paddingVertical*density;val lower=baseline+fm.descent+options.paddingVertical*density
            fun shader(spec:String) {val colors=spec.split(',').map(Color::parseColor);p.shader=if(colors.size==2) LinearGradient(x,0f,x+width,0f,colors[0],colors[1],Shader.TileMode.CLAMP) else null;p.color=colors[0]}
            shader(bg);canvas.drawRoundRect(x,upper,x+width,lower,options.cornerRadius*density,options.cornerRadius*density,p)
            shader(fg);canvas.drawText(label,x+options.paddingHorizontal*density,baseline,p)
        }
    }
}
