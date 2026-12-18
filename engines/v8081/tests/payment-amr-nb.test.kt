package com.luckycry.blackearstud.payment

/** Pure synthetic storage framing only; payload zeros are not a decoded/played audio fixture. */
fun main() {
    var checks=0
    fun case(ok:Boolean){check(ok){"AMR framing case $checks"};checks++}
    val header="#!AMR\n".toByteArray(Charsets.US_ASCII)
    val sizes=intArrayOf(12,13,15,17,19,20,26,31,5)
    fun frame(type:Int,quality:Boolean=true)=byteArrayOf(((type shl 3) or if(quality)4 else 0).toByte())+ByteArray(if(type==15)0 else sizes[type])
    fun data(vararg frames:ByteArray)=header+frames.fold(byteArrayOf()){a,b->a+b}
    for(type in 0..7) {
        case(PaymentAmrNb.durationMillis(data(frame(type)))==20)
        case(PaymentAmrNb.durationMillis(data(frame(type).dropLast(1).toByteArray()))==null)
        case(PaymentAmrNb.durationMillis(data(frame(type,false)))==null)
    }
    case(PaymentAmrNb.durationMillis(data(frame(8)))==null)
    case(PaymentAmrNb.durationMillis(data(frame(15)))==null)
    case(PaymentAmrNb.durationMillis(data(frame(0),frame(8),frame(15)))==60)
    case(PaymentAmrNb.durationMillis(header)==null)
    case(PaymentAmrNb.durationMillis(byteArrayOf())==null)
    case(PaymentAmrNb.durationMillis("#!AMR-WB\n".toByteArray()+frame(0))==null)
    case(PaymentAmrNb.durationMillis("\u0002#!SILK_V3".toByteArray()+frame(0))==null)
    case(PaymentAmrNb.durationMillis("ID3".toByteArray()+ByteArray(100))==null)
    for(type in 9..14)case(PaymentAmrNb.durationMillis(header+byteArrayOf(((type shl 3) or 4).toByte()))==null)
    for(mask in intArrayOf(0x80,1,2)) {
        val invalid=frame(0);invalid[0]=(invalid[0].toInt() or mask).toByte()
        case(PaymentAmrNb.durationMillis(data(invalid))==null)
    }
    val sixty=header+ByteArray(3000*13).apply{for(i in indices step 13)this[i]=4}
    case(PaymentAmrNb.durationMillis(sixty)==60000)
    case(PaymentAmrNb.durationMillis(sixty+frame(0))==null)
    case(PaymentAmrNb.durationMillis(sixty+byteArrayOf(1))==null)
    case(PaymentAmrNb.durationMillis(header+ByteArray(PaymentAmrNb.MAX_BYTES))==null)
    println("PASS $checks AMR-NB actual parser checks; synthetic framing only, no codec/Android/host execution")
}
