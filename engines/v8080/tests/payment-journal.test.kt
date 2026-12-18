import android.content.SharedPreferences
import com.luckycry.blackearstud.payment.PaymentAttemptJournal
import java.lang.reflect.Proxy
import java.security.MessageDigest
import org.json.JSONObject

private class JournalDisk {
    val memory=linkedMapOf<String,String>()
    val disk=linkedMapOf<String,String>()
    var fail=false; var throwRead=false; var throwWrite=false; var writes=0
    fun prefs():SharedPreferences = Proxy.newProxyInstance(SharedPreferences::class.java.classLoader,
        arrayOf(SharedPreferences::class.java)) { _,m,a -> when(m.name) {
        "getString" -> { if(throwRead) error("read failure"); memory[a!![0]] ?: a[1] }
        "edit" -> {
            val patch=linkedMapOf<String,String>()
            lateinit var editor:SharedPreferences.Editor
            editor=Proxy.newProxyInstance(SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java)) { _,e,b -> when(e.name) {
                "putString" -> {patch[b!![0] as String]=b[1] as String;editor}
                "commit" -> {writes++;memory.putAll(patch);if(throwWrite)error("disk failure")
                    if(fail)false else {disk.clear();disk.putAll(memory);true}}
                else -> error("Unexpected editor ${e.name}")
            } } as SharedPreferences.Editor
            editor
        }
        else -> error("Unexpected prefs ${m.name}")
    } } as SharedPreferences
    fun restart():JournalDisk = JournalDisk().also {it.memory.putAll(disk);it.disk.putAll(disk)}
}
fun main(){
 var n=0
 fun case(v:Boolean){check(v){"Journal case $n"};n++}
 fun hash(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
 val d=JournalDisk();val j=PaymentAttemptJournal(d.prefs(),"packet")
 case(!j.reserve("","packet-1") && d.writes==0)
 case(j.reserve("account-one","packet-1") && d.writes==1)
 case(!j.reserve("account-one","packet-1") && d.writes==1)
 case(PaymentAttemptJournal(d.restart().prefs(),"packet").reserve("account-one","packet-1")==false)
 case(j.reserve("account-two","packet-1"))
 case(PaymentAttemptJournal(d.prefs(),"transfer").reserve("account-one","packet-1"))
 case(d.disk.keys.none{it.contains("account-one")||it.contains("account-two")})
 case(d.disk.values.none{it.contains("packet-1")})
 val partition="packet.${hash("account-one")}"
 val json=JSONObject(d.memory[partition]!!)
 case(json.has(hash("packet-1")) && json.length()==1)
 // Old unknown outcomes never expire into replay eligibility.
 json.put(hash("packet-old"),1L);d.memory[partition]=json.toString();d.disk[partition]=json.toString()
 case(!j.reserve("account-one","packet-old"))
 d.fail=true;case(!j.reserve("account-one","packet-2"));case(!j.reserve("account-one","packet-2"))
 d.fail=false;case(j.reserve("account-one","packet-3"))
 val after=d.restart();case(!PaymentAttemptJournal(after.prefs(),"packet").reserve("account-one","packet-2"))
 val broken=JournalDisk();broken.memory[partition]="{";case(!PaymentAttemptJournal(broken.prefs(),"packet").reserve("account-one","new"))
 broken.memory[partition]="x".repeat(262145);case(!PaymentAttemptJournal(broken.prefs(),"packet").reserve("account-one","new"))
 broken.memory[partition]=JSONObject().apply{repeat(4096){put("hash-$it",1L)}}.toString()
 case(!PaymentAttemptJournal(broken.prefs(),"packet").reserve("account-one","new") && broken.writes==0)
 broken.throwRead=true;case(!PaymentAttemptJournal(broken.prefs(),"packet").reserve("account-one","new"))
 val denied=JournalDisk().apply{throwWrite=true};case(!PaymentAttemptJournal(denied.prefs(),"gift").reserve("account-one","gift-1"))
 println("PASS $n real write-ahead journal checks; JVM disk substitute, no host operations")
}
