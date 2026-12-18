#!/usr/bin/env python3
"""Real retention/ad source JVM tests with native/Android substitutes; not device or actual proto bytes.

The companion ad command reuses this isolated compiler harness with --only-ads.
"""
from pathlib import Path
import argparse,subprocess,tempfile

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True)
 p.add_argument('--api-jar',type=Path);p.add_argument('--android-jar',type=Path);p.add_argument('--only-ads',action='store_true')
 a=p.parse_args();root=Path(__file__).resolve().parents[1]
 def jar(g,n,v):
  f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1,(n,f);return str(f[0])
 std=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0')
 compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');cor=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');ref=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
 command=['java','-cp',':'.join([compiler,std,ann,cor,ref]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
 actual=[root/'app/src/main/java/com/luckycry/blackearstud/xposed'/n for n in ('MomentsRetentionRuntime.kt','MomentsAdsRuntime.kt','RuntimeDiagnostics.kt')]
 actual.append(root/'app/src/main/java/com/luckycry/blackearstud/core/MomentsRetentionNoticeState.kt')
 ui_actual=root/'app/src/main/java/com/luckycry/blackearstud/xposed/MomentsRetentionUiRefresh.kt'
 with tempfile.TemporaryDirectory(prefix='blackearstud-moments-retention-') as tmp:
  work=Path(tmp);src=work/'src';classes=work/'classes';classes.mkdir()
  def put(n,t):
   f=src/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(t);return f
  stubs={
   'android/content/ContentValues.java':'''package android.content;import java.util.*;public class ContentValues {public final Map<String,Object> values=new HashMap<>();public void put(String k,Integer v){values.put(k,v);}public Integer getAsInteger(String k){return(Integer)values.get(k);}}''',
    'android/database/Cursor.java':'''package android.database;public interface Cursor {int getColumnIndexOrThrow(String s);boolean moveToNext();String getString(int n);int getInt(int n);long getLong(int n);void close();}''',
    'gd5/gj6.java':'package gd5;public class gj6 {}',
    'com/tencent/mm/network/y0.java':'package com.tencent.mm.network;public interface y0 {}',
    'com/tencent/mm/plugin/sns/model/l3.java':'package com.tencent.mm.plugin.sns.model;public class l3 {public void J(int a,int b,String c,gd5.gj6 d){}}',
    'com/tencent/mm/plugin/sns/model/v2.java':'package com.tencent.mm.plugin.sns.model;public class v2 {public void onGYNetEnd(int a,int b,int c,String d,com.tencent.mm.network.y0 e,byte[] f){}}',
    'com/tencent/mm/plugin/sns/model/r3.java':'package com.tencent.mm.plugin.sns.model;public class r3 {public void onGYNetEnd(int a,int b,int c,String d,com.tencent.mm.network.y0 e,byte[] f){}}',
    'com/tencent/mm/plugin/sns/model/u3.java':'package com.tencent.mm.plugin.sns.model;public class u3 {public void onGYNetEnd(int a,int b,int c,String d,com.tencent.mm.network.y0 e,byte[] f){}}',
    'com/tencent/mm/plugin/sns/storage/r2.java':'''package com.tencent.mm.plugin.sns.storage;import java.util.*;import android.content.ContentValues;import android.database.Cursor;
public class r2 {
 public final f2 storage;public int queries,patches,closed;public boolean failRead,failPatch,casFail,changeLocalBeforePatch;public String lastQuery,lastWhere;public String[] lastArgs;public int pretendSize=-1;
 public r2(f2 s){storage=s;}
 public Cursor B(String sql,String[] args){queries++;lastQuery=sql;lastArgs=args;if(failRead)throw new IllegalStateException("private-read");
  if(!sql.startsWith("SELECT snsId,userName,sourceType,type,localFlag,length(content) AS bes_content_len FROM SnsInfo ")||!sql.endsWith("LIMIT 513"))throw new AssertionError(sql);
  int bit=sql.contains("(sourceType & 2)!=0")?2:sql.contains("(sourceType & 4)!=0")?4:8;
  List<SnsInfo> rows=new ArrayList<>();for(SnsInfo row:storage.rows.values())if(row.field_snsId!=0&&!Objects.equals(row.field_userName,args[0])&&(row.field_sourceType&bit)!=0&&(!sql.contains("userName='friend'")||Objects.equals(row.field_userName,"friend")))rows.add(row);
  rows.sort(Comparator.comparingLong(r->r.field_snsId));if(rows.size()>513)rows=new ArrayList<>(rows.subList(0,513));
  final List<SnsInfo> selected=rows;return new Cursor(){int pos=-1;String[] names={"snsId","userName","sourceType","type","localFlag","bes_content_len"};public int getColumnIndexOrThrow(String s){for(int i=0;i<names.length;i++)if(names[i].equals(s))return i;throw new IllegalArgumentException();}public boolean moveToNext(){return ++pos<selected.size();}public String getString(int n){return selected.get(pos).field_userName;}public long getLong(int n){return selected.get(pos).field_snsId;}public int getInt(int n){SnsInfo r=selected.get(pos);return n==2?r.field_sourceType:n==3?r.field_type:n==4?r.field_localFlag:pretendSize>=0?pretendSize:r.field_content==null?0:r.field_content.length;}public void close(){closed++;}};
 }
 public int p(String table,ContentValues values,String where,String[] args){patches++;lastWhere=where;lastArgs=args;if(!table.equals("SnsInfo")||values.values.size()!=1||!values.values.containsKey("sourceType"))throw new AssertionError("overbroad update");if(failPatch)throw new IllegalStateException("private-patch");if(casFail)return 0;SnsInfo row=storage.rows.get(Long.parseLong(args[0]));if(changeLocalBeforePatch&&row!=null)row.field_localFlag=256;if(row==null||!Objects.equals(row.field_userName,args[1])||row.field_sourceType!=Integer.parseInt(args[2])||row.field_localFlag!=Integer.parseInt(args[3])||row.field_type!=Integer.parseInt(args[4]))return 0;row.field_sourceType=values.getAsInteger("sourceType");return 1;}
}''',
    'android/content/Context.java':'package android.content;public class Context {}',
    'android/app/Application.java':'package android.app;public class Application extends android.content.Context {}',
    'android/text/Spanned.java':'''package android.text;public interface Spanned extends CharSequence {int SPAN_EXCLUSIVE_EXCLUSIVE=33;<T>T[] getSpans(int a,int b,Class<T> type);int getSpanStart(Object what);int getSpanEnd(Object what);}''',
    'android/text/SpannableStringBuilder.java':'''package android.text;import java.util.*;public class SpannableStringBuilder implements Spanned {
     public final StringBuilder text=new StringBuilder();private final List<Object[]> spans=new ArrayList<>();public SpannableStringBuilder(){}public SpannableStringBuilder(CharSequence s){append(s);}public SpannableStringBuilder append(char c){text.append(c);return this;}public SpannableStringBuilder append(CharSequence s){if(s==null)s="null";int offset=text.length();text.append(s);if(s instanceof Spanned){Spanned p=(Spanned)s;for(Object tag:p.getSpans(0,s.length(),Object.class))spans.add(new Object[]{tag,offset+p.getSpanStart(tag),offset+p.getSpanEnd(tag)});}return this;}public int length(){return text.length();}public char charAt(int i){return text.charAt(i);}public CharSequence subSequence(int a,int b){return text.substring(a,b);}public String toString(){return text.toString();}public void setSpan(Object tag,int a,int b,int flags){spans.add(new Object[]{tag,a,b});}public <T>T[] getSpans(int a,int b,Class<T> type){List<T> out=new ArrayList<>();for(Object[] x:spans)if(type.isInstance(x[0])&&(Integer)x[1]<=b&&(Integer)x[2]>=a)out.add(type.cast(x[0]));@SuppressWarnings("unchecked") T[] arr=(T[])java.lang.reflect.Array.newInstance(type,out.size());return out.toArray(arr);}public int getSpanStart(Object tag){for(Object[] x:spans)if(x[0]==tag)return(Integer)x[1];return -1;}public int getSpanEnd(Object tag){for(Object[] x:spans)if(x[0]==tag)return(Integer)x[2];return -1;}
    }''',
    'com/tencent/mm/sdk/platformtools/n3.java':'package com.tencent.mm.sdk.platformtools;public class n3 {}',
    'gd5/sf6.java':'package gd5;public class sf6 {public int h,p,m;public String d;}',
    'gd5/tf6.java':'package gd5;public class tf6 {public long d,e;public sf6 f;}',
    'com/tencent/mm/plugin/sns/model/f3.java':'package com.tencent.mm.plugin.sns.model;public class f3 {public boolean L(gd5.tf6 a,gd5.sf6 b,long id,long parent,String client,com.tencent.mm.sdk.platformtools.n3 handler){return true;}}',
    'com/tencent/mm/plugin/sns/model/r2.java':'package com.tencent.mm.plugin.sns.model;public class r2 {public int f;public long g;public gd5.mg6 i;public void onGYNetEnd(int a,int b,int c,String d,com.tencent.mm.network.y0 e,byte[] f){}}',
    'com/tencent/mm/plugin/sns/model/w5.java':'package com.tencent.mm.plugin.sns.model;public class w5 {public static long o(com.tencent.mm.plugin.sns.storage.SnsInfo info,com.tencent.mm.protocal.protobuf.SnsObject object,String user,int source){return object.Id;}}',
    'com/tencent/mm/plugin/sns/ui/bu.java':'package com.tencent.mm.plugin.sns.ui;public class bu {}',
    'com/tencent/mm/plugin/sns/ui/r1.java':'package com.tencent.mm.plugin.sns.ui;public interface r1 {}',
    'com/tencent/mm/plugin/sns/ui/widget/t2.java':'package com.tencent.mm.plugin.sns.ui.widget;public class t2 {public static CharSequence f(android.content.Context ctx,gd5.mg6 node,com.tencent.mm.plugin.sns.ui.r1 callback,int type,String owner,int scene,boolean commentStory,boolean likeStory,com.tencent.mm.plugin.sns.storage.SnsInfo info){return node.h;}}',
    'com/tencent/mm/storage/e8.java':'package com.tencent.mm.storage;public class e8 {}',
    'com/tencent/mm/plugin/sns/ui/ou.java':'package com.tencent.mm.plugin.sns.ui;public class ou {public com.tencent.mm.plugin.sns.storage.SnsInfo a;public long j;public String k;public CharSequence e;}',
    'com/tencent/mm/plugin/sns/data/a1.java':'package com.tencent.mm.plugin.sns.data;import java.util.*;public class a1 {public static com.tencent.mm.plugin.sns.ui.ou F0(com.tencent.mm.plugin.sns.storage.SnsInfo info,com.tencent.mm.protocal.protobuf.SnsObject obj,android.content.Context ctx,com.tencent.mm.plugin.sns.ui.bu a,boolean b,com.tencent.mm.storage.e8 c,String s,Map m,Map n,List l){return new com.tencent.mm.plugin.sns.ui.ou();}}',
    'cl4/p.java':'package cl4;public class p {public int reads;public com.tencent.mm.plugin.sns.storage.SnsInfo info;public String text="";public com.tencent.mm.plugin.sns.storage.SnsInfo Y0(){reads++;return info;}public String V0(){return text;}}',
    'el4/b.java':'package el4;public class b {public int reads;public cl4.p value;public cl4.p n(){reads++;return value;}}',
    'yk4/o2.java':'package yk4;public class o2 {public int reads;public el4.b value;public el4.b getData(){reads++;return value;}public void t(){}}',
   'android/content/SharedPreferences.java':'package android.content;public interface SharedPreferences {boolean getBoolean(String k,boolean d);String getString(String k,String d);}',
   'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.Executable;import java.util.List;public interface XposedInterface{HookBuilder hook(Executable e);default boolean deoptimize(Executable e){return true;}interface HookBuilder{HookBuilder setId(String s);HookHandle intercept(Hooker h);}interface HookHandle{default void unhook(){}}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object> getArgs();Object getThisObject();Object proceed()throws Throwable;Object proceed(Object[] a)throws Throwable;}}''',
   'com/tencent/mm/protobuf/f.java':'''package com.tencent.mm.protobuf;import java.io.*;public class f implements Serializable {public static int parses;public f parseFrom(byte[] b)throws Exception{parses++;return(f)new ObjectInputStream(new ByteArrayInputStream(b)).readObject();}public byte[] toByteArray()throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();new ObjectOutputStream(b).writeObject(this);return b.toByteArray();}}''',
   'com/tencent/mm/protocal/protobuf/SnsObject.java':'''package com.tencent.mm.protocal.protobuf;import java.util.*;public class SnsObject extends com.tencent.mm.protobuf.f{public long Id;public String Username;public int DeleteFlag,NoChange,CommentCount,CommentUserListCount;public LinkedList<gd5.mg6> CommentUserList=new LinkedList<>();public String unrelated="keep-fresh";}''',
   'com/tencent/mm/protocal/protobuf/TimeLineObject.java':'''package com.tencent.mm.protocal.protobuf;public class TimeLineObject extends com.tencent.mm.protobuf.f{public String ContentDesc;public String media="cached-media";}''',
   'gd5/mg6.java':'''package gd5;public class mg6 extends com.tencent.mm.protobuf.f{public String d,h;public int i,m,g,s;public long r;public String untouched="node";}''',
   'lm/ua.java':'''package lm;public class ua {public long field_snsId;public String field_userName;public int field_sourceType,field_localFlag,field_type=1,field_subType=17;public byte[] field_content,field_attrBuf,field_postBuf;public boolean __hadSetattrBuf=true,__hadSetsourceType=true,__hadSetcontent=true;}''',
   'com/tencent/mm/plugin/sns/storage/SnsInfo.java':'''package com.tencent.mm.plugin.sns.storage;public class SnsInfo extends lm.ua {public int localid=5,attrSets;public String contentByteMd5="";public void setAttrBuf(byte[] value){field_attrBuf=value;attrSets++;contentByteMd5=Integer.toHexString(java.util.Arrays.hashCode(field_content))+Integer.toHexString(java.util.Arrays.hashCode(value));}public void setExtFlag(){field_localFlag|=2;}public boolean isAd(){return(field_sourceType&32)!=0;}public static SnsInfo getNewSnsInfo(SnsInfo original){SnsInfo out=new SnsInfo();out.localid=original.localid;return out;}}''',
   'com/tencent/mm/plugin/sns/storage/f2.java':'''package com.tencent.mm.plugin.sns.storage;import java.util.*;public class f2{public Map<Long,SnsInfo> rows=new HashMap<>();public final r2 d=new r2(this);public int lookups,clears;public boolean failLookup,switchOnLookup;public SnsInfo V1(long id){lookups++;if(failLookup)throw new IllegalStateException("private-value");if(switchOnLookup)w41.z1.account="switched";return rows.get(id);}public boolean A5(long id,SnsInfo info){return true;}public boolean k5(SnsInfo info){return true;}public void D5(String where){clears++;rows.values().forEach(r->{if(!where.contains("userName='friend'")||Objects.equals(r.field_userName,"friend"))r.field_sourceType&=~2;});}public void Q5(String user,boolean me,String where){clears++;rows.values().forEach(r->{if(!where.contains("userName='friend'")||Objects.equals(r.field_userName,"friend"))r.field_sourceType&=~(me?4:8);});}public boolean delete(long id){return rows.remove(id)!=null;}}''',
   'w41/z1.java':'''package w41;public class z1 {public static String account="self";public static String u(){return account;}}''',
   'com/tencent/mm/plugin/sns/model/x.java':'''package com.tencent.mm.plugin.sns.model;import java.util.*;public class x{public static LinkedList<Object> e(LinkedList<Object> ads){return ads;}public static void i(List<?> ads,List<?> ordinary,boolean top,int scene){}}''',
   'bc4/g.java':'''package bc4;import java.util.*;public class g{public List<Object> j(){return new ArrayList<>();}}'''
  }
  for n,t in stubs.items():put(n,t)
  subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
  test=put('MomentsRuntimeTest.kt',r'''package com.luckycry.blackearstud.xposed
import android.app.Application
import android.content.SharedPreferences
import com.tencent.mm.plugin.sns.storage.SnsInfo
import com.tencent.mm.plugin.sns.storage.f2
import com.tencent.mm.protocal.protobuf.SnsObject
import com.tencent.mm.protocal.protobuf.TimeLineObject
import gd5.mg6
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import java.util.LinkedList
private var checks=0
private fun verify(ok:Boolean,why:String){check(ok){"test $checks: $why"};checks++}
private class Prefs:SharedPreferences{
 val values=mutableMapOf<String,Any>();var fail=false
 override fun getBoolean(k:String,d:Boolean):Boolean {if(fail)error("private-pref");return values[k]?.let{it as Boolean}?:d}
 override fun getString(k:String,d:String?):String?=values[k]?.let{it as String}?:d
}
private class Engine:X{
 val hooks=linkedMapOf<Executable,X.Hooker>();val ids=mutableListOf<String>();val deoptimized=mutableListOf<Executable>();var failName:String?=null
 override fun deoptimize(e:Executable):Boolean{deoptimized+=e;return true;}
 override fun hook(e:Executable):X.HookBuilder=object:X.HookBuilder{
  override fun setId(id:String):X.HookBuilder{ids+=id;return this}
  override fun intercept(h:X.Hooker):X.HookHandle {if(e.name==failName)error("private-install");hooks[e]=h;return object:X.HookHandle{}}
 }
 fun call(name:String,owner:Any?,args:List<Any?>,result:Any?=true,error:Throwable?=null,action:((List<Any?>)->Any?)?=null):Call{
  val call=Call(owner,args,result,error,action);val hook=hooks.entries.single{it.key.name==name&&(owner==null||it.key.declaringClass.isInstance(owner))}.value
  call.value=hook.intercept(call);return call
 }
}
private class Call(private val owner:Any?,private val values:List<Any?>,private val result:Any?,private val error:Throwable?,private val action:((List<Any?>)->Any?)?=null):X.Chain{
 var calls=0;var forwarded:List<Any?>?=null;var value:Any?=null
 override fun getArgs()=values
 override fun getThisObject()=owner
 override fun proceed():Any?{calls++;forwarded=values;if(error!=null)throw error;return action?.invoke(values)?:result}
 override fun proceed(a:Array<Any?>):Any?{calls++;forwarded=a.toList();if(error!=null)throw error;return action?.invoke(a.toList())?:result}
}
private fun node(id:Int,user:String="friend",text:String="comment",kind:Int=2,time:Int=1_800_000_000)=mg6().apply{m=id;i=time;g=kind;d=user;h=text}
private fun proto(id:Long=77,owner:String="friend",comments:List<mg6> = emptyList())=SnsObject().apply{
 Id=id;Username=owner;CommentUserList=LinkedList(comments);CommentCount=comments.size;CommentUserListCount=comments.size
}
private fun row(source:Int=2,owner:String="friend",comments:List<mg6> = emptyList()):SnsInfo=SnsInfo().apply{
 field_snsId=77;field_userName=owner;field_sourceType=source
 field_content=TimeLineObject().apply{ContentDesc="post"}.toByteArray();field_attrBuf=proto(owner=owner,comments=comments).toByteArray()
 field_postBuf=byteArrayOf(9,8)
}
private fun parseObject(bytes:ByteArray)=SnsObject().parseFrom(bytes) as SnsObject
private fun parseTimeline(bytes:ByteArray)=TimeLineObject().parseFrom(bytes) as TimeLineObject
private fun retention(){
 val p=Prefs();val e=Engine();val logs=mutableListOf<String>();val runtime=MomentsRetentionRuntime(e,Application(),p){s,t->logs+=s+":"+t?.message}
 runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader())
 verify(e.hooks.size==15,"two writes, four refresh scopes, two source clears, two comment scopes, two classic notice hooks, two improve notice hooks, one legacy comment formatter migration");verify(e.hooks.keys.none{it.name in setOf("delete","B","p","rawQuery")},"no delete or global query/update hook")
 verify(e.deoptimized.size==1&&e.deoptimized.single().name=="t"&&e.deoptimized.single().declaringClass.name=="yk4.o2","only exact Improve content binder is deoptimized once; no DB/network or broad method deoptimization")
 val db=f2();val old=row(comments=listOf(node(1),node(2,"self"),node(3,"other")));db.rows[77L]=old
 var incoming=row(0,comments=listOf(node(3,"other")))
 var call=e.call("A5",db,listOf(77L,incoming))
 verify(call.calls==1&&call.forwarded!![1]===incoming&&db.lookups==0,"default off is native without DB lookup")
 p.values["moments_anti_recall_enabled"]=true
 call=e.call("A5",db,listOf(77L,incoming));val copy=call.forwarded!![1] as SnsInfo
 verify(call.calls==1&&copy!==incoming&&call.value==true,"native write once with copy and original result")
 verify(copy.field_sourceType==2&&incoming.field_sourceType==0,"only copy restores visible source")
 verify(copy.field_content.contentEquals(old.field_content)&&parseTimeline(copy.field_content).ContentDesc=="post","source retention preserves exact native body; no deletion marker persisted")
 verify(parseTimeline(copy.field_content).media=="cached-media","cached media descriptors preserved")
 verify(copy.field_subType==17&&copy.field_postBuf.contentEquals(byteArrayOf(9,8)),"all unrelated incoming columns preserved")
 verify(copy.field_postBuf!==incoming.field_postBuf,"byte columns detached")
 verify(copy.__hadSetsourceType&&copy.__hadSetcontent&&copy.__hadSetattrBuf,"native convertTo dirty columns are explicitly set")
 val merged=parseObject(copy.field_attrBuf)
 verify(merged.CommentUserList.map{it.m}==listOf(3,1),"fresh comments first, only other cached deleted comment appended")
 verify(merged.CommentUserList[1].h=="[已删除] comment","generic retained comment displays only user-configured notice text")
 verify(merged.CommentCount==2&&merged.CommentUserListCount==2&&merged.unrelated=="keep-fresh","both native counts consistent; other metadata fresh")
 verify(parseObject(incoming.field_attrBuf).CommentUserList.size==1&&parseObject(old.field_attrBuf).CommentUserList[0].h=="comment","no shared proto mutation")
 p.values["moments_retain_post_text"]="[gone]";p.values["moments_retain_comment_text"]="[lost]"
 call=e.call("k5",db,listOf(incoming));val second=call.forwarded!![0] as SnsInfo
 verify(second.field_content.contentEquals(old.field_content),"legacy custom post notice never rewrites native body")
 verify(parseObject(second.field_attrBuf).CommentUserList.last().h=="[lost] comment","generic restored comment honors requested custom notice without fixed technical suffix")
 p.values["moments_retain_post_notice"]=false;p.values["moments_retain_comment_notice"]=false
 call=e.call("A5",db,listOf(77L,incoming));val plain=call.forwarded!![1] as SnsInfo
 verify(plain.field_content.contentEquals(old.field_content),"post retention without marker")
 verify(parseObject(plain.field_attrBuf).CommentUserList.last().h=="comment","comment retained without marker")
 p.values["moments_retain_comments"]=false
 call=e.call("A5",db,listOf(77L,incoming));verify((call.forwarded!![1] as SnsInfo).field_attrBuf.contentEquals(incoming.field_attrBuf),"comments off preserves fresh attr bytes")
 for(source in listOf(0,1,32,34)){
  val before=row(source);db.rows[77L]=before
  call=e.call("A5",db,listOf(77L,incoming));verify(call.forwarded!![1]===incoming,"unknown/nonvisible/ad source $source pass")
 }
 db.rows[77L]=row(owner="self");incoming=row(0,owner="self")
 call=e.call("A5",db,listOf(77L,incoming));verify(call.forwarded!![1]===incoming,"self deletion not blocked")
 db.rows[77L]=old;incoming=row(0)
 for(mutator in listOf<(SnsInfo)->Unit>({it.field_userName="wrong"},{it.field_localFlag=32},{it.field_type=99},{it.field_snsId=0})){
  val candidate=row(0);mutator(candidate);call=e.call("A5",db,listOf(77L,candidate));verify(call.forwarded!![1]===candidate,"invalid input is native")
 }
 db.rows.clear();call=e.call("A5",db,listOf(77L,incoming));verify(call.forwarded!![1]===incoming,"uncached is not restored")
 db.rows[77L]=old;db.failLookup=true;call=e.call("A5",db,listOf(77L,incoming));verify(call.forwarded!![1]===incoming&&call.calls==1,"lookup failure fail open")
 db.failLookup=false;p.fail=true;val lookups=db.lookups;call=e.call("A5",db,listOf(77L,incoming));verify(db.lookups==lookups,"preference failure fail closed without lookup");p.fail=false
 p.values["moments_retain_comments"]=true
 val notWritten=row(2);notWritten.__hadSetattrBuf=false
 call=e.call("A5",db,listOf(77L,notWritten));verify(call.forwarded!![1]===notWritten,"non-dirty attr is not a deleted-comment update")
 val absentSource=row(0);absentSource.__hadSetsourceType=false;absentSource.__hadSetattrBuf=false
 call=e.call("A5",db,listOf(77L,absentSource));verify(call.forwarded!![1]===absentSource,"default zero source without dirty flag is not a tombstone")
 for(mode in 0..5){
  val fresh=row(2,comments=listOf(node(3,"other")));val obj=parseObject(fresh.field_attrBuf)
  when(mode){0->obj.CommentCount=9;1->obj.CommentUserListCount=9;2->obj.Id=66;3->obj.Username="wrong";4->obj.DeleteFlag=1;5->obj.NoChange=1}
  fresh.field_attrBuf=obj.toByteArray();call=e.call("A5",db,listOf(77L,fresh));verify(call.forwarded!![1]===fresh,"incomplete/unknown sync $mode not merged")
 }
 val fresh=row(2,comments=listOf(node(1),node(3,"other")));call=e.call("A5",db,listOf(77L,fresh));verify(call.forwarded!![1]===fresh,"only own missing comment never retained")
 val failure=IllegalStateException("native-private")
 try{e.call("A5",db,listOf(77L,incoming),error=failure);error("must throw")}catch(t:Throwable){verify(t===failure,"native failure identity preserved")}
 verify(logs.none{it.contains("private-value")||it.contains("private-pref")},"reports are sanitized")
 val partial=Engine().apply{failName="A5"};MomentsRetentionRuntime(partial,Application(),p){_,_->}.install(ClassLoader.getSystemClassLoader());verify(partial.hooks.keys.any{it.name=="k5"}&&partial.hooks.keys.none{it.name=="A5"},"independent installation survives one rejected write hook")
 // Preserve the original regressions without treating a magic assertion total as coverage.
 sourceFilters(e,p,logs)
 // New regression functions must be invoked below, not merely defined.
 friendFlags(e,p)
 commentEvents()
 renderNotices()
 uiRequests()
 legacyCommentDisplay()
 println("PASS $checks real MomentsRetentionRuntime JVM assertions (decoded comment/source flows and render wrappers; Android/proto/DB substitutes, not device)")
}
private fun sourceFilters(e:Engine,p:Prefs,logs:List<String>){
 val timeline=com.tencent.mm.plugin.sns.model.l3()
 val profile=com.tencent.mm.plugin.sns.model.r3()
 val where=" where (sourceType & 2 != 0) AND snsId != 0"
 fun sourceRow(id:Long,source:Int=2,owner:String="friend")=row(source,owner).apply{field_snsId=id}
 fun clear(db:f2,flag:Int=2,filter:String=where,after:()->Unit={}):Call =
  if(flag==2)e.call("D5",db,listOf(filter),result=null,action={db.D5(filter);after();null})
  else e.call("Q5",db,listOf("unused",flag==4,filter),result=null,action={db.Q5("unused",flag==4,filter);after();null})
 fun scoped(db:f2,flag:Int=2,filter:String=where,after:()->Unit={}):Call =
  if(flag==2)e.call("J",timeline,listOf(0,0,"",gd5.gj6()),result=null,action={clear(db,flag,filter,after);null})
  else e.call("onGYNetEnd",profile,listOf(0,0,0,"",null,null),result=null,action={clear(db,flag,filter,after);null})
 p.values["moments_anti_recall_enabled"]=true;w41.z1.account="self"
 var db=f2();db.rows[77]=sourceRow(77,6)
 var rewritten:SnsInfo?=null
 e.call("J",timeline,listOf(0,0,"",gd5.gj6()),result=null,action={
  val incoming=sourceRow(77,4).apply{field_content=TimeLineObject().apply{ContentDesc="unchanged cached post"}.toByteArray()}
  val call=e.call("A5",db,listOf(77L,incoming));rewritten=call.forwarded!![1] as SnsInfo;null
 })
 verify(rewritten!!.field_sourceType==6,"ordinary nonempty native w5.h refresh clearing 6 to4 restores only bit2")
 verify(parseTimeline(rewritten!!.field_content).ContentDesc=="unchanged cached post","ordinary source omission not falsely labelled server-deleted")
 val outside=sourceRow(77,4);val passed=e.call("A5",db,listOf(77L,outside))
 verify(passed.forwarded!![1]===outside,"nonzero source change outside refresh context stays native")
 for(flag in listOf(4,8)){
  db=f2();db.rows[77]=sourceRow(77,flag)
  e.call("onGYNetEnd",profile,listOf(0,0,0,"",null,null),result=null,action={
   rewritten=e.call("A5",db,listOf(77L,sourceRow(77,0))).forwarded!![1] as SnsInfo;null
  })
  verify(rewritten!!.field_sourceType==flag&&parseTimeline(rewritten!!.field_content).ContentDesc=="post","profile per-row source $flag restoration has no false deletion mark")
 }
 for(mode in 0..3){
  db=f2();db.rows[77]=sourceRow(77,if(mode==1)34 else 6,if(mode==0)"self" else "friend")
  val incoming=sourceRow(77,if(mode==1)32 else 4,if(mode==0)"self" else "friend")
  if(mode==2)incoming.__hadSetsourceType=false
  e.call("J",timeline,listOf(0,0,"",gd5.gj6()),result=null,action={
   if(mode==3)w41.z1.account="switched"
   rewritten=e.call("A5",db,listOf(77L,incoming)).forwarded!![1] as SnsInfo;null
  })
  verify(rewritten===incoming,"scoped source update self/ad/absent-dirty/account-switch case $mode remains native")
  w41.z1.account="self"
 }
 db=f2();db.rows[1]=sourceRow(1)
 val unscoped=clear(db)
 verify(unscoped.calls==1&&db.rows[1]!!.field_sourceType==0&&db.d.queries==0,"direct cleanup source-clear stays native without DB scan")
 db=f2();db.rows[1]=sourceRow(1);db.rows[2]=sourceRow(2,2,"self");db.rows[3]=sourceRow(3,34);db.rows[4]=sourceRow(4,2,"other")
 val body=db.rows[1]!!.field_content.copyOf();val attr=db.rows[1]!!.field_attrBuf.copyOf()
 var c=scoped(db)
 verify(c.calls==1&&db.clears==1,"exact scoped native response and source clear each proceed once")
 verify(db.rows[1]!!.field_sourceType==2&&db.rows[4]!!.field_sourceType==2,"cached other timeline rows retain native visibility bit")
 verify(db.rows[2]!!.field_sourceType==0&&db.rows[3]!!.field_sourceType==32,"self and advertisement source changes remain native")
 verify(db.rows[1]!!.field_content.contentEquals(body)&&db.rows[1]!!.field_attrBuf.contentEquals(attr),"refresh omission does not falsely mark deleted or replace body/likes/comments")
 verify(db.d.closed==1&&db.d.lastQuery.contains(where)&&db.d.lastQuery.endsWith("LIMIT 513"),"bounded metadata SELECT retains exact native filter and closes cursor")
 verify(!db.d.lastQuery.contains("SELECT *")&&db.d.lastWhere=="snsId=? AND userName=? AND sourceType=? AND localFlag=? AND type=?","closed projection and identity/source compare-and-set patch")
 for(flag in listOf(4,8)){
  db=f2();db.rows[1]=sourceRow(1,flag);scoped(db,flag," where userName='friend' AND snsId != 0")
  verify(db.rows[1]!!.field_sourceType==flag,"profile source flag $flag restored")
  val incoming=row(0);db.rows[77]=sourceRow(77,flag)
  val direct=e.call("A5",db,listOf(77L,incoming));verify((direct.forwarded!![1] as SnsInfo).field_sourceType==flag,"existing exact write recognizes profile flag $flag")
 }
 db=f2();db.rows[1]=sourceRow(1,2);db.rows[4]=sourceRow(4,2,"other");scoped(db,filter=" where userName='friend' AND snsId != 0")
 verify(db.rows[1]!!.field_sourceType==2&&db.rows[4]!!.field_sourceType==2&&db.d.patches==1,"native owner range remains untouched outside the filter")
 db=f2();db.rows[1]=sourceRow(1,2);scoped(db,after={db.rows[1]!!.field_sourceType=16})
 verify(db.rows[1]!!.field_sourceType==18,"restore ORs only cleared bit into fresh source, preserving unrelated new flag")
 db=f2();db.rows[1]=sourceRow(1);scoped(db,after={db.rows.remove(1)})
 verify(db.rows.isEmpty()&&db.d.patches==0,"actual hard-deleted row is never recreated")
 db=f2();db.rows[1]=sourceRow(1);scoped(db,after={db.rows[1]!!.field_userName="newowner"})
 verify(db.rows[1]!!.field_sourceType==0&&db.d.patches==0,"owner changed during clear is not overwritten")
 db=f2();db.rows[1]=sourceRow(1);scoped(db,after={db.rows[1]!!.field_localFlag=32})
 verify(db.rows[1]!!.field_sourceType==0&&db.d.patches==0,"local lifecycle state changed during clear is not overwritten")
 db=f2();db.rows[1]=sourceRow(1);scoped(db,after={w41.z1.account="other-account"})
 verify(db.rows[1]!!.field_sourceType==0&&db.d.patches==0,"account change before restore abandons work")
 w41.z1.account="self";db=f2();db.rows[1]=sourceRow(1);db.switchOnLookup=true;scoped(db)
 verify(db.d.patches==0,"account change inside fresh lookup prevents CAS update")
 w41.z1.account="self";db=f2();db.rows[1]=sourceRow(1);db.d.casFail=true
 val beforePreserve=RuntimeDiagnostics.count("sns_retain.preserved");scoped(db)
 verify(db.rows[1]!!.field_sourceType==0&&RuntimeDiagnostics.count("sns_retain.preserved")==beforePreserve,"CAS rejection is not counted as a successful preservation")
 db=f2();for(i in 1L..513L)db.rows[i]=sourceRow(i);scoped(db)
 verify(db.d.patches==0&&db.rows.values.all{it.field_sourceType==0},"over 512 rows skips the whole batch without arbitrary partial restoration")
 db=f2();for(i in 1L..20L)db.rows[i]=sourceRow(i);db.d.pretendSize=1_000_000;scoped(db)
 verify(db.d.patches==0&&db.d.closed==1,"aggregate sixteen-MiB future lookup budget skips and closes entire batch")
 for(filter in listOf("", "WHERE 1=1; DELETE FROM SnsInfo", " where 1=1 --", " where 1=1 ORDER BY snsId", " where snsId IN (SELECT snsId FROM SnsInfo)")){
  db=f2();db.rows[1]=sourceRow(1);scoped(db,filter=filter)
  verify(db.d.queries==0&&db.d.patches==0&&db.clears==1,"unknown native filter grammar is passed through without injected query")
 }
 for(state in 0..1){
  db=f2();db.rows[1]=sourceRow(1);p.values["moments_anti_recall_enabled"]=state!=0;p.fail=state==1
  scoped(db);verify(db.d.queries==0&&db.d.patches==0&&db.rows[1]!!.field_sourceType==0,"disabled/failing preferences perform zero metadata reads")
 }
 p.fail=false;p.values["moments_anti_recall_enabled"]=true
 db=f2();db.rows[1]=sourceRow(1);db.d.failRead=true;scoped(db)
 verify(db.clears==1&&db.d.patches==0,"metadata read failure never suppresses native clear")
 db=f2();db.rows[1]=sourceRow(1);db.d.failPatch=true;scoped(db)
 verify(db.clears==1&&db.d.patches==1&&db.rows[1]!!.field_sourceType==0,"uncertain update failure has no replay")
 val failure=IllegalStateException("private-native");db=f2();db.rows[1]=sourceRow(1);var clears=0
 try{scoped(db,after={clears++;throw failure});error("missing throw")}catch(t:Throwable){verify(t===failure&&clears==1&&db.d.patches==0,"native exception identity propagates once, with no restoration after failed clear")}
 db.rows[1]!!.field_sourceType=2;val reads=db.d.queries;clear(db)
 verify(db.d.queries==reads&&db.rows[1]!!.field_sourceType==0,"ThreadLocal refresh scope removed in finally after exception")
 db=f2();db.rows[1]=sourceRow(1)
 e.call("J",timeline,listOf(0,0,"",gd5.gj6()),result=null,action={
  try{e.call("onGYNetEnd",profile,listOf(0,0,0,"",null,null),error=failure)}catch(_:Throwable){}
  clear(db);null
 })
 verify(db.rows[1]!!.field_sourceType==2,"nested exceptional profile scope restores outer timeline scope")
 db=f2();db.rows[1]=sourceRow(1);db.rows[2]=sourceRow(2)
 val derived=object:com.tencent.mm.plugin.sns.model.l3(){}
 e.call("J",derived,listOf(0,0,"",gd5.gj6()),result=null,action={clear(db);null})
 verify(db.d.queries==0&&db.d.patches==0,"unknown native response subclass is not granted refresh scope")
 db=f2();db.rows[1]=sourceRow(1);verify(db.delete(1)&&db.rows.isEmpty(),"self/UI/direct deletion stays fully native")
 verify(logs.none{it.contains("private-read")||it.contains("private-patch")||it.contains("private-native")||it.contains("userName=")},"new diagnostics contain fixed codes and exception class only")
 verify(RuntimeDiagnostics.count("sns_retain.filter_entry")>0&&RuntimeDiagnostics.count("sns_retain.cached_found")>0&&RuntimeDiagnostics.count("sns_retain.preserved")>0&&RuntimeDiagnostics.count("sns_retain.budget_skip")>0,"diagnostics distinguish entry, cached rows, successful restore and budget rejection")
}
private fun friendFlags(e:Engine,p:Prefs){
 val scope=com.tencent.mm.plugin.sns.model.l3()
 val profile=com.tencent.mm.plugin.sns.model.r3()
 p.values["moments_anti_recall_enabled"]=true;w41.z1.account="self"
 fun clear(db:f2,flag:Int=2,after:()->Unit={}) {
  val where=if(flag==2) " where (sourceType & 2 != 0) AND snsId != 0" else " where userName='friend' AND snsId != 0"
  val action={_:List<Any?> ->
   if(flag==2)e.call("D5",db,listOf(where),result=null,action={db.D5(where);after();null})
   else e.call("Q5",db,listOf("unused",flag==4,where),result=null,action={db.Q5("unused",flag==4,where);after();null})
   null
  }
  if(flag==2)e.call("J",scope,listOf(0,0,"",gd5.gj6()),result=null,action=action)
  else e.call("onGYNetEnd",profile,listOf(0,0,0,"",null,null),result=null,action=action)
 }
 // Actual w5.o calls SnsInfo.setExtFlag for SnsObject.ExtFlag & 1.
 // The prior mock left every remote post at localFlag=0 and hid this bug.
 for(flag in listOf(2,4,8)){
  val db=f2();val old=row(flag).apply{setExtFlag()};db.rows[77]=old
  val found=RuntimeDiagnostics.count("sns_retain.cached_found");val preserved=RuntimeDiagnostics.count("sns_retain.preserved")
  clear(db,flag)
  verify(old.field_sourceType==flag&&old.field_localFlag==2,"normal BIDIRFRIEND bit2 source $flag survives refresh, local flag unchanged")
  verify(RuntimeDiagnostics.count("sns_retain.cached_found")==found+1&&RuntimeDiagnostics.count("sns_retain.preserved")==preserved+1,"normal bit2 row is a real candidate and CAS success, not just hook-entry count")
  verify(db.d.lastWhere.contains("localFlag=?")&&db.d.lastArgs[3]=="2","CAS binds the exact fresh local state2")
  verify(!db.d.lastQuery.contains("localFlag=0"),"metadata query cannot silently exclude normal remote bit2")
 }
 for(local in listOf(0,2)){
  val db=f2();val old=row(6).apply{field_localFlag=local};db.rows[77]=old
  val fresh=row(4).apply{field_localFlag=local};var forwarded:SnsInfo?=null
  e.call("J",scope,listOf(0,0,"",gd5.gj6()),result=null,action={forwarded=e.call("A5",db,listOf(77L,fresh)).forwarded!![1] as SnsInfo;null})
  verify(forwarded!==fresh&&forwarded!!.field_sourceType==6&&forwarded!!.field_localFlag==local,"ordinary per-row source loss supports verified local state $local")
  val zero=row(0).apply{field_localFlag=local};val copy=e.call("k5",db,listOf(zero)).forwarded!![0] as SnsInfo
  verify(copy!==zero&&copy.field_sourceType==6&&copy.field_localFlag==local,"existing cache protection supports normal state $local without changing it")
 }
 for(local in listOf(1,4,16,32,256,258,512,1024,4096,-1)){
  val db=f2();val old=row().apply{field_localFlag=local};db.rows[77]=old
  val rejected=RuntimeDiagnostics.count("sns_retain.local_state_rejected")
  clear(db)
  verify(old.field_sourceType==0&&db.d.patches==0,"hidden/pending/unknown local flag $local remains native")
  verify(RuntimeDiagnostics.count("sns_retain.local_state_rejected")==rejected+1,"excluded local state $local is observable without exposing its actual value")
  old.field_sourceType=2;val fresh=row(0).apply{field_localFlag=local}
  verify(e.call("A5",db,listOf(77L,fresh)).forwarded!![1]===fresh,"per-row unknown local flag $local not accepted")
 }
 val selfDb=f2();val own=row(owner="self").apply{setExtFlag()};selfDb.rows[77]=own;clear(selfDb)
 verify(own.field_sourceType==0&&selfDb.d.patches==0,"own post is excluded even with verified friend bit")
 val changing=f2();changing.rows[77]=row().apply{setExtFlag()};changing.d.changeLocalBeforePatch=true
 val preserved=RuntimeDiagnostics.count("sns_retain.preserved");clear(changing)
 verify(changing.rows[77]!!.field_sourceType==0&&changing.rows[77]!!.field_localFlag==256,"local state changed between validation and CAS is not overwritten")
 verify(RuntimeDiagnostics.count("sns_retain.preserved")==preserved,"rejected concurrent state transition is not successful preservation")
 val empty=f2();val count=RuntimeDiagnostics.count("sns_retain.snapshot_empty");clear(empty)
 verify(RuntimeDiagnostics.count("sns_retain.snapshot_empty")==count+1,"real empty metadata result is distinct from no accepted candidates")
}
private fun commentEvents(){
 val p=Prefs().apply{values["moments_anti_recall_enabled"]=true};val e=Engine();val logs=mutableListOf<String>()
 MomentsRetentionRuntime(e,Application(),p){s,t->logs+=s+":"+t?.message}.install(ClassLoader.getSystemClassLoader())
 w41.z1.account="self"
 val remote=com.tencent.mm.plugin.sns.model.f3();val handler=com.tencent.mm.sdk.platformtools.n3()
 fun action(id:Int=11,user:String="actor",post:Long=77,kind:Int=9)=gd5.tf6().apply{d=post;this.e=900;f=gd5.sf6().apply{h=kind;this.p=id;this.d=user;m=1_800_000_000}}
 fun cache(comments:List<mg6> = listOf(node(11,"actor"),node(12,"actor"),node(13,"other"),node(14,"self")),owner:String="friend")=f2().apply{rows[77]=row(2,owner,comments).apply{setExtFlag()}}
 fun incoming(comments:List<mg6> = listOf(node(12,"actor")),count:Int=4,listCount:Int=4,owner:String="friend")=row(2,owner,comments).apply{setExtFlag();field_attrBuf=parseObject(field_attrBuf).apply{CommentCount=count;CommentUserListCount=listCount}.toByteArray()}
 fun event(db:f2,fresh:SnsInfo,a:gd5.tf6=action(),detail:gd5.sf6=a.f,post:Long=a.d,after:()->Unit={}):Pair<Call,Call>{
  var write:Call?=null
  val outer=e.call("L",remote,listOf(a,detail,post,a.e,"private-client",handler),action={write=e.call("A5",db,listOf(77L,fresh));after();true})
  return outer to checkNotNull(write)
 }
 var db=cache();var fresh=incoming();val oldBytes=db.rows[77]!!.field_attrBuf.copyOf();val freshBytes=fresh.field_attrBuf.copyOf()
 var calls=event(db,fresh);var copy=calls.second.forwarded!![1] as SnsInfo;var merged=parseObject(copy.field_attrBuf)
 verify(calls.first.calls==1&&calls.second.calls==1,"exact remote action and nested native write proceed once")
 verify(merged.CommentUserList.map{it.m}==listOf(12,11),"exact event restores only unique post-local service-ID target, not unrelated or self missing nodes")
 verify(merged.CommentUserList[0].i==merged.CommentUserList[1].i,"two comments by same author in same second remain distinct by service ID")
 verify(merged.CommentCount==4&&merged.CommentUserListCount==4,"exact action tolerates stale native counts and preserves both unchanged")
 verify(merged.CommentUserList.last().h=="[已删除] comment","exact known deletion may label restored cached comment")
 verify(copy.attrSets==1&&copy.contentByteMd5.isNotBlank(),"merged attr uses native setter to maintain hash and explicitly dirty column")
 verify(copy.__hadSetattrBuf&&copy.field_content.contentEquals(fresh.field_content),"comment action does not rewrite native post content")
 p.values["moments_retain_comment_text"]="[lost]"
 val customCopy=event(db,fresh).second.forwarded!![1] as SnsInfo
 verify(parseObject(customCopy.field_attrBuf).CommentUserList.last().h=="[lost] comment","verified exact action honors custom deleted-comment notice")
 p.values["moments_retain_comment_text"]="[已删除]"
 verify(db.rows[77]!!.field_attrBuf.contentEquals(oldBytes)&&fresh.field_attrBuf.contentEquals(freshBytes),"cached and native incoming bytes remain detached and unmodified")
 db=cache();db.rows[77]!!.field_attrBuf=parseObject(db.rows[77]!!.field_attrBuf).apply{CommentCount=100;CommentUserListCount=20}.toByteArray()
 fresh=incoming(count=100,listCount=20);copy=event(db,fresh).second.forwarded!![1] as SnsInfo;merged=parseObject(copy.field_attrBuf)
 verify(merged.CommentUserList.map{it.m}==listOf(12,11),"precise deletion on a partial cached list restores exactly one node")
 verify(merged.CommentCount==100&&merged.CommentUserListCount==20,"partial-list exact restoration never collapses server total to rendered size")
 verify(e.call("A5",db,listOf(77L,fresh)).forwarded!![1]===fresh,"after event exits generic partial snapshot remains untouched")
 for(kind in listOf(0,2)){
  db=cache(listOf(node(11,"actor",kind=kind),node(12,"actor",kind=kind)));fresh=incoming(listOf(node(12,"actor",kind=kind)),2,2)
  copy=event(db,fresh).second.forwarded!![1] as SnsInfo
  verify(parseObject(copy.field_attrBuf).CommentUserList.map{it.m}==listOf(12,11),"exact CommentUserList node accepts verified kind $kind with service ID")
  val complete=incoming(emptyList(),0,0);copy=e.call("A5",db,listOf(77L,complete)).forwarded!![1] as SnsInfo
  verify(parseObject(copy.field_attrBuf).CommentUserList.size==2,"generic complete snapshot accepts CommentUserList kind $kind")
 }
 db=cache(listOf(node(-7,"actor")));fresh=incoming(emptyList(),1,1)
 copy=event(db,fresh,action(-7)).second.forwarded!![1] as SnsInfo
 verify(parseObject(copy.field_attrBuf).CommentUserList.single().m == -7,"nonzero native Int service ID preserves high-bit values without positive-only assumption")
 db=cache(listOf(node(11,"actor"),node(12,"actor")));fresh=incoming(listOf(node(12,"actor")),1,1)
 copy=e.call("A5",db,listOf(77L,fresh)).forwarded!![1] as SnsInfo
 verify(parseObject(copy.field_attrBuf).CommentUserList.map{it.m}==listOf(12,11),"generic full lists use real service IDs rather than colliding timestamps")
 for(mode in 0..8){
  db=cache();fresh=incoming();val a=action();var detail=a.f;var id=a.d
  when(mode){0->a.f.p=99;1->a.f.d="wrong-actor";2->a.f.h=2;3->id=88;4->a.d=88;5->detail=gd5.sf6().apply{h=9;this.p=11;d="actor"};6->a.f.p=0;7->a.f.d="";8->a.f.d="self"}
  val c=event(db,fresh,a,detail,id)
  if(mode==1)verify(c.first.calls==1&&c.second.calls==1&&parseObject((c.second.forwarded!![1] as SnsInfo).field_attrBuf).CommentUserList.map{it.m}==listOf(12,11),"nonself action user may differ from deleted comment author, matching native type-nine removal by unique post-local service ID")
  else verify(c.first.calls==1&&c.second.calls==1&&c.second.forwarded!![1]===fresh,"invalid/mismatched action $mode neither grants unrelated restoration nor replays native calls")
 }
 // Replay the decoded f3.L branch rather than pre-manufacturing only a matching-author snapshot.
 fun nativeDelete(a:gd5.tf6,db:f2):Pair<Call,Call>{
  var nested:Call?=null
  val outer=e.call("L",remote,listOf(a,a.f,a.d,a.e,"",handler),action={
   val before=checkNotNull(db.rows[a.d]);val native=row(before.field_sourceType,before.field_userName).apply{
    field_snsId=before.field_snsId;field_localFlag=before.field_localFlag;field_content=before.field_content.copyOf();field_attrBuf=before.field_attrBuf.copyOf()
   }
   val objectCopy=parseObject(native.field_attrBuf)
   val target=objectCopy.CommentUserList.firstOrNull{it.m==a.f.p}
   if(target!=null){if(target.d==a.f.d||target.d!="self")objectCopy.CommentUserList.remove(target)else target.s=1}
   native.setAttrBuf(objectCopy.toByteArray()) // Native L deliberately leaves both counts stale.
   nested=e.call("A5",db,listOf(a.d,native),action={args->db.rows[a.d]=args[1] as SnsInfo;true});true
  })
  return outer to checkNotNull(nested)
 }
 db=cache(listOf(node(11,"comment-author"),node(12,"remaining")))
 db.rows[77]!!.field_attrBuf=parseObject(db.rows[77]!!.field_attrBuf).apply{CommentCount=100;CommentUserListCount=20}.toByteArray()
 val nativeBefore=db.rows[77]!!.field_attrBuf.copyOf();val postOwnerAction=action(user="friend")
 val nativeCalls=nativeDelete(postOwnerAction,db);merged=parseObject(db.rows[77]!!.field_attrBuf)
 verify(nativeCalls.first.calls==1&&nativeCalls.second.calls==1,"decoded post-owner deletion action and storage write each execute once")
 verify(merged.CommentUserList.map{it.m}==listOf(12,11)&&merged.CommentUserList.last().d=="comment-author","post owner deleting another user's comment restores the proven nonself target despite different actor")
 verify(merged.CommentUserList.last().h=="[已删除] comment"&&merged.CommentCount==100&&merged.CommentUserListCount==20,"native differing-actor deletion marks only target and preserves stale paginated count semantics")
 verify(parseObject(nativeBefore).CommentUserList.first().h=="comment","native differing-actor test never changes original cached protocol bytes")
 db=cache(listOf(node(11,"first-author"),node(11,"second-author")));fresh=incoming(emptyList(),2,2)
 val oldCollision=db.rows[77]!!.field_attrBuf.copyOf();val collisionCalls=event(db,fresh,action(user="friend"))
 verify(collisionCalls.second.forwarded!![1]===fresh&&db.rows[77]!!.field_attrBuf.contentEquals(oldCollision),"same service ID under multiple old authors is ambiguous even when composite user/ID keys differ")
 db=cache(listOf(node(11,"old-author")));fresh=incoming(listOf(node(11,"new-author")),1,1)
 verify(event(db,fresh,action(user="friend")).second.forwarded!![1]===fresh,"fresh same service ID under another author is rejected rather than appending a second conflicting identity")
 db=cache(listOf(node(11,"self")));val ownNative=nativeDelete(action(user="friend"),db)
 merged=parseObject(db.rows[77]!!.field_attrBuf)
 verify(ownNative.second.forwarded!![1]===ownNative.second.getArgs()[1]&&merged.CommentUserList.single().s==1&&merged.CommentUserList.single().h=="comment","native owner-deleted own comment keeps native s flag without fabricating module deleted text")
 db=cache(listOf(node(11,"other")));val selfNative=nativeDelete(action(user="self"),db)
 verify(parseObject(db.rows[77]!!.field_attrBuf).CommentUserList.isEmpty()&&selfNative.first.calls==1&&selfNative.second.calls==1,"local-account deletion actor remains native even if target author differs")
 db=cache(listOf(node(11,"actor",text=com.luckycry.blackearstud.core.MomentsRetentionNoticeState.LABEL+" comment")));fresh=incoming(emptyList(),1,1)
 copy=event(db,fresh).second.forwarded!![1] as SnsInfo
 verify(parseObject(copy.field_attrBuf).CommentUserList.single().h=="[已删除] comment","later precise deletion replaces prior legacy prefix rather than stacking labels")
 val genericLegacy=incoming(emptyList(),0,0)
 copy=e.call("A5",db,listOf(77L,genericLegacy)).forwarded!![1] as SnsInfo
 verify(parseObject(copy.field_attrBuf).CommentUserList.single().h=="[已删除] comment","generic restored cached comment also strips old fixed prefix before applying only configured notice")
 for(kind in listOf(1,7,8,99)){
  db=cache(listOf(node(11,"actor",kind=kind)));fresh=incoming(emptyList(),1,1)
  verify(event(db,fresh).second.forwarded!![1]===fresh,"like/ad/unknown cached kind $kind not treated as ordinary deleted comment")
 }
 db=cache();db.rows.clear();fresh=incoming()
 verify(event(db,fresh).second.forwarded!![1]===fresh&&db.rows.isEmpty(),"precise event never recreates missing post or unreceived comment")
 db=cache();val noWrite=action();val previousLookups=db.lookups
 val noWriteCall=e.call("L",remote,listOf(noWrite,noWrite.f,77L,noWrite.e,"",handler),result=false)
 verify(noWriteCall.calls==1&&noWriteCall.value==false&&db.lookups==previousLookups,"native action with absent SnsComment/no nested write is not fabricated into a DB restoration")
 fresh=incoming(emptyList(),0,0)
 verify(event(db,fresh,action(kind=2)).second.forwarded!![1]===fresh,"invalid type-nine scope cannot fall through to generic merge even when counts look complete")
 for(bad in listOf(listOf(node(11,"actor"),node(11,"actor")),listOf(node(0,"actor")))){
  db=cache(bad);fresh=incoming(emptyList(),bad.size,bad.size)
  verify(event(db,fresh).second.forwarded!![1]===fresh,"duplicate or zero service IDs are rejected rather than guessed from timestamps")
 }
 db=cache(listOf(node(11,"self")));fresh=incoming(emptyList(),1,1)
 verify(event(db,fresh,action(user="self")).second.forwarded!![1]===fresh,"own deleted comment remains native even inside type-nine scope")
 db=cache(owner="self");fresh=incoming(owner="self")
 verify(event(db,fresh).second.forwarded!![1]===fresh,"own-post exclusion remains unchanged")
 for(mode in 0..3){
  db=cache();fresh=incoming();fresh.field_attrBuf=parseObject(fresh.field_attrBuf).apply{when(mode){0->NoChange=1;1->DeleteFlag=1;2->Username="wrong";3->Id=88}}.toByteArray()
  verify(event(db,fresh).second.forwarded!![1]===fresh,"precise event retains identity/deletion/NoChange guard $mode")
 }
 db=cache();fresh=incoming();p.values["moments_retain_comments"]=false
 verify(event(db,fresh).second.forwarded!![1]===fresh,"comment-specific switch off suppresses exact restoration")
 p.values["moments_retain_comments"]=true;p.values["moments_retain_comment_notice"]=false
 copy=event(db,fresh).second.forwarded!![1] as SnsInfo
 verify(parseObject(copy.field_attrBuf).CommentUserList.last().h=="comment","exact event notice off keeps native cached comment text")
 p.values["moments_retain_comment_notice"]=true
 val local=com.tencent.mm.plugin.sns.model.r2().apply{f=4;g=77}
 db=cache(listOf(node(11,"actor")));fresh=incoming(emptyList(),0,0);var write:Call?=null
 var localCall=e.call("onGYNetEnd",local,listOf(0,0,0,"",null,null),result=null,action={write=e.call("k5",db,listOf(fresh));null})
 verify(localCall.calls==1&&write!!.calls==1&&write!!.forwarded!![0]===fresh,"local op-four intentionally deleting other comment does not get generic restoration")
 verify(e.call("k5",db,listOf(fresh)).forwarded!![0]!==fresh,"local suppression is removed after callback")
 local.g=88;e.call("onGYNetEnd",local,listOf(0,0,0,"",null,null),result=null,action={write=e.call("k5",db,listOf(fresh));null})
 verify(write!!.forwarded!![0]!==fresh,"local delete scope suppresses only its exact SNS ID")
 local.g=77;local.f=6;e.call("onGYNetEnd",local,listOf(0,0,0,"",null,null),result=null,action={write=e.call("k5",db,listOf(fresh));null})
 verify(write!!.forwarded!![0]!==fresh,"unrelated native op does not acquire ordinary delete scope")
 local.f=4;val failure=IllegalStateException("private-comment-native");var nativeCount=0
 try{e.call("onGYNetEnd",local,listOf(0,0,0,"",null,null),result=null,action={nativeCount++;throw failure});error("missing exception")}catch(t:Throwable){verify(t===failure&&nativeCount==1,"local callback failure propagates native exception exactly once")}
 verify(e.call("k5",db,listOf(fresh)).forwarded!![0]!==fresh,"local scope finally cleans after native exception")
 db=cache();fresh=incoming();val outer=action();val inner=action(13,"other")
 var afterInner:Call?=null
 e.call("L",remote,listOf(outer,outer.f,77L,outer.e,"",handler),action={
  try{e.call("L",remote,listOf(inner,inner.f,77L,inner.e,"",handler),action={throw failure})}catch(t:Throwable){verify(t===failure,"nested remote exception identity preserved")}
  afterInner=e.call("A5",db,listOf(77L,fresh));true
 })
 verify(parseObject((afterInner!!.forwarded!![1] as SnsInfo).field_attrBuf).CommentUserList.map{it.m}==listOf(12,11),"nested failure restores outer precise actor/key scope")
 verify(e.call("A5",db,listOf(77L,fresh)).forwarded!![1]===fresh,"remote scope is absent after normal exit")
 nativeCount=0
 try{e.call("L",remote,listOf(outer,outer.f,77L,outer.e,"",handler),action={nativeCount++;throw failure});error("missing exception")}catch(t:Throwable){verify(t===failure&&nativeCount==1,"remote callback failure is neither swallowed nor replayed")}
 verify(e.call("A5",db,listOf(77L,fresh)).forwarded!![1]===fresh,"remote scope finally cleans after failure")
 var switched:Call?=null
 e.call("L",remote,listOf(outer,outer.f,77L,outer.e,"",handler),action={w41.z1.account="switched";switched=e.call("A5",db,listOf(77L,fresh));true})
 verify(switched!!.forwarded!![1]===fresh,"account switch invalidates captured precise comment event");w41.z1.account="self"
 verify(logs.none{it.contains("private-client")||it.contains("private-comment-native")||it.contains("actor")},"new diagnostics never record action users, client IDs or native exception text")
}
private fun renderNotices(){
 val label="[已删除]"
 val p=Prefs().apply{values["moments_anti_recall_enabled"]=true};val e=Engine()
 MomentsRetentionRuntime(e,Application(),p){_,_->}.install(ClassLoader.getSystemClassLoader());w41.z1.account="self"
 fun at(id:Long,source:Int=2,owner:String="friend",text:String="native body"):SnsInfo=row(source,owner).apply{
  field_snsId=id;setExtFlag();field_content=TimeLineObject().apply{ContentDesc=text}.toByteArray()
  field_attrBuf=parseObject(field_attrBuf).apply{Id=id}.toByteArray()
 }
 fun wrapper(info:SnsInfo,plain:String="native body",rich:CharSequence=plain)=com.tencent.mm.plugin.sns.ui.ou().apply{a=info;j=info.field_snsId;k=plain;this.e=rich}
 fun render(info:SnsInfo,out:com.tencent.mm.plugin.sns.ui.ou=wrapper(info)):Pair<Call,com.tencent.mm.plugin.sns.ui.ou>{
  val c=e.call("F0",null,listOf(info,parseObject(info.field_attrBuf),Application(),com.tencent.mm.plugin.sns.ui.bu(),false,com.tencent.mm.storage.e8(),"",emptyMap<String,Any>(),emptyMap<String,Any>(),emptyList<Any>()),result=out)
  return c to out
 }
 fun retain(id:Long,source:Int=2,text:String="native body",success:Boolean=true):Pair<SnsInfo,SnsInfo>{
  val old=at(id,source,text=text);val fresh=at(id,0,text="incoming native body");val db=f2().apply{rows[id]=old}
  val c=e.call("A5",db,listOf(id,fresh),result=success)
  return old to (c.forwarded!![1] as SnsInfo)
 }
 var info=at(700);var out=render(info).second
 verify(out.k=="native body"&&out.e.toString()=="native body","unretained native row never receives inferred deletion notice")
 val retained=retain(700);info=retained.second;val attr=info.field_attrBuf.copyOf();val body=info.field_content.copyOf()
 verify(body.contentEquals(retained.first.field_content),"post source loss keeps exact cached native content bytes without any persisted prefix")
 val tag=Any();val rich=android.text.SpannableStringBuilder().append("rich native body").apply{setSpan(tag,0,4,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)}
 var rendered=render(info,wrapper(info,"plain native body",rich));out=rendered.second
 verify(rendered.first.calls==1&&rendered.first.value===out,"classic renderer runs once and returns its original wrapper")
 verify(out.k=="$label\nplain native body"&&out.e.toString()=="$label\nrich native body","classic wrapper plain and rich fields receive fixed honest local-retention label")
 val spanned=out.e as android.text.Spanned
 verify(spanned.getSpanStart(tag)==label.length+1&&spanned.getSpanEnd(tag)==label.length+5,"native rich-text spans survive prefix with correct shifted bounds")
 verify(rich.toString()=="rich native body"&&rich.getSpanStart(tag)==0,"original native rich-text object is not changed")
 verify(info.field_content.contentEquals(body)&&info.field_attrBuf.contentEquals(attr),"render notice never edits SnsInfo body or likes/comments metadata")
 verify(!parseTimeline(body).ContentDesc.startsWith("[已删除]")&&!parseTimeline(body).ContentDesc.contains(label),"native body contains neither unsupported deleted claim nor local UI prefix")
 p.values["moments_retain_post_text"]="[保留]";out=render(info).second
 verify(out.k=="[保留]\nnative body"&&parseTimeline(info.field_content).ContentDesc=="native body","custom post notice displays only the requested text without fixed suffix or native body change")
 p.values["moments_retain_post_text"]="[已删除]"
 p.values["moments_retain_post_notice"]=false;out=render(info).second
 verify(out.k=="native body"&&out.e.toString()=="native body","post notice switch off affects render only and preserves native text")
 p.values["moments_retain_post_notice"]=true;p.values["moments_anti_recall_enabled"]=false
 verify(render(info).second.k=="native body","main switch off never annotates renderer");p.values["moments_anti_recall_enabled"]=true
 val empty=retain(701,text="").second;out=render(empty,wrapper(empty,"","")).second
 verify(out.k=="$label\n"&&out.e.toString()=="$label\n","photo-only native post with empty ContentDesc receives visible render-only notice")
 verify(parseTimeline(empty.field_content).ContentDesc=="","photo-only body is not changed to a fabricated caption")
 val failed=retain(702,success=false).second
 verify(render(failed).second.k=="native body","native false write result does not create process-local notice fact")
 val db=f2();val cas=at(703);db.rows[703]=cas;db.d.casFail=true
 val where=" where (sourceType & 2 != 0) AND snsId != 0"
 val before=RuntimeDiagnostics.count("sns_retain.post_notice_recorded")
 e.call("J",com.tencent.mm.plugin.sns.model.l3(),listOf(0,0,"",gd5.gj6()),result=null,action={e.call("D5",db,listOf(where),result=null,action={db.D5(where);null});null})
 verify(cas.field_sourceType==0&&render(cas).second.k=="native body","source CAS failure does not label a row that was not successfully retained")
 verify(RuntimeDiagnostics.count("sns_retain.post_notice_recorded")==before,"failed CAS is not counted as a persisted local-retention fact")
 db.d.casFail=false;cas.field_sourceType=2
 e.call("J",com.tencent.mm.plugin.sns.model.l3(),listOf(0,0,"",gd5.gj6()),result=null,action={e.call("D5",db,listOf(where),result=null,action={db.D5(where);null});null})
 verify(cas.field_sourceType==2&&render(cas).second.k.startsWith(label),"successful native source CAS records render-only notice")
 w41.z1.account="switched";verify(render(info).second.k=="native body","process-local notice is account isolated");w41.z1.account="self"
 verify(render(info).second.k.startsWith(label),"account isolation does not erase original account fact")
 val wrong=wrapper(info).apply{a=at(700)}
 verify(render(info,wrong).second.k=="native body","renderer wrapper must point at exact native info argument")
 val wrongId=wrapper(info).apply{j=999}
 verify(render(info,wrongId).second.k=="native body","renderer wrapper SNS ID mismatch is left untouched")
 val sourceBefore=info.field_sourceType;info.field_sourceType=34
 verify(render(info).second.k=="native body","advertisement never gains ordinary retention notice");info.field_sourceType=sourceBefore
 info.field_localFlag=256;verify(render(info).second.k=="native body","hidden/local-lifecycle state does not gain retention notice");info.field_localFlag=2
 fun observed(value:SnsInfo,source:Int,result:Long=value.field_snsId,obj:SnsObject=parseObject(value.field_attrBuf)):Call =
  e.call("o",null,listOf(value,obj,"self",source),result=result)
 observed(info,2,0)
 verify(render(info).second.k.startsWith(label),"native zero-result conversion cannot erase retention fact")
 observed(info,2,obj=parseObject(info.field_attrBuf).apply{DeleteFlag=1})
 verify(render(info).second.k.startsWith(label),"remote object delete flag is not treated as successful normal reappearance")
 val observedCall=observed(info,2)
 verify(observedCall.calls==1&&observedCall.value==700L&&render(info).second.k=="native body","verified native same-ID source reappearance clears stale local-only label")
 val multi=retain(704,6).second;observed(multi,2)
 verify(render(multi).second.k.startsWith(label),"native timeline reappearance does not erase still-retained profile source")
 observed(multi,4)
 verify(render(multi).second.k=="native body","all independently returned sources clear the process-local notice")
 val failure=IllegalStateException("native-render-failure");var count=0
 try{e.call("F0",null,listOf(empty,null,null,null,false,null,"",emptyMap<String,Any>(),emptyMap<String,Any>(),emptyList<Any>()),action={count++;throw failure});error("missing exception")}catch(t:Throwable){verify(t===failure&&count==1,"renderer exception propagates without replay")}
 // ImproveContentView lazy text is a transient return value, never persisted in p or SnsInfo.
 val model=cl4.p().apply{this.info=empty;text=""};val data=el4.b().apply{value=model};val view=yk4.o2().apply{value=data}
 fun lazy(target:cl4.p=model)=e.call("V0",target,emptyList(),result=target.text)
 verify(lazy().value=="","unscoped Improve lazy model text is always native")
 p.values["moments_retain_post_notice"]=false;e.call("t",view,emptyList(),result=null)
 verify(view.reads==0&&data.reads==0&&model.reads==0,"notice-off Improve hook never reads native bound model")
 p.values["moments_retain_post_notice"]=true;p.values["moments_anti_recall_enabled"]=false;e.call("t",view,emptyList(),result=null)
 verify(view.reads==0&&data.reads==0&&model.reads==0,"main-off Improve hook never reads native bound model");p.values["moments_anti_recall_enabled"]=true
 var lazyCall:Call?=null
 var bind=e.call("t",view,emptyList(),result=null,action={lazyCall=lazy();null})
 verify(bind.calls==1&&lazyCall!!.calls==1&&lazyCall!!.value=="$label\n","exact Improve bind scope can annotate photo-only empty lazy text")
 verify(model.text==""&&lazy().value==""&&parseTimeline(empty.field_content).ContentDesc=="","Improve rendering does not mutate lazy model, native content, or subsequent unscoped reads")
 val unrelated=cl4.p().apply{this.info=at(705);text="other"};val otherView=yk4.o2().apply{value=el4.b().apply{value=unrelated}}
 var outerAfter:Call?=null;var inner:Call?=null;var wrongModel:Call?=null
 e.call("t",view,emptyList(),result=null,action={
  wrongModel=lazy(unrelated)
  e.call("t",otherView,emptyList(),result=null,action={inner=lazy(model);null})
  outerAfter=lazy();null
 })
 verify(wrongModel!!.value=="other"&&inner!!.value=="","unrelated model or nested unrelated bind does not inherit outer notice scope")
 verify(outerAfter!!.value=="$label\n","nested unrelated bind restores outer exact model scope")
 view.value=el4.b().apply{value=unrelated};e.call("t",view,emptyList(),result=null,action={lazyCall=lazy(unrelated);null})
 verify(lazyCall!!.value=="other","recycled Improve view bound to unrelated post has no stale notice")
 view.value=data;p.values["moments_retain_post_notice"]=false;e.call("t",view,emptyList(),result=null,action={lazyCall=lazy();null})
 verify(lazyCall!!.value==""&&model.text=="","Improve notice off reuses unmodified native model text");p.values["moments_retain_post_notice"]=true
 count=0
 try{e.call("t",view,emptyList(),result=null,action={count++;throw failure});error("missing exception")}catch(t:Throwable){verify(t===failure&&count==1,"Improve bind exception propagates once")}
 verify(lazy().value=="","Improve render scope is cleared in finally after failure")
 e.call("t",view,emptyList(),result=null,action={
  try{e.call("t",otherView,emptyList(),result=null,action={throw failure})}catch(_:Throwable){}
  lazyCall=lazy();null
 })
 verify(lazyCall!!.value=="$label\n","nested failed Improve bind restores previous exact scope")
 e.call("t",view,emptyList(),result=null,action={w41.z1.account="switched";lazyCall=lazy();null})
 verify(lazyCall!!.value=="","account switch inside Improve bind invalidates notice scope");w41.z1.account="self"
 observed(empty,2);e.call("t",view,emptyList(),result=null,action={lazyCall=lazy();null})
 verify(lazyCall!!.value==""&&model.text=="","native reappearance removes Improve notice without changing lazy cache")
}
private fun uiRequests(){
 val p=Prefs().apply{values["moments_anti_recall_enabled"]=true};val e=Engine()
 MomentsRetentionRuntime(e,Application(),p){_,_->}.install(ClassLoader.getSystemClassLoader());w41.z1.account="self"
 val requests=MomentsRetentionUiRefresh.requests;requests.clear()
 val timeline=com.tencent.mm.plugin.sns.model.l3();val profile=com.tencent.mm.plugin.sns.model.r3()
 fun old(id:Long,comments:List<mg6> = emptyList())=row(2,comments=comments).apply{field_snsId=id;setExtFlag();field_attrBuf=parseObject(field_attrBuf).apply{Id=id}.toByteArray()}
 fun fresh(before:SnsInfo,source:Int=0,comments:List<mg6> = emptyList())=row(source,comments=comments).apply{field_snsId=before.field_snsId;setExtFlag();field_attrBuf=parseObject(field_attrBuf).apply{Id=before.field_snsId}.toByteArray()}
 fun write(db:f2,value:SnsInfo,result:Boolean=true,action:((List<Any?>)->Any?)?=null)=e.call("A5",db,listOf(value.field_snsId,value),result=result,action=action)
 var before=old(800);var db=f2().apply{rows[800]=before};var incoming=fresh(before)
 var c=write(db,incoming,false)
 verify(c.calls==1&&c.value==false&&requests.isEmpty(),"false native write cannot request a UI update")
 val failure=IllegalStateException("native-ui-write")
 try{e.call("A5",db,listOf(800L,incoming),error=failure);error("missing exception")}catch(t:Throwable){verify(t===failure&&requests.isEmpty(),"throwing native write cannot request UI update or be replayed")}
 c=write(db,incoming,action={verify(requests.isEmpty(),"direct source update request is never emitted before native write returns");true})
 verify(c.calls==1&&requests.map{it.id}==listOf(800L)&&requests.single().account=="self"&&requests.single().owner=="friend","successful source restoration requests only exact validated identity")
 requests.clear();write(db,incoming)
 verify(requests.isEmpty(),"repeating retained source with unchanged process-local flags does not publish endless updates")
 write(db,fresh(before,2))
 verify(requests.isEmpty(),"ordinary write with unchanged source and comments requests no UI update")
 before=old(801,listOf(node(11,"comment-author")));db=f2().apply{rows[801]=before};incoming=fresh(before,2)
 c=write(db,incoming,false)
 verify(c.calls==1&&requests.isEmpty(),"false generic comment merge write cannot request UI update")
 c=write(db,incoming)
 verify(c.calls==1&&requests.map{it.id}==listOf(801L),"successful comment-only merge requests model refresh despite no source-flag change")
 requests.clear();before=old(802);db=f2().apply{rows[802]=before};incoming=fresh(before)
 e.call("J",timeline,listOf(0,0,"",gd5.gj6()),result=null,action={
  write(db,incoming)
  verify(requests.isEmpty(),"source restoration defers UI publication until normal native refresh scope completion")
  null
 })
 verify(requests.map{it.id}==listOf(802L),"normal refresh completion flushes retained source update once")
 requests.clear();before=old(803);db=f2().apply{rows[803]=before};incoming=fresh(before)
 try{e.call("J",timeline,listOf(0,0,"",gd5.gj6()),result=null,action={write(db,incoming);throw failure});error("missing exception")}catch(t:Throwable){verify(t===failure&&requests.isEmpty(),"failed outer refresh never flushes already queued local view updates")}
 e.call("J",timeline,listOf(0,0,"",gd5.gj6()),result=null)
 verify(requests.isEmpty(),"next empty refresh cannot leak previous failed refresh requests")
 before=old(804);db=f2().apply{rows[804]=before};incoming=fresh(before)
 e.call("J",timeline,listOf(0,0,"",gd5.gj6()),result=null,action={write(db,incoming);null})
 verify(requests.map{it.id}==listOf(804L),"new independent successful scope still publishes after prior exceptional scope")
 requests.clear();val a=gd5.tf6().apply{d=805;this.e=9;f=gd5.sf6().apply{h=9;this.p=11;this.d="friend"}}
 before=old(805,listOf(node(11,"comment-author")));db=f2().apply{rows[805]=before};incoming=fresh(before,2).apply{field_attrBuf=parseObject(field_attrBuf).apply{CommentCount=1;CommentUserListCount=1}.toByteArray()}
 val remote=com.tencent.mm.plugin.sns.model.f3();val handler=com.tencent.mm.sdk.platformtools.n3()
 e.call("L",remote,listOf(a,a.f,805L,a.e,"",handler),action={
  val inner=write(db,incoming)
  verify(inner.calls==1&&requests.isEmpty(),"precise comment event defers successful write UI request until native L returns")
  true
 })
 verify(requests.map{it.id}==listOf(805L),"normal precise comment action flushes one validated post request")
 requests.clear();a.d=806;before=old(806,listOf(node(11,"comment-author")));db=f2().apply{rows[806]=before};incoming=fresh(before,2).apply{field_attrBuf=parseObject(field_attrBuf).apply{CommentCount=1;CommentUserListCount=1}.toByteArray()}
 try{e.call("L",remote,listOf(a,a.f,806L,a.e,"",handler),action={write(db,incoming);throw failure});error("missing exception")}catch(t:Throwable){verify(t===failure&&requests.isEmpty(),"exception after native comment write does not flush L update batch")}
 e.call("L",remote,listOf(a,a.f,806L,a.e,"",handler),result=false)
 verify(requests.isEmpty(),"later precise event without native write cannot flush stale prior comment request")
 // Native source clear/reappearance is an actual notice-state transition and also needs an immediate fresh bind.
 requests.clear();val seen=old(802);val obj=parseObject(seen.field_attrBuf)
 val observed=e.call("o",null,listOf(seen,obj,"self",2),result=802L,action={verify(requests.isEmpty(),"notice-clear request follows native conversion, never precedes it");802L})
 verify(observed.calls==1&&requests.map{it.id}==listOf(802L),"verified native reappearance clears stale notice and requests UI update")
 requests.clear();e.call("o",null,listOf(seen,obj,"self",2),result=802L)
 verify(requests.isEmpty(),"same-source reappearance with no remaining notice transition requests no repeat update")
 before=old(807);db=f2().apply{rows[807]=before};incoming=fresh(before)
 e.call("J",timeline,listOf(0,0,"",gd5.gj6()),result=null,action={
  write(db,incoming)
  val nestedOld=old(808).apply{field_sourceType=4};val nestedDb=f2().apply{rows[808]=nestedOld};val nestedFresh=fresh(nestedOld)
  e.call("onGYNetEnd",profile,listOf(0,0,0,"",null,null),result=null,action={write(nestedDb,nestedFresh);null})
  verify(requests.isEmpty(),"nested normal scopes merge identity updates into outer batch rather than publishing early")
  null
 })
 verify(requests.map{it.id}.toSet()==setOf(807L,808L)&&requests.size==2,"outer normal completion publishes each nested successful identity exactly once")
 requests.clear();before=old(809);db=f2().apply{rows[809]=before};incoming=fresh(before)
 e.call("J",timeline,listOf(0,0,"",gd5.gj6()),result=null,action={write(db,incoming);w41.z1.account="switched";null})
 verify(requests.isEmpty(),"account switch before flush drops queued old-account identities");w41.z1.account="self"
 p.values["moments_anti_recall_enabled"]=false;write(db,incoming)
 verify(requests.isEmpty(),"main switch off cannot request a fresh native model")
 // This is only Runtime->request integration. The actual Handler queue/model-force-diff implementation is tested separately.
}
private fun legacyCommentDisplay(){
 val legacy=com.luckycry.blackearstud.core.MomentsRetentionNoticeState.LABEL
 val p=Prefs();val e=Engine();val logs=mutableListOf<String>()
 MomentsRetentionRuntime(e,Application(),p){s,t->logs+=s+":"+t?.message}.install(ClassLoader.getSystemClassLoader());w41.z1.account="self"
 val callback=object:com.tencent.mm.plugin.sns.ui.r1{}
 val info=row(2,comments=listOf(node(11,"other",legacy+" old body"))).apply{setExtFlag()}
 val original=node(11,"other",legacy+" old body").apply{untouched="all-other-comment-fields";r=55}
 val originalBytes=original.toByteArray();val body=info.field_content.copyOf();val attr=info.field_attrBuf.copyOf()
 fun formatted(value:mg6=original,record:SnsInfo?=info,owner:String?=record?.field_userName,type:Int=record?.field_type?:1,action:((List<Any?>)->Any?)?=null):Call=
  e.call("f",null,listOf(Application(),value,callback,type,owner,1,false,false,record),result="native formatted",action=action)
 var c=formatted()
 verify(c.calls==1&&c.forwarded!![1]===original,"default-off legacy migration invokes native formatter once with original node")
 p.values["moments_anti_recall_enabled"]=true;p.values["moments_retain_comment_text"]="[精简]"
 val tag=Any();var seen:mg6?=null
 c=formatted(action={args->
  seen=args[1] as mg6
  android.text.SpannableStringBuilder().append("name: ").append(seen!!.h).apply{setSpan(tag,0,4,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)}
 })
 val copy=c.forwarded!![1] as mg6
 verify(c.calls==1&&copy!==original&&seen===copy,"legacy prefix migration forwards one detached protocol clone to original formatter exactly once")
 verify(copy.h=="[精简] old body"&&!copy.h.contains(legacy),"legacy marker is replaced immediately by only configured comment notice")
 verify(copy.m==original.m&&copy.i==original.i&&copy.g==original.g&&copy.d==original.d&&copy.r==55L&&copy.untouched=="all-other-comment-fields","migration changes only cloned h, preserving comment identity, time and other protocol fields")
 verify(original.toByteArray().contentEquals(originalBytes)&&info.field_content.contentEquals(body)&&info.field_attrBuf.contentEquals(attr),"display migration never mutates original node bytes, native post body or cached attr database bytes")
 verify(c.value.toString()=="name: [精简] old body"&&(c.value as android.text.Spanned).getSpanStart(tag)==0&&(c.value as android.text.Spanned).getSpanEnd(tag)==4,"native formatter result and author styling spans are returned unchanged")
 verify(c.forwarded!![0] is Application&&c.forwarded!![2]===callback&&c.forwarded!![3]==1&&c.forwarded!![4]=="friend"&&c.forwarded!![5]==1&&c.forwarded!![6]==false&&c.forwarded!![7]==false&&c.forwarded!![8]===info,"migration leaves all eight other native formatter arguments intact")
 for(kind in listOf(0,2)){
  val node=node(19,"other",legacy+" body",kind)
  c=formatted(node)
  verify(c.calls==1&&(c.forwarded!![1] as mg6).h=="[精简] body"&&node.h==legacy+" body","legacy CommentUserList-compatible kind $kind migrates without in-place mutation")
 }
 for(source in listOf(2,4,8,128)){
  val record=row(source).apply{setExtFlag()};c=formatted(record=record)
  verify(c.calls==1&&(c.forwarded!![1] as mg6).h=="[精简] old body","supported visible source $source can simplify old display prefix")
 }
 val already=node(11,"other","[精简] old body")
 c=formatted(already)
 verify(c.calls==1&&c.forwarded!![1]===already,"new custom-only comment without legacy prefix is not modified or re-cloned")
 for(text in listOf("normal body",legacy,"text "+legacy+" old body",legacy+"body")){
  val node=node(11,"other",text);c=formatted(node)
  verify(c.calls==1&&c.forwarded!![1]===node,"only exact leading legacy prefix plus separator is a display migration target")
 }
 val repeated=node(11,"other",legacy+" [精简] body");c=formatted(repeated)
 verify((c.forwarded!![1] as mg6).h=="[精简] body","removing a legacy prefix does not duplicate an already configured custom marker")
 p.values["moments_retain_comment_notice"]=false;c=formatted()
 verify(c.calls==1&&c.forwarded!![1]===original,"comment notice off leaves original legacy node and formatter behavior native")
 p.values["moments_retain_comment_notice"]=true;p.values["moments_retain_comments"]=false;c=formatted()
 verify(c.calls==1&&c.forwarded!![1]===original,"comment retention switch off leaves legacy comment display native")
 p.values["moments_retain_comments"]=true;p.values["moments_anti_recall_enabled"]=false;c=formatted()
 verify(c.calls==1&&c.forwarded!![1]===original,"main protection off leaves legacy display native")
 p.values["moments_anti_recall_enabled"]=true;p.fail=true;c=formatted()
 verify(c.calls==1&&c.forwarded!![1]===original,"preference read failure fails open to original formatter and original node");p.fail=false
 w41.z1.account="";c=formatted()
 verify(c.calls==1&&c.forwarded!![1]===original,"unknown account cannot migrate legacy comment display");w41.z1.account="self"
 for(record in listOf<SnsInfo?>(null,row(2,"self"),row(34),row(0),row(1),row(2).apply{field_localFlag=256},row(2).apply{field_snsId=0},row(2).apply{field_userName=""})){
  c=formatted(record=record)
  verify(c.calls==1&&c.forwarded!![1]===original,"missing/self/ad/nonvisible/hidden/zero-ID/unknown-owner record is left native")
 }
 c=formatted(owner="wrong-owner")
 verify(c.calls==1&&c.forwarded!![1]===original,"formatter owner argument must match validated SnsInfo owner")
 c=formatted(type=99)
 verify(c.calls==1&&c.forwarded!![1]===original,"formatter type argument must match validated SnsInfo type")
 for(value in listOf(node(11,"self",legacy+" body"),node(0,"other",legacy+" body"),node(11,"",legacy+" body"),node(11,"other",legacy+" body",1),node(11,"other",legacy+" body",7),node(11,"other",legacy+" body",8),node(11,"other",legacy+" body",99))){
  c=formatted(value)
  verify(c.calls==1&&c.forwarded!![1]===value,"own/zero-ID/unknown-author/like/ad/unknown-kind comment cannot acquire display migration")
 }
 val negative=node(-7,"other",legacy+" body");c=formatted(negative)
 verify(c.calls==1&&(c.forwarded!![1] as mg6).m == -7&&(c.forwarded!![1] as mg6).h=="[精简] body","valid nonzero high-bit comment ID is preserved during prefix-only migration")
 p.values["moments_retain_comment_text"]="[新文字]";c=formatted()
 verify((c.forwarded!![1] as mg6).h=="[新文字] old body","editing the custom notice immediately affects legacy-prefix display without database rewrite")
 val failure=IllegalStateException("private-native-formatter");var nativeCalls=0
 try{formatted(action={nativeCalls++;throw failure});error("missing exception")}catch(t:Throwable){verify(t===failure&&nativeCalls==1,"native formatter exception identity propagates once without retry after clone")}
 verify(logs.none{it.contains("old body")||it.contains("private-native-formatter")||it.contains("other")},"migration diagnostics never expose comment content or native exception text")
}
private fun ads(){
 val p=Prefs();val e=Engine();val runtime=MomentsAdsRuntime(e,Application(),p){_,_->}
 runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader())
 verify(e.hooks.size==3,"three exact independent ad-only hooks")
 val ads=LinkedList<Any>().apply{add(Any());add(Any())};val normal=mutableListOf(Any(),Any());val identities=normal.toList()
 var c=e.call("e",null,listOf(ads),result=ads);verify(c.calls==1&&c.value===ads,"disabled parse identity")
 p.values["moments_remove_ads_enabled"]=true
 c=e.call("e",null,listOf(ads),result=ads);verify(c.calls==0&&c.value is LinkedList<*>&&(c.value as List<*>).isEmpty(),"skip ad parser with correct concrete empty result")
 verify(ads.size==2,"original ad list not cleared")
 c=e.call("i",null,listOf(ads,normal,true,3),result=null);verify(c.calls==0&&c.value==null,"skip exact ad insertion void, mirrors native forbid branch")
 verify(normal.size==2&&normal[0]===identities[0]&&normal[1]===identities[1],"normal post identity/order unchanged")
 c=e.call("j",bc4.g(),emptyList(),result=ads);verify(c.calls==0&&c.value is ArrayList<*>&&(c.value as List<*>).isEmpty(),"cached ad-only top records hidden safely")
 p.values["moments_remove_ads_enabled"]=false
 for(name in listOf("e","i","j")){
  c=e.call(name,null,if(name=="i")listOf(ads,normal,false,2)else if(name=="e")listOf(ads)else emptyList(),result=ads)
  verify(c.calls==1&&c.value===ads,"disabled $name original once/return")
  val failure=IllegalStateException("native");try{e.call(name,null,emptyList(),error=failure);error("missing throw")}catch(t:Throwable){verify(t===failure,"original $name failure same instance")}
 }
 p.fail=true;c=e.call("e",null,listOf(ads),result=ads);verify(c.calls==1&&c.value===ads,"failing prefs native pass")
 for(failed in listOf("e","i","j")){
  val partial=Engine().apply{failName=failed};MomentsAdsRuntime(partial,Application(),p){_,_->}.install(ClassLoader.getSystemClassLoader());verify(partial.hooks.size==2,"independent install $failed")
 }
 verify(e.hooks.keys.none{it.name=="<init>"||it.name=="getView"},"no constructor suppression or adapter index changes")
 println("PASS $checks real MomentsAdsRuntime JVM assertions (ad-specific native substitutes; not device)")
}
fun main(args:Array<String>){if(args.firstOrNull()=="ads") ads() else retention()}
''')
  ui_stub=put('MomentsRetentionUiRefresh.kt',r'''package com.luckycry.blackearstud.xposed
internal class MomentsRetentionUiRefresh(loader:ClassLoader,enabled:()->Boolean,account:()->String?,hit:(String)->Unit,report:(String,Throwable?)->Unit){
 data class Request(val account:String,val id:Long,val owner:String)
 companion object {val requests=mutableListOf<Request>()}
 fun request(account:String,id:Long,owner:String){requests+=Request(account,id,owner)}
}
''')
  runtime=':'.join([str(classes),std,ann])
  subprocess.run(command+['-classpath',runtime,'-d',str(classes)]+list(map(str,actual))+[str(test),str(ui_stub)],check=True)
  subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.MomentsRuntimeTestKt','ads' if a.only_ads else 'retention'],check=True)
  if bool(a.api_jar)!=bool(a.android_jar):p.error('supply both --api-jar and --android-jar')
  if a.api_jar:
   real=work/'real';real.mkdir();subprocess.run(command+['-classpath',':'.join([str(a.api_jar),str(a.android_jar),std,ann]),'-d',str(real)]+list(map(str,actual+[ui_actual])),check=True)
   print('PASS actual API102/SDK Kotlin compilation')
 print('BOUNDARY: exact native refresh source filters plus cached writes only; no hard-delete suppression, arbitrary SQL hook, uncached recovery or server-state claim. Ads remain unchanged.')
if __name__=='__main__':main()
