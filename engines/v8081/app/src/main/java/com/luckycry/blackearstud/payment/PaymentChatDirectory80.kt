package com.luckycry.blackearstud.payment

import android.app.Activity
import android.app.Application
import android.database.Cursor
import android.os.Bundle
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Fixed official80 local directory, no account identifiers persisted or logged. */
internal class PaymentChatDirectory80(
    private val api: XposedInterface,
    private val app: Application,
    private val loader: ClassLoader,
    private val report: (String, Throwable?) -> Unit,
    private val onGroups: (String, Collection<String>) -> Unit,
    private val onAdded: (String, String) -> Unit
) {
    data class Target(val id: String, val label: String, val group: Boolean,
                      val contactLabels: Map<String,String> = emptyMap())
    private val worker = ThreadPoolExecutor(1,1,20,TimeUnit.SECONDS,ArrayBlockingQueue(32),
        { task -> Thread(task,"BlackEarStud-payment-directory").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val epoch = AtomicLong()
    private val reading = AtomicBoolean()
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private val lock = Any()
    private val duringRead = LinkedHashMap<String,MutableSet<String>>()
    private var insertHandle: XposedInterface.HookHandle? = null
    @Volatile private var enabled = false
    @Volatile private var installed = false
    @Volatile private var baselineAccount = ""
    @Volatile private var disposed = false
    @Volatile var labelsAvailable: Boolean = false
        private set
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) {
            if (enabled && currentAccount() != baselineAccount) refresh()
        }
        override fun onActivityCreated(activity: Activity, state: Bundle?) {}
        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }
    /** Installs the narrow observer only. Does not read contacts or chatrooms. */
    @Synchronized fun install() {
        if (installed || disposed) return
        try {
            val store = loader.loadClass("com.tencent.mm.storage.c3")
            val row = loader.loadClass("com.tencent.mm.storage.b3")
            val room = loader.loadClass("tm.y1").getDeclaredField("field_chatroomname").apply {
                check(type == String::class.java); isAccessible = true
            }
            val method = loader.loadClass("el5.n0").getDeclaredMethod("insertNotify",
                loader.loadClass("el5.f0"),Boolean::class.javaPrimitiveType)
            check(method.returnType == Boolean::class.javaPrimitiveType)
            insertHandle = api.hook(method).setId("blackearstud.payment.directory.new_room").intercept { chain ->
                val original = chain.proceed()
                if (enabled && original == true && store.isInstance(chain.thisObject)) runCatching {
                    val record = chain.args[0]
                    if (row.isInstance(record)) {
                        val group = room.get(record) as? String
                        val account = currentAccount()
                        if (account.isNotBlank() && group != null && isGroup(group)) {
                            synchronized(lock) {
                                duringRead.getOrPut(account) { LinkedHashSet() }.add(group)
                            }
                            if (baselineAccount == account) publishAdded(account,group)
                            else refresh()
                        }
                    }
                }.onFailure { failure("insert_observe",it) }
                original
            }
            app.registerActivityLifecycleCallbacks(lifecycle)
            installed = true
        } catch (error: Throwable) {
            insertHandle?.let { runCatching { it.unhook() } }; insertHandle = null
            failure("install",error)
        }
    }

    fun setEnabled(value: Boolean) {
        if (disposed) return
        val changed = value != enabled
        enabled = value
        if (changed) {
            epoch.incrementAndGet()
            baselineAccount = ""
            synchronized(lock) { duringRead.clear() }
        }
        if (value) refresh()
    }

    /** Coalesced, off-IO complete snapshot. No periodic polling and no truncated baseline. */
    fun refresh() {
        if (!enabled || disposed || !installed || !reading.compareAndSet(false,true)) return
        val token = epoch.get()
        enqueue(onRejected = { reading.set(false) }) {
            try {
                if (!enabled || token != epoch.get()) return@enqueue
                val account = currentAccount()
                if (account.isBlank()) return@enqueue
                val groups = readGroups().map { it.id }.toMutableSet()
                if (!enabled || token != epoch.get() || currentAccount() != account) return@enqueue
                val additions = synchronized(lock) {
                    // Atomically switch observation ownership before publishing this snapshot.
                    // Inserts arriving after this point enqueue behind this worker's baseline.
                    val captured = duringRead.remove(account).orEmpty().toSet()
                    baselineAccount = account
                    captured
                }
                // A successful insert during the baseline query must remain a new-group event,
                // not accidentally become an old group simply because the query included it.
                groups.removeAll(additions)
                if (currentAccount() != account || !enabled || token != epoch.get()) return@enqueue
                onGroups(account,groups)
                baselineAccount = account
                additions.forEach { if (currentAccount() == account && enabled) onAdded(account,it) }
            } catch (error: Throwable) {
                baselineAccount = ""
                failure("baseline_incomplete",error)
            } finally { reading.set(false) }
        }
    }

    private fun publishAdded(account: String, group: String) {
        val token = epoch.get()
        enqueue {
            if (!enabled || token != epoch.get() || currentAccount() != account || baselineAccount != account) return@enqueue
            val wasPending = synchronized(lock) { duringRead[account]?.remove(group) == true }
            if (wasPending) onAdded(account,group)
        }
    }

    /** Explicit picker read only; caller must be an IO thread and retain account scope. */
    fun loadTargets(): List<Target> {
        val account = currentAccount()
        check(account.isNotBlank()) { "account not ready" }
        // Labels are intentionally read only for this explicit picker, never by baseline refresh.
        val labels = runCatching { readContactLabels() }.onFailure { failure("labels_unavailable",it) }.getOrNull()
        labelsAvailable = labels != null
        val people = readFriends(labels.orEmpty())
        val groups = readGroups()
        check(currentAccount() == account) { "account changed during directory read" }
        return (people + groups).distinctBy { it.id }
            .sortedWith(compareBy<Target> { it.group }.thenBy { it.label }.thenBy { it.id })
    }

    fun currentAccount(): String = runCatching {
        val method = loader.loadClass("o61.z1").getDeclaredMethod("u")
        check(Modifier.isStatic(method.modifiers) && method.returnType == String::class.java)
        method.invoke(null) as? String ?: ""
    }.getOrDefault("")

    private fun database(): Pair<Any,Method> {
        val locator = loader.loadClass("jr0.i1").getDeclaredMethod("v",Class::class.java)
        val service = locator.invoke(null,loader.loadClass("gt3.c4"))
        val storage = loader.loadClass("com.tencent.mm.plugin.messenger.foundation.h2")
            .getDeclaredMethod("Sj").invoke(service)
        val cls = loader.loadClass("com.tencent.mm.storage.l4")
        check(cls.isInstance(storage))
        val db = cls.getDeclaredField("d").apply { check(type.name == "el5.k0"); isAccessible = true }.get(storage)
        val query = loader.loadClass("el5.k0").getMethod("C",String::class.java,Array<String>::class.java)
        check(Cursor::class.java.isAssignableFrom(query.returnType))
        return db to query
    }

    private fun readGroups(): List<Target> {
        val (db,query) = database()
        // chatroom/chatroomname verified in b3 constructor + X1's select/insert path.
        // rcontact username/nickname/conRemark are native k4 contact columns.
        val sql = "SELECT chatroom.chatroomname AS username,rcontact.conRemark AS conRemark," +
            "rcontact.nickname AS nickname FROM chatroom LEFT JOIN rcontact " +
            "ON rcontact.username=chatroom.chatroomname ORDER BY chatroom.chatroomname LIMIT 50001"
        val cursor = query.invoke(db,sql,null) as? Cursor ?: error("chatroom query unavailable")
        val result = ArrayList<Target>()
        cursor.use {
            val id = it.getColumnIndexOrThrow("username")
            val remark = it.getColumnIndexOrThrow("conRemark")
            val nick = it.getColumnIndexOrThrow("nickname")
            var rows = 0
            while (it.moveToNext()) {
                check(++rows <= 50000) { "chatroom baseline exceeds complete-read bound" }
                val value = it.getString(id).orEmpty()
                if (!isGroup(value)) continue
                val label = it.getString(remark).orEmpty().ifBlank { it.getString(nick).orEmpty() }.ifBlank { value }
                result += Target(value,label.take(160),true)
            }
        }
        return result.distinctBy { it.id }
    }

    private fun readContactLabels(): Map<String,String> {
        // Exact80 wk3.z.Ej creates h4 with the current account label database; do not
        // assume a ContactLabel table exists in an unrelated contact database handle.
        val storeType = loader.loadClass("com.tencent.mm.storage.i4")
        val provider = loader.loadClass("wk3.z").getDeclaredMethod("Rj").apply {
            check(Modifier.isStatic(modifiers) && returnType == storeType)
        }
        val store = provider.invoke(null)
        check(storeType.isInstance(store))
        val db = storeType.getDeclaredField("d").apply {
            check(type.name == "el5.k0"); isAccessible = true
        }.get(store) ?: error("label database unavailable")
        val query = loader.loadClass("el5.k0").getMethod("C",String::class.java,Array<String>::class.java)
        check(Cursor::class.java.isAssignableFrom(query.returnType))
        val cursor = query.invoke(db,"SELECT labelID,labelName FROM ContactLabel ORDER BY labelID LIMIT 5001",null)
            as? Cursor ?: error("label query unavailable")
        val result = LinkedHashMap<String,String>()
        cursor.use {
            val id = it.getColumnIndexOrThrow("labelID")
            val name = it.getColumnIndexOrThrow("labelName")
            var rows = 0
            while (it.moveToNext()) {
                check(++rows <= 5000) { "label selection exceeds complete-read bound" }
                val key = it.getString(id).orEmpty()
                val text = it.getString(name).orEmpty()
                // Numeric label IDs are not chat IDs and never become binding targets.
                if (!key.matches(Regex("-?[0-9]{1,20}")) || text.isBlank()) continue
                check(result.put(key,text.take(160)) == null) { "duplicate label identifier" }
            }
        }
        return result
    }

    private fun readFriends(contactLabels: Map<String,String>): List<Target> {
        val (db,query) = database()
        val sql = "SELECT username,conRemark,nickname,type,verifyFlag,encryptUsername,contactLabelIds FROM rcontact " +
            "WHERE verifyFlag=0 AND (type & 8)=0 AND (type & 32)=0 AND (type & 1)!=0 " +
            "AND encryptUsername!='' AND username NOT LIKE '%@chatroom' " +
            "AND username NOT LIKE '%@im.chatroom' ORDER BY username LIMIT 50001"
        val cursor = query.invoke(db,sql,null) as? Cursor ?: error("contact query unavailable")
        val result = ArrayList<Target>()
        cursor.use {
            val id = it.getColumnIndexOrThrow("username")
            val remark = it.getColumnIndexOrThrow("conRemark")
            val nick = it.getColumnIndexOrThrow("nickname")
            val labels = it.getColumnIndexOrThrow("contactLabelIds")
            var rows = 0
            while (it.moveToNext()) {
                check(++rows <= 50000) { "contact selection exceeds complete-read bound" }
                val value = it.getString(id).orEmpty()
                if (!validId(value) || isGroup(value) || value in RESERVED) continue
                val label = it.getString(remark).orEmpty().ifBlank { it.getString(nick).orEmpty() }.ifBlank { value }
                val rawLabels = it.getString(labels).orEmpty()
                check(rawLabels.length <= 16384) { "contact labels exceed complete-read bound" }
                // Exact80 ah3.b.f splits contactLabelIds by comma; match whole IDs, never LIKE substrings.
                val ids = rawLabels.split(',').map { entry -> entry.trim() }.filter { entry -> entry.isNotEmpty() }
                check(ids.size <= 1024) { "contact label membership exceeds complete-read bound" }
                result += Target(value,label.take(160),false,ids.distinct().mapNotNull { key ->
                    contactLabels[key]?.let { name -> key to name }
                }.toMap())
            }
        }
        return result.distinctBy { it.id }
    }

    private fun enqueue(onRejected: () -> Unit = {}, action: () -> Unit) {
        try { worker.execute { runCatching(action).onFailure { failure("worker",it) } } }
        catch (error: RuntimeException) { onRejected(); failure("queue",error) }
    }
    @Synchronized fun dispose() {
        disposed = true; enabled = false; epoch.incrementAndGet(); baselineAccount = ""
        if (installed) app.unregisterActivityLifecycleCallbacks(lifecycle)
        insertHandle?.let { runCatching { it.unhook() } }; insertHandle = null
        installed = false
        synchronized(lock) { duringRead.clear() }
        worker.shutdownNow()
    }
    private fun failure(stage: String, error: Throwable) {
        if (warned.add(stage)) runCatching { report("payment.directory.$stage",IllegalStateException(error.javaClass.simpleName)) }
    }
    companion object {
        fun isGroup(value: String): Boolean = validId(value) &&
            (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"))
        fun validId(value: String): Boolean = value.length in 1..256 && value.none { it.isWhitespace() || it == '|' || it == ',' }
        private val RESERVED = setOf("filehelper","fmessage","tmessage","qqmail","weixin","floatbottle",
            "medianote","newsapp","masssend","feedsapp","blogapp")
    }
}
