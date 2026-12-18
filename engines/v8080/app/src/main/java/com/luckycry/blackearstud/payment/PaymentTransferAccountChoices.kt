package com.luckycry.blackearstud.payment

/** UI-only choices. Presets are lookup policies, never a claim that an account exists.
 * Previously observed labels/keys are hints only; each operation revalidates its own response.
 * No network, host call, binding serial, persistence or financial submission lives here.
 */
internal object PaymentTransferAccountChoices {
    const val DEFAULT = "default"
    const val LQT = "preset:lqt"
    const val BUSINESS = "preset:business"
    data class Choice(val key:String,val label:String)
    private val base = listOf(Choice(DEFAULT,"使用微信默认收款位置"),
        Choice(LQT,"零钱通（当次响应唯一且可用才使用）"),
        Choice(BUSINESS,"经营账户（当次响应唯一且可用才使用）"))
    private val actualKey=Regex("(?:0|[1-9][0-9]{0,9}):(?:0|[1-9][0-9]{0,18})")
    fun validActualKey(value:String):Boolean {
        if(!actualKey.matches(value))return false
        val parts=value.split(':')
        return parts[0].toIntOrNull()!=null && parts[1].toLongOrNull()!=null
    }
    fun options(observed:List<Pair<String,String>>,selected:String):List<Choice> {
        val result=base.toMutableList()
        // Incomplete or conflicting hint input cannot invent an apparently unique actual target.
        val valid=observed.size<=256 && observed.all { (key,name)->
            validActualKey(key) && name.isNotBlank() && name.length<=600 && name.none{it.isISOControl()}
        } && observed.groupBy{it.first}.all{(_,entries)->entries.map{it.second}.distinct().size==1}
        if(valid)observed.distinctBy{it.first}.forEach{(key,name)->result+=Choice(key,"最近响应：$name（本次操作仍需确认）")}
        // Opening a form never silently changes an old value, even if it is not recognized.
        if(result.none{it.key==selected})result+=Choice(selected,"原有选择（未确认可用，保持不变）")
        return result
    }

    /** Memory-only labels from our own correlated, successful query; never an action source. */
    class Catalog(private val now:()->Long) {
        private var owner=""
        private var stamp=0L
        private var labels:List<Pair<String,String>> = emptyList()
        @Synchronized fun publish(account:String,values:List<Pair<String,String>>):Boolean {
            clear()
            if(account.isBlank() || account.length>256 || values.size>256)return false
            val normalized=options(values,DEFAULT).filter{validActualKey(it.key)}
            if(values.isNotEmpty() && normalized.isEmpty())return false
            owner=account;stamp=now()
            labels=values.distinctBy{it.first}.map{it.first to it.second}
            return true
        }
        @Synchronized fun snapshot(account:String):List<Pair<String,String>> {
            val age=now()-stamp
            if(account.isBlank() || account!=owner || age !in 0L..600_000L) {clear();return emptyList()}
            return labels.toList()
        }
        @Synchronized fun clear(){owner="";stamp=0L;labels=emptyList()}
    }
}
