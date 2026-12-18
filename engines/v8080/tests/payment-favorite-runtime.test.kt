package com.luckycry.blackearstud.payment

import android.app.Application
import android.os.Handler
import android.os.Looper
import fake.Env
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/** Real reflection and submit branches, synthetic host/Android services and recording senders only. */
fun main(){
 var checks=0
 fun case(ok:Boolean,label:String){check(ok){"Favorite runtime $checks: $label"};checks++}
 val no=PaymentMediaReply80.Outcome.NOT_SUBMITTED
 val unknown=PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
 val work=Files.createTempDirectory("blackearstud-favorite-runtime-fixtures-").toFile()
 var sequence=0
 val voice="#!AMR\n".toByteArray()+byteArrayOf(0x3c)+ByteArray(31)
 // Weak synthetic ftyp only: fake video sender records route; NOT valid MP4/media validation.
 val video=byteArrayOf(0,0,0,24)+"ftypisom".toByteArray()+ByteArray(20)
 fun digest(bytes:ByteArray)=MessageDigest.getInstance("MD5").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
 data class Fixture(val app:Application,val api:PaymentFavoriteReply80,val row:be2.u3,val data:gd5.nr0,val source:File,val root:File,val ref:String,val reports:MutableList<String>)
 fun fixture(type:Int=3,cache:Boolean=true):Fixture {
  Env.reset();Handler.reset();FavoriteSenderProbe.reset()
  val base=File(work,"f-${sequence++}").apply{check(mkdir())}
  val files=File(base,"files").apply{check(mkdir())};val root=File(base,"favorite").apply{check(mkdir())}
  Env.root=root.path
  val bytes=if(type==4)video else voice
  val data=gd5.nr0().apply{I=type;T="data-id";K=if(type==4)"mp4" else "amr";M=digest(bytes);R=bytes.size.toLong()}
  val row=be2.u3().apply{field_localId=7;field_type=type;field_updateTime=123;field_xml="<title>Title\nLine</title>";field_favProto=gd5.is0().apply{f.add(data)}}
  Env.row=row;Env.rows.add(row)
  val bucket=File(root,(data.T.hashCode() and 255).toString()).apply{check(mkdir())}
  val source=File(bucket,"${data.T}.${data.K}");if(cache)source.writeBytes(bytes)
  val reports=mutableListOf<String>();val app=Application(files)
  val api=PaymentFavoriteReply80(app,PaymentFavoriteReply80::class.java.classLoader!!){stage,_->reports+=stage}
  return Fixture(app,api,row,data,source,root,api.reference("account-a",7),reports)
 }
 fun submit(f:Fixture,ref:String=f.ref,expected:String="account-a",guard:()->Boolean={true})=f.api.submit("friend",ref,expected,guard)
 fun untouched(f:Fixture,label:String){case(Env.nativeCalls==0&&FavoriteSenderProbe.voices==0&&FavoriteSenderProbe.videos==0&&Handler.pending()==0,label);case(Env.downloads==0,"no download/path/CDN helper $label")}
 for(type in listOf(3,4)){
  val f=fixture(type);val before=f.source.readBytes();val stamp=f.source.lastModified()
  case(submit(f)==unknown,"cached route returns unknown")
  case(Env.kCalls==2&&Env.rootCalls==2,"fresh item and stable root checked twice")
  case(FavoriteSenderProbe.voices==(if(type==3)1 else 0)&&FavoriteSenderProbe.videos==(if(type==4)1 else 0),"one matching sender only")
  case(Env.nativeCalls==0&&Env.downloads==0&&Handler.pending()==0,"cached subset never posts favorite native/CDN")
  case(FavoriteSenderProbe.account=="account-a"&&FavoriteSenderProbe.talker=="friend"&&FavoriteSenderProbe.guard&&!FavoriteSenderProbe.main,"guarded caller context passed on IO")
  val copy=File(FavoriteSenderProbe.path)
  case(PaymentOwnedMediaFile.resolve(f.app.filesDir,copy.path)==copy&&copy.extension==(if(type==3)"amr" else "mp4"),"verified owned path passed to recording sender")
  case(f.source.readBytes().contentEquals(before)&&f.source.lastModified()==stamp,"native source unchanged")
 }
 for(ref in listOf("7","favorite:7","favorite:"+"0".repeat(64)+":7","favorite:"+"0".repeat(64)+":0")){
  val f=fixture();case(submit(f,ref)==no,"unbound/bad reference rejected");case(Env.kCalls==0,"bad reference no lookup");untouched(f,"bad reference")
 }
 run{val f=fixture();case(submit(f,expected="account-b")==no,"wrong expected account rejects");untouched(f,"wrong expected")}
 run{val f=fixture();Env.account="account-b";case(submit(f)==no,"current account changed before lookup");untouched(f,"prelookup account")}
 run{val f=fixture();Looper.onMain=true;case(submit(f)==no&&Env.kCalls==0,"main thread refuses lookup");Looper.onMain=false;untouched(f,"main")}
 run{val f=fixture();case(submit(f,guard={false})==no,"initial guard false");untouched(f,"initial guard")}
 run{val f=fixture();Env.row=null;case(submit(f)==no&&Env.kCalls==1,"missing local K object");untouched(f,"missing K")}
 run{val f=fixture();f.row.field_localId=8;case(submit(f)==no,"K returned wrong local ID");untouched(f,"wrong ID")}
 run{val f=fixture();Env.failResolve=true;case(submit(f)==no,"service failure stops");untouched(f,"service failure")}
 for(mode in listOf("nullProto","empty","multiple","wrongItem","wrongType","emptyMD5","badSize","badId","badSuffix")){
  val f=fixture()
  when(mode){
   "nullProto"->f.row.field_favProto=null
   "empty"->f.row.field_favProto.f.clear()
   "multiple"->f.row.field_favProto.f.add(f.data)
   "wrongItem"->{f.row.field_favProto.f.clear();f.row.field_favProto.f.add("not-data")}
   "wrongType"->f.data.I=4
   "emptyMD5"->f.data.M=""
   "badSize"->f.data.R=0
   "badId"->f.data.T="../escape"
   "badSuffix"->f.data.K="../amr"
  }
  case(submit(f)==no,"bad metadata $mode");untouched(f,"metadata $mode")
 }
 for(root in listOf("content://favorite/data","vfs://favorite/","relative/path","/path/that-does-not-exist","/","\u0000bad")){
  val f=fixture();Env.root=root;case(submit(f)==no,"non ordinary root rejected");untouched(f,"bad root")
 }
 for(type in listOf(3,4)){
  val f=fixture(type,false);case(submit(f)==no,"missing cache no send");untouched(f,"missing cache");case(!f.source.exists(),"no download/materialization creates source")
 }
 run{val f=fixture();f.source.writeBytes(ByteArray(voice.size));case(submit(f)==no,"matching size wrong MD5 rejects");untouched(f,"corrupt source")}
 run{val f=fixture();val bytes="#!SILK_V3fake-data".toByteArray();f.source.writeBytes(bytes);f.data.M=digest(bytes);f.data.R=bytes.size.toLong();case(submit(f)==no,"nonAMR voice not passed to fake sender");untouched(f,"SILK")}
 for(mode in listOf("deleted","changedMD5","changedKind","changedId","emptyProto")){
  val f=fixture();Env.useSecond=true
  val next=be2.u3().apply{field_localId=7;field_type=3;field_favProto=gd5.is0().apply{this.f.add(gd5.nr0().apply{I=3;T=f.data.T;K=f.data.K;M=f.data.M;R=f.data.R})}}
  when(mode){"deleted"->Env.second=null;"changedMD5"->{(next.field_favProto.f[0] as gd5.nr0).M="0".repeat(32);Env.second=next};"changedKind"->{next.field_type=4;Env.second=next};"changedId"->{next.field_localId=8;Env.second=next};"emptyProto"->{next.field_favProto.f.clear();Env.second=next}}
  case(submit(f)==no&&Env.kCalls==2,"postcopy fresh K rejects $mode");untouched(f,"fresh changed $mode")
 }
 run{val f=fixture();Env.rootSwitch=true;Env.nextRoot=File(f.root.parentFile,"new-root").apply{mkdir()}.path;case(submit(f)==no&&Env.rootCalls==2,"postcopy root switch stops");untouched(f,"root changed")}
 run{val f=fixture();Env.accountSwitch=true;case(submit(f)==no&&Env.account=="account-b","postcopy account switch stops");untouched(f,"postcopy account")}
 run{val f=fixture();var calls=0;case(submit(f,guard={++calls<8})==no,"midprepare guard expiration");untouched(f,"guard expiration")}
 for(type in listOf(1,2,5,8)){
  val f=fixture(type,false);case(submit(f)==unknown,"legacy supported kind still queued")
  case(Env.nativeCalls==0&&Handler.pending()==1&&Env.rootCalls==0,"native favorite only deferred once, no cache-root lookup")
  Handler.drain();case(Env.nativeCalls==1&&Env.nativeType==type&&Env.nativeOnMain,"exact native path once on simulated main")
  Handler.drain();case(Env.nativeCalls==1&&FavoriteSenderProbe.voices==0&&FavoriteSenderProbe.videos==0,"no duplicate or alternate sender")
 }
 run{val f=fixture(1,false);var current=true;case(submit(f,guard={current})==unknown,"queued while valid");current=false;Handler.drain();untouched(f,"queued guard expired")}
 run{val f=fixture(2,false);case(submit(f)==unknown,"queued before switch");Env.account="account-b";Handler.drain();untouched(f,"queued account switched")}
 run{val f=fixture(5,false);Handler.accept=false;case(submit(f)==no&&Handler.pending()==0,"handler rejection not submitted");untouched(f,"post rejected")}
 run{val f=fixture(8,false);Env.failNative=true;case(submit(f)==unknown,"native throw queued unknown");Handler.drain();case(Env.nativeCalls==1&&f.reports.size==1,"native failure observed not replayed");Handler.drain();case(Env.nativeCalls==1,"failed native no retry")}
 run{val f=fixture(99,false);case(submit(f)==no,"unsupported favorite kind stops");untouched(f,"unsupported type")}
 // Prefix pagination checks compile and execute real loadPage; real XML title parser is included.
 fun listRow(id:Long)=be2.u3().apply{field_localId=id;field_type=1;field_updateTime=123;field_xml="<title>Title\nLine</title>"}
 run{val f=fixture(1,false);Env.rows.clear();repeat(25){Env.rows.add(listRow(it+1L))};val page=f.api.loadPage("account-a");case(page.items.size==20&&page.hasMore&&page.nextOffset==20,"first page bounded21 prefix");case(Env.offset == -1&&Env.limit==21,"exact w6 query shape");case(page.items.first().title=="Title Line"&&page.items.first().updatedMillis==123000L,"actual XML/time normalization");val tail=f.api.loadPage("account-a",20);case(tail.items.size==5&&!tail.hasMore&&tail.nextOffset==40&&Env.limit==41,"second page prefix/drop semantics")}
 for(offset in listOf(-1,1,19,1000)) {val f=fixture();case(runCatching{f.api.loadPage("account-a",offset)}.isFailure&&Env.lists==0,"invalid offset rejected before query")}
 run{val f=fixture();Looper.onMain=true;case(runCatching{f.api.loadPage("account-a")}.isFailure&&Env.lists==0,"loadPage main rejected");Looper.onMain=false}
 run{val f=fixture();case(runCatching{f.api.loadPage("account-b")}.isFailure&&Env.lists==0,"loadPage current account only")}
 run{val f=fixture();Env.rows.clear();repeat(22){Env.rows.add(listRow(it+1L))};Env.ignoreLimit=true;case(runCatching{f.api.loadPage("account-a")}.isFailure,"overlimit native list rejected")}
 run{val f=fixture();Env.rows.clear();repeat(1001){Env.rows.add(listRow(it+1L))};val page=f.api.loadPage("account-a",980);case(page.items.size==20&&page.nextOffset==1000&&!page.hasMore&&page.limitReached,"1000item cap explicitly marked")}
 case(Env.downloads==0,"no download helper called across all routes")
 println("PASS $checks actual favorite-runtime integration checks with synthetic Android/host/sender substitutes; NOT device/VFS/media/financial verification")
 println("Generated fixture directory: $work")
}
