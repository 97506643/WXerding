#!/usr/bin/env python3
"""Compile REAL XML policy/runtime against generated JVM Android/host substitutes.
No APK, Android, JNI, network, WeChat account or financial API is executed.
Fake native sender records calls only; this is NOT device/media/playback/delivery validation.
"""
from pathlib import Path
import argparse, subprocess, tempfile, os
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
work=Path(tempfile.mkdtemp(prefix='blackearstud-xml-runtime-'));src=work/'src';classes=work/'classes';classes.mkdir()
def put(name,text):
 q=src/name;q.parent.mkdir(parents=True,exist_ok=True);q.write_text(text);return q
def artifact(group,name,version):
 q=list((a.cache/group/name/version).glob(f'*/{name}-{version}.jar'))
 if len(q)!=1:raise RuntimeError(f'Expected one cached {name} {version}')
 return str(q[0])
stubs={
'android/app/Application.java':'package android.app;public class Application {}',
'android/os/Looper.java':'''package android.os;public final class Looper {private static final Looper MAIN=new Looper();public static boolean onMain;public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return onMain?MAIN:null;}}''',
'android/os/Handler.java':'''package android.os;import java.util.*;public final class Handler {public static boolean accept=true;private static final ArrayDeque<Runnable> Q=new ArrayDeque<>();public Handler(Looper l){}public boolean post(Runnable r){if(!accept)return false;Q.add(r);return true;}public static int pending(){return Q.size();}public static void reset(){Q.clear();accept=true;Looper.onMain=false;}public static void drain(){boolean old=Looper.onMain;Looper.onMain=true;try{while(!Q.isEmpty())Q.remove().run();}finally{Looper.onMain=old;}}}''',
'android/util/Pair.java':'package android.util;public class Pair<F,S>{public final F first;public final S second;public Pair(F f,S s){first=f;second=s;}}',
'fake/Env.java':'''package fake;public final class Env {public static String account,mode,canonical;public static int parses,clones,sends,metadata;public static boolean afterParseAccount,afterCloneAccount,afterMetadataAccount,nativeOnMain;public static oz0.r parsed,sent;public static String talker,appId,source;public static void reset(){account="account-a";mode="normal";canonical="";parses=clones=sends=metadata=0;afterParseAccount=afterCloneAccount=afterMetadataAccount=nativeOnMain=false;parsed=sent=null;talker=appId=source="";}}''',
'com/tencent/mm/plugin/msg/MsgIdTalker.java':'''package com.tencent.mm.plugin.msg;public class MsgIdTalker {public final long id;public final String talker;public MsgIdTalker(long id,String talker){this.id=id;this.talker=talker;fake.Env.metadata++;if(fake.Env.afterMetadataAccount)fake.Env.account="account-b";if(fake.Env.mode.equals("metadataThrow"))throw new IllegalStateException("private-metadata-error");}}''',
'oz0/r.java':'''package oz0;import javax.xml.parsers.*;import org.w3c.dom.*;import org.xml.sax.InputSource;import java.io.StringReader;
public class r {public int i;public String k="",l="",W="",X="",d="",I="",q="";public long m;
 private static String text(Element app,String name){NodeList n=app.getElementsByTagName(name);return n.getLength()==0?"":n.item(0).getTextContent();}
 public static r v(String xml){fake.Env.parses++;fake.Env.canonical=xml;if(fake.Env.mode.equals("parseThrow"))throw new IllegalStateException("private-parse-error");if(fake.Env.mode.equals("parseNull"))return null;
 try {DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);Element app=(Element)f.newDocumentBuilder().parse(new InputSource(new StringReader(xml))).getElementsByTagName("appmsg").item(0);r value=new r();value.i=Integer.parseInt(text(app,"type"));value.k=text(app,"url");value.l=text(app,"lowurl");value.W=text(app,"dataurl");value.X=text(app,"lowdataurl");value.d=app.getAttribute("appid");value.I=text(app,"sourceusername");fake.Env.parsed=value;if(fake.Env.afterParseAccount)fake.Env.account="account-b";return value;}catch(Exception e){throw new IllegalStateException("fake canonical parse failed",e);}}
 public static r i(r source){fake.Env.clones++;String mode=fake.Env.mode;if(mode.equals("cloneThrow"))throw new IllegalStateException("private-clone-error");if(mode.equals("cloneNull"))return null;if(mode.equals("sameClone"))return source;
 r copy=new r();copy.i=source.i;copy.k=source.k;copy.l=source.l;copy.W=source.W;copy.X=source.X;copy.d=source.d;copy.I=source.I;copy.q=source.q;copy.m=source.m;
 switch(mode){case "wrongType":copy.i=49;break;case "wrongUrl":copy.k="https://other.example/page";break;case "wrongLow":copy.l="https://other.example/low";break;case "wrongData":copy.W="https://other.example/data";break;case "wrongLowData":copy.X="https://other.example/data-low";break;case "wrongApp":copy.d="different_app";break;case "attach":copy.q="attachment-id";break;case "length":copy.m=1L;break;case "negativeLength":copy.m=-1L;break;case "nullRequiredUrl":copy.k=null;break;case "nullOptional":copy.l=null;copy.X=null;break;}
 if(fake.Env.afterCloneAccount)fake.Env.account="account-b";return copy;}}
''',
'com/tencent/mm/pluginsdk/model/app/k0.java':'''package com.tencent.mm.pluginsdk.model.app;public class k0 {
 public static android.util.Pair Q(oz0.r model,String appId,String source,String talker,String attachmentPath,byte[] thumb,String clientId,String scene,String extra,com.tencent.mm.plugin.msg.MsgIdTalker metadata,boolean flag,String trailing){
 fake.Env.sends++;fake.Env.nativeOnMain=android.os.Looper.onMain;fake.Env.sent=model;fake.Env.appId=appId;fake.Env.source=source;fake.Env.talker=talker;
 if(!fake.Env.nativeOnMain||model==fake.Env.parsed||!attachmentPath.equals("")||thumb!=null||!scene.equals("")||!extra.equals("")||flag||!trailing.equals("")||!clientId.startsWith("BlackEarStud_xml_")||metadata.id!=0L||!metadata.talker.equals(talker))throw new AssertionError("unexpected N arguments or threading");
 if(fake.Env.mode.equals("sendThrow"))throw new IllegalStateException("private-send-error");if(fake.Env.mode.equals("sendNull"))return null;if(fake.Env.mode.equals("sendOtherPair"))return new android.util.Pair(-999,"not-acceptance");return new android.util.Pair(0,null);}
}'''
}
java=[put(n,t) for n,t in stubs.items()]
subprocess.run(['javac','-d',str(classes)]+list(map(str,java)),check=True)
substitute=put('XmlSubstitutes.kt','''package com.luckycry.blackearstud.payment
internal class PaymentServices80(loader:ClassLoader){fun account():String=fake.Env.account}
internal class PaymentMediaReply80 {enum class Outcome{ACCEPTED,SUBMITTED_UNKNOWN,NOT_SUBMITTED}}
''')
compiler=artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=artifact('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');coroutines=artifact('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=artifact('org.jetbrains','annotations','13.0');reflect=artifact('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
cp=os.pathsep.join([str(classes),stdlib,annotations]);payment=root/'app/src/main/java/com/luckycry/blackearstud/payment'
actual=[payment/'PaymentXmlReply80.kt',payment/'PaymentXmlCardPolicy.kt']
subprocess.run(['java','-cp',os.pathsep.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',str(classes)]+list(map(str,actual))+[str(substitute),str(root/'tests/payment-xml-runtime.test.kt')],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_xml_runtime_testKt'],check=True)
print('Actual XML policy/runtime compiled; Android/host/native sender are JVM substitutes, NOT device/music/network/delivery verification. Fixtures:',work)
