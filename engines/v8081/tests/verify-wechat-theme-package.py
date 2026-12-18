#!/usr/bin/env python3
"""Compile actual theme package/archive/snapshot against SDK37, then execute JVM tests.

Graphics are Java2D/ImageIO substitutes (headless JDK), NOT Android rendering.
NinePatch validates chunk STRUCTURE ONLY: no Android native nine-patch pass claimed.
org.json is a thin Gson 2.11 adapter, NOT Android JSONObject semantics validation.
Offline cached Kotlin 2.4.20; no Gradle/network/device/WeChat/private-data access.
The supplied real ZIP is opened read-only; all generated fixtures live in a temp dir.
"""
from pathlib import Path
import argparse
import hashlib
import subprocess
import tempfile
import zipfile
import warnings

DEFAULT_CACHE = Path('/root/workspace/blackearstud-build-env/gradle-user/caches/modules-2/files-2.1')
DEFAULT_SDK = Path('/root/workspace/blackearstud-build-env/sdk/platforms/android-37.0/android.jar')
DEFAULT_THEME = Path('/root/.dsh/attachments/v1/files/13/133a5369b5c93948eb4029f567ff13827365ba47dd4aac77447399596fb4de76/柔风12.19_102810.zip')
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', type=Path, default=DEFAULT_CACHE)
p.add_argument('--android-jar', type=Path, default=DEFAULT_SDK)
p.add_argument('--theme-zip', type=Path, default=DEFAULT_THEME)
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
base = root/'app/src/main/java/com/luckycry/blackearstud'
actual = [base/'xposed/WechatThemePackage.kt', base/'xposed/WechatThemeSnapshot.kt', base/'core/WechatThemeArchive.kt']


def jar(group, name, version):
    files = list((a.cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
    if len(files) != 1:
        raise RuntimeError(f'Expected one cached artifact: {group}:{name}:{version}: {files}')
    return str(files[0])


std = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
ann = jar('org.jetbrains', 'annotations', '13.0')
gson = jar('com.google.code.gson', 'gson', '2.11.0')
compiler = ['java', '-cp', ':'.join([jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), std, ann,
            jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
            jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')]),
            'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21']
stubs = {
'android/graphics/Bitmap.java': r'''package android.graphics;
import java.awt.image.BufferedImage;import java.awt.Graphics2D;
public class Bitmap {
 public enum Config {ARGB_8888}
 public final BufferedImage image;
 public Bitmap(BufferedImage i){image=i;}
 public int getWidth(){return image.getWidth();} public int getHeight(){return image.getHeight();}
 public int getPixel(int x,int y){return image.getRGB(x,y);}
 public Bitmap copy(Config c,boolean mutable){BufferedImage b=new BufferedImage(getWidth(),getHeight(),BufferedImage.TYPE_INT_ARGB);Graphics2D g=b.createGraphics();g.drawImage(image,0,0,null);g.dispose();return new Bitmap(b);}
 public static Bitmap createBitmap(Bitmap s,int x,int y,int w,int h){BufferedImage b=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);b.setRGB(0,0,w,h,s.image.getRGB(x,y,w,h,null,0,w),0,w);return new Bitmap(b);}
}''',
'android/graphics/BitmapFactory.java': r'''package android.graphics;
import java.io.*;import java.awt.image.BufferedImage;import javax.imageio.*;import javax.imageio.stream.ImageInputStream;import java.util.Iterator;
public class BitmapFactory {
 public static int boundsReads,decoded;public static int lastSample;
 public static class Options {public boolean inJustDecodeBounds,inScaled;public int outWidth=-1,outHeight=-1,inSampleSize=1;public Bitmap.Config inPreferredConfig;}
 public static Bitmap decodeByteArray(byte[] b,int off,int len,Options o){
  try(ImageInputStream in=ImageIO.createImageInputStream(new ByteArrayInputStream(b,off,len))){
   Iterator<ImageReader> it=ImageIO.getImageReaders(in);if(!it.hasNext())return null;ImageReader r=it.next();
   try {r.setInput(in,true,true);o.outWidth=r.getWidth(0);o.outHeight=r.getHeight(0);
    if(o.inJustDecodeBounds){boundsReads++;return null;}
    ImageReadParam p=r.getDefaultReadParam();lastSample=Math.max(1,o.inSampleSize);p.setSourceSubsampling(lastSample,lastSample,0,0);
    BufferedImage image=r.read(0,p);decoded++;return image==null?null:new Bitmap(image);
   }finally{r.dispose();}
  }catch(IOException|RuntimeException ex){o.outWidth=-1;o.outHeight=-1;return null;}
 }
}''',
'android/graphics/Canvas.java': r'''package android.graphics;
import java.awt.Graphics2D;
public class Canvas {private final Bitmap b;public Canvas(Bitmap b){this.b=b;}public void drawColor(int c){Graphics2D g=b.image.createGraphics();g.setColor(new java.awt.Color(c,true));g.fillRect(0,0,b.getWidth(),b.getHeight());g.dispose();}}''',
'android/graphics/Color.java': r'''package android.graphics;
public class Color {public static final int BLACK=0xff000000;public static int alpha(int c){return c>>>24;}public static int parseColor(String s){if(!s.matches("#[a-fA-F0-9]{6}([a-fA-F0-9]{2})?"))throw new IllegalArgumentException();long c=Long.parseLong(s.substring(1),16);return(int)(s.length()==7?c|0xff000000L:c);}}''',
'android/graphics/NinePatch.java': r'''package android.graphics;
import java.nio.*;
/** Structural test double, NEVER calls Android native code. */
public class NinePatch {public static boolean reject;public static boolean isNinePatchChunk(byte[] c){
 if(reject||c==null||c.length!=84||c[0]!=1||c[1]!=2||c[2]!=2||c[3]!=9)return false;
 ByteBuffer b=ByteBuffer.wrap(c).order(ByteOrder.nativeOrder());
 if(b.getInt(4)!=0||b.getInt(8)!=0||b.getInt(28)!=0)return false;
 for(int n=12;n<28;n+=4)if(b.getInt(n)<0)return false;
 if(b.getInt(32)<0||b.getInt(32)>=b.getInt(36)||b.getInt(40)<0||b.getInt(40)>=b.getInt(44))return false;
 for(int n=48;n<84;n+=4)if(b.getInt(n)!=1)return false;return true;
}}''',
'org/json/JSONObject.java': r'''package org.json;
import com.google.gson.*;
/** Minimal Gson adapter, not the Android JSON implementation. */
public class JSONObject {
 final JsonObject obj;public JSONObject(String s){obj=JsonParser.parseString(s).getAsJsonObject();}JSONObject(JsonObject o){obj=o;}
 public boolean has(String k){return obj.has(k);}private JsonElement require(String k){JsonElement e=obj.get(k);if(e==null||e.isJsonNull())throw new IllegalArgumentException("Missing field");return e;}
 public Object get(String k){JsonElement e=require(k);if(e.isJsonObject())return new JSONObject(e.getAsJsonObject());if(e.isJsonArray())return new JSONArray(e.getAsJsonArray());JsonPrimitive v=e.getAsJsonPrimitive();return v.isBoolean()?v.getAsBoolean():v.isString()?v.getAsString():v.getAsNumber();}
 public boolean getBoolean(String k){return require(k).getAsBoolean();}public String getString(String k){return require(k).getAsString();}
 public JSONArray getJSONArray(String k){return new JSONArray(require(k).getAsJsonArray());}
 public String optString(String k,String d){return has(k)&&!obj.get(k).isJsonNull()?obj.get(k).getAsString():d;}
 public int optInt(String k,int d){try{return require(k).getAsInt();}catch(RuntimeException e){return d;}}
}''',
'org/json/JSONArray.java': r'''package org.json;
import com.google.gson.*;
public class JSONArray {final JsonArray array;JSONArray(JsonArray a){array=a;}public int length(){return array.size();}public JSONObject getJSONObject(int i){return new JSONObject(array.get(i).getAsJsonObject());}}''',
}
TEST = r'''package com.luckycry.blackearstud.xposed
import com.luckycry.blackearstud.core.WechatThemeArchive as Archive
import android.graphics.*
import java.awt.image.BufferedImage
import java.io.*
import java.nio.*
import java.util.zip.*
import javax.imageio.ImageIO
private var checks=0
private var cases=0
private lateinit var work:File
private fun ck(value:Boolean,why:String){check(value){"assertion $checks: $why"};checks++}
private fun rejects(why:String, message:String?=null, action:()->Unit){var failure:Exception?=null;try{action()}catch(t:Exception){failure=t};ck(failure!=null,"$why must reject");if(message!=null)ck(failure!!.message?.contains(message)==true,"$why reason: ${failure.message}")}
private val colorConfig=""""ChangeChatTextColor":true,"ChatTextColorLeft":"123456","ChatTextColorRight":"80123456""""
private fun zip(config:String,assets:Map<String,ByteArray> = emptyMap(),extra:Map<String,ByteArray> = emptyMap()):File {
 val f=File(work,"fixture-${cases++}.zip");ZipOutputStream(f.outputStream()).use{z->
  for((n,b) in mapOf("settings.json" to config.toByteArray())+assets+extra){z.putNextEntry(ZipEntry(n));z.write(b);z.closeEntry()}
 };return f
}
private fun decode(config:String,assets:Map<String,ByteArray> = emptyMap())=WechatThemePackage.decode(zip(config,assets),42)
private fun background(p:String="a.png",extra:String="",overlay:String="#00000000",blur:Int=0)="""{"MainFragmentBackgroundEnable":true,"MainFragmentBackground":[{"e":true,"p":"$p","c":"$overlay","b":$blur}]$extra}"""
private fun encoded(image:BufferedImage,format:String="png"):ByteArray=ByteArrayOutputStream().use{out->check(ImageIO.write(image,format,out));out.toByteArray()}
private fun png(w:Int=8,h:Int=7):ByteArray {val b=BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);for(y in 0 until h)for(x in 0 until w)b.setRGB(x,y,0xff204060.toInt());return encoded(b)}
private fun raw(mutate:(BufferedImage)->Unit={}):ByteArray {
 val b=BufferedImage(10,9,BufferedImage.TYPE_INT_ARGB)
 for(y in 1..7)for(x in 1..8)b.setRGB(x,y,0xff345678.toInt())
 for(x in 3..5)b.setRGB(x,0,Color.BLACK);for(y in 2..4)b.setRGB(0,y,Color.BLACK)
 for(x in 2..6)b.setRGB(x,8,Color.BLACK);for(y in 3..6)b.setRGB(9,y,Color.BLACK)
 mutate(b);return encoded(b)
}
private fun header(w:Int,h:Int):ByteArray {val b=png(1,1);ByteBuffer.wrap(b).putInt(16,w).putInt(20,h);val crc=CRC32();crc.update(b,12,17);ByteBuffer.wrap(b).putInt(29,crc.value.toInt());return b}
private fun chunk(bitmap:Bitmap?,bytes:ByteArray?,width:Int,height:Int,x1:Int,x2:Int,y1:Int,y2:Int,l:Int,r:Int,t:Int,b:Int){
 ck(bitmap!=null&&bitmap.width==width&&bitmap.height==height,"ninepatch border cropped ${width}x$height")
 ck(bytes!=null&&bytes.size==84,"84-byte chunk")
 val c=ByteBuffer.wrap(bytes!!).order(ByteOrder.nativeOrder())
 ck(bytes.take(4)==listOf<Byte>(1,2,2,9),"serialized 1/2/2/9 header")
 ck(c.getInt(4)==0&&c.getInt(8)==0&&c.getInt(28)==0,"reserved offsets")
 ck(listOf(c.getInt(12),c.getInt(16),c.getInt(20),c.getInt(24))==listOf(l,r,t,b),"native-order padding L/R/T/B actual=${listOf(c.getInt(12),c.getInt(16),c.getInt(20),c.getInt(24))}, expected=${listOf(l,r,t,b)}")
 ck(listOf(c.getInt(32),c.getInt(36),c.getInt(40),c.getInt(44))==listOf(x1,x2,y1,y2),"native-order exclusive x/y stretch divs")
 ck((48 until 84 step 4).all{c.getInt(it)==1},"nine NO_COLOR entries")
 ck(NinePatch.isNinePatchChunk(bytes),"STRUCTURAL substitute accepts chunk, not Android native")
}
fun main(args:Array<String>){
 work=File(args[1]);val real=File(args[0]);val archive=Archive.read(real)
 ck(archive.name=="柔风12.19_102810","real archive name")
 val d=WechatThemePackage.decode(real,73);val s=d.snapshot
 ck(s.revision==73L&&s.name==archive.name,"real revision and name")
 ck(s.backgrounds.keys==setOf("main","contacts","discover","me"),"four actual selected backgrounds")
 ck(d.effects.size==6,"four background + bubble + text effects")
 ck(s.leftTextColor==0xff5070c0.toInt()&&s.rightTextColor==0xfff8a860.toInt(),"real left/right RGB text colors")
 ck(d.unsupported.any{it.contains("启动图")}&&d.unsupported.any{it.contains("遮挡")}&&d.unsupported.any{it.contains("旧版菜单")},"unsupported features explicitly reported")
 ck(archive.image("icons","TabLayoutDiscoverIcon.png")==null&&archive.image("icons","TabLayoutWechatIcon.png")==null,"real zero-byte icons are missing, not decoded")
 ck(archive.image("images","left_bubble.9.png")!!.isNotEmpty(),"real duplicate-extension-only left asset resolves")
 // Source-image padding convention L/T/R/B: left 36/33/22/27, right 24/34/36/26.
 // Serialized Android chunk convention is L/R/T/B, NOT the source-image notation.
 chunk(s.leftBubble,s.leftBubbleChunk,115,100,44,62,50,51,36,22,33,27)
 chunk(s.rightBubble,s.rightBubbleChunk,115,100,53,68,51,53,24,36,34,26)
 val c=decode("{$colorConfig}");ck(c.snapshot.backgrounds.isEmpty()&&c.snapshot.leftBubble==null,"color-only config valid")
 ck(c.snapshot.leftTextColor==0xff123456.toInt()&&c.snapshot.rightTextColor==0x80123456.toInt(),"RGB and ARGB text values")
 rejects("empty effects","no supported visual effects"){decode("{}")}
 rejects("unsupported-only config","no supported visual effects"){decode("{\"SplashImageEnable\":true}")}
 rejects("disabled supported switch","no supported visual effects"){decode("{\"ChangeChatTextColor\":false}")}
 for(v in listOf("\"true\"","1","null"))rejects("typed enable $v"){decode("{\"ChangeChatTextColor\":$v}")}
 for(v in listOf("red","#12","#gg1122","1122334455","##123456"))rejects("bad color $v","Invalid theme colour"){decode("{\"ChangeChatTextColor\":true,\"ChatTextColorLeft\":\"$v\",\"ChatTextColorRight\":\"123456\"}")}
 val jpg=encoded(BufferedImage(13,11,BufferedImage.TYPE_INT_RGB),"jpeg")
 ck(jpg[0]==0xff.toByte()&&jpg[1]==0xd8.toByte(),"fixture JPEG magic")
 ck(decode(background(),mapOf("images/a.png" to jpg)).snapshot.backgrounds["main"]!!.width==13,"JPEG content with .png name accepted")
 ck(decode(background(),mapOf("images/a.png.png" to png())).snapshot.backgrounds["main"]!!.height==7,"duplicate extension alias accepted")
 val zero=decode(background(extra=",$colorConfig"),mapOf("images/a.png" to byteArrayOf()))
 ck(zero.snapshot.backgrounds.isEmpty()&&zero.unsupported.any{it.contains("素材缺失")},"zero-byte image gracefully falls back")
 rejects("zero only config","no supported visual effects"){decode(background(),mapOf("images/a.png" to byteArrayOf()))}
 val bubbleConfig="{\"ChangeChatBubble\":true,$colorConfig}"
 val bubbles=decode(bubbleConfig,mapOf("images/left_bubble.9.png" to raw(),"images/right_bubble.9.png" to raw()))
 chunk(bubbles.snapshot.leftBubble,bubbles.snapshot.leftBubbleChunk,8,7,2,5,1,4,1,2,2,1)
 ck(bubbles.snapshot.leftBubble!!.getPixel(0,0)==0xff345678.toInt(),"cropped content pixel preserved")
 val invalid=listOf<Pair<String,(BufferedImage)->Unit>>(
  "multiple stretch runs" to {b->b.setRGB(4,0,0)},
  "multiple vertical runs" to {b->b.setRGB(0,3,0)},
  "missing stretch run" to {b->for(x in 1..8)b.setRGB(x,0,0)},
  "multiple padding runs" to {b->b.setRGB(4,8,0)},
  "missing padding run" to {b->for(y in 1..7)b.setRGB(9,y,0)},
  "opaque corner" to {b->b.setRGB(0,0,Color.BLACK)},
  "colored border" to {b->b.setRGB(1,0,0xffff0000.toInt())},
  "partial alpha border" to {b->b.setRGB(1,0,0x80000000.toInt())})
 for((name,mutation)in invalid){val x=decode(bubbleConfig,mapOf("images/left_bubble.9.png" to raw(mutation),"images/right_bubble.9.png" to raw()));ck(x.snapshot.leftBubble==null&&x.snapshot.leftBubbleChunk==null,"$name rejected, NEVER ordinary stretched bitmap");ck(x.snapshot.rightBubble!=null&&x.unsupported.any{it.contains("接收气泡")&&it.contains("九宫格")},"$name explicit left fallback, valid right retained")}
 val tiny=decode(bubbleConfig,mapOf("images/left_bubble.9.png" to png(2,2)))
 ck(tiny.snapshot.leftBubble==null&&tiny.snapshot.leftBubbleChunk==null,"tiny raw9 not stretched")
 NinePatch.reject=true;val nativeReject=decode(bubbleConfig,mapOf("images/left_bubble.9.png" to raw()));NinePatch.reject=false
 ck(nativeReject.snapshot.leftBubble==null&&nativeReject.unsupported.any{it.contains("九宫格")},"failed chunk checker degrades without raw bitmap")
 val z=decode(bubbleConfig,mapOf("images/left_bubble.9.png" to byteArrayOf(),"images/right_bubble.9.png" to raw()))
 ck(z.snapshot.leftBubble==null&&z.snapshot.rightBubble!=null&&z.unsupported.any{it.contains("素材缺失")},"zero-byte bubble fallback")
 for(format in listOf("gif","bmp")){val b=encoded(BufferedImage(3,3,BufferedImage.TYPE_INT_RGB),format);rejects("$format magic outside whitelist","Only static PNG and JPEG"){decode(background(),mapOf("images/a.png" to b))}}
 rejects("fake PNG data","Image dimensions rejected"){decode(background(),mapOf("images/a.png" to byteArrayOf(-119,80,78,71,13,10,26,10)))}
 for((w,h)in listOf(8193 to 1,1 to 8193,5000 to 5000,0 to 1)){
  val before=BitmapFactory.decoded;rejects("bounds $w x $h","Image dimensions rejected"){decode(background(),mapOf("images/a.png" to header(w,h)))};ck(BitmapFactory.decoded==before,"reject dimensions before pixel decoding")
 }
 ck(decode(background(),mapOf("images/a.png" to png(8192,1))).snapshot.backgrounds["main"]!!.width==8192,"8192 dimension inclusive")
 val sampled=decode(background(),mapOf("images/a.png" to png(2501,1000))).snapshot.backgrounds["main"]!!
 ck(sampled.width==1251&&sampled.height==500&&BitmapFactory.lastSample==2,"large backgrounds power-of-two sampling over 2.5M pixels")
 val oversized=decode(bubbleConfig,mapOf("images/left_bubble.9.png" to png(1025,3)))
 ck(oversized.snapshot.leftBubble==null&&oversized.unsupported.any{it.contains("九宫格")},"bubble >1024 rejected, not sampled or stretched")
 val solid=png(2500,1000)
 fun bigRaw():ByteArray {val b=BufferedImage(1024,1024,BufferedImage.TYPE_INT_ARGB);b.setRGB(1,0,Color.BLACK);b.setRGB(0,1,Color.BLACK);b.setRGB(1,1023,Color.BLACK);b.setRGB(1023,1,Color.BLACK);return encoded(b)}
 val bgKeys=listOf("Main","Contact","Discover","Me")
 val budgetConfig="{"+bgKeys.joinToString(","){"\"${it}FragmentBackgroundEnable\":true,\"${it}FragmentBackground\":[{\"e\":true,\"p\":\"a.png\"}]"}+",\"ChangeChatBubble\":true}"
 val budget=decode(budgetConfig,mapOf("images/a.png" to solid,"images/left_bubble.9.png" to bigRaw(),"images/right_bubble.9.png" to bigRaw()))
 ck(budget.snapshot.backgrounds.size==4&&budget.snapshot.leftBubble!=null,"10M background + first 1,048,576 pixel bubble within budget")
 ck(budget.snapshot.rightBubble==null&&budget.snapshot.rightBubbleChunk==null&&budget.unsupported.any{it.contains("发送气泡")},"second bubble exceeds 12M budget and degrades, NEVER stretched")
 val overlay=decode(background(overlay="#80ff0000",blur=3),mapOf("images/a.png" to png()))
 ck(overlay.snapshot.backgrounds["main"]!!.getPixel(0,0)!=0xff204060.toInt(),"Java2D substitute overlay applied")
 ck(overlay.unsupported.any{it.contains("模糊")},"blur limitation reported")
 val candidates="{\"MainFragmentBackgroundEnable\":true,\"MainFragmentBackground\":[{\"e\":false,\"p\":\"missing.png\"},{\"e\":true,\"p\":\"a.png\"},{\"e\":true,\"p\":\"missing.png\"}]}"
 ck(decode(candidates,mapOf("images/a.png" to png())).snapshot.backgrounds.size==1,"first enabled candidate only")
 rejects("candidate switch is not boolean"){decode(candidates.replace("\"e\":false","\"e\":1"),mapOf("images/a.png" to png()))}
 rejects("33 candidates","Too many background candidates"){decode("{\"MainFragmentBackgroundEnable\":true,\"MainFragmentBackground\":["+List(33){"{\"e\":false}"}.joinToString(",")+"]}")}
 val disabled=decode("{\"MainFragmentBackgroundEnable\":true,\"MainFragmentBackground\":[{\"e\":false}],$colorConfig}")
 ck(disabled.snapshot.backgrounds.isEmpty(),"all disabled candidates fall back")
 val optional=listOf("HideBottomTabLabel","ChangeBottomTabColor","SplashImageEnable","DrawerEnable","FloatingActionButtonEnable","TabLayoutEnable","UseRoundAvatar","ChangeActionBarColor","HideActionBar")
 val optionalResult=decode("{$colorConfig,"+optional.joinToString(","){"\"$it\":true"}+"}")
 ck(optionalResult.unsupported.size==optional.size+2,"all explicit unsupported switches listed")
 val marker=File(work,"MUST_NOT_EXECUTE")
 val action="touch ${marker.absolutePath}"
 val actions="""{$colorConfig,"UnknownAction":{"type":"shell","action":"$action"},"FloatingActionButtonEnable":true,"FloatingActionButton":{"items":[{"type":"shell","action":"$action","enable":true}]},"globalAction":"$action","scripts":["$action"]}"""
 val safe=WechatThemePackage.decode(zip(actions,extra=mapOf("run.sh" to "#!/bin/sh\n$action\n".toByteArray(),"scripts/payload.js" to "throw Error('MUST_NOT_RUN')".toByteArray())),42)
 ck(safe.effects==c.effects&&safe.snapshot.backgrounds.isEmpty()&&safe.snapshot.leftTextColor==c.snapshot.leftTextColor,"actions/scripts do not become effects or change whitelisted visuals")
 ck(safe.unsupported.any{it.contains("悬浮快捷动作")}&&!marker.exists(),"known action feature explicitly unsupported; marker not executed")
 val data=Archive.Data("test","{}",mapOf("images/a.png" to png(),"images/a.png.png" to png()))
 ck(data.image("images","a.png")!=null,"identical aliases accepted")
 rejects("conflicting image aliases","Ambiguous asset alias"){Archive.Data("test","{}",mapOf("images/a.png" to png(),"images/a.png.png" to jpg)).image("images","a.png")}
 for(name in listOf("../a.png","a/b.png","a\\b.png","a:b.png",".","..","a\u0000.png","x".repeat(161)))rejects("unsafe image name"){data.image("images",name)}
 rejects("asset folder whitelist"){data.image("scripts","a.png")}
 for(name in listOf("../escape","/absolute","a\\b","a:b","a//b","./x","a/../x","a/b/c/d/e/f"))rejects("archive unsafe path $name","Archive path rejected"){Archive.read(zip("{}",extra=mapOf(name to byteArrayOf(1))))}
 rejects("nested image path","Nested assets rejected"){Archive.read(zip("{}",mapOf("images/sub/a.png" to png())))}
 rejects("multiple configs","Expected one settings.json"){Archive.read(zip("{}",extra=mapOf("root/settings.json" to "{}".toByteArray())))}
 rejects("conflicting settings alias","Conflicting configuration copies"){Archive.read(zip("{}",extra=mapOf("settings.json.json" to "{\"x\":1}".toByteArray())))}
 ck(Archive.read(zip("{}",extra=mapOf("settings.json.json" to "{}".toByteArray()))).settings=="{}","matching settings alias allowed")
 rejects("config byte cap","Expanded archive rejected"){Archive.read(zip(" ".repeat(128*1024+1)))}
 rejects("entry expanded cap","Archive entry size rejected"){Archive.read(zip("{}",extra=mapOf("ignored.dat" to ByteArray(Archive.MAX_ENTRY_BYTES+1))))}
 rejects("total expanded cap","Expanded archive rejected"){Archive.read(zip("{}",extra=(0..5).associate{"ignored$it" to ByteArray(7*1024*1024)}))}
 rejects("257 entries","Archive entry count rejected"){Archive.read(zip("{}",extra=(0..255).associate{"file$it" to byteArrayOf()}))}
 rejects("invalid UTF8"){Archive.read(File(work,"invalid-utf8.zip"))}
 rejects("duplicate zip paths","Archive path rejected"){Archive.read(File(work,"duplicate.zip"))}
 rejects("no settings","Expected one settings.json"){Archive.read(File(work,"no-settings.zip"))}
 rejects("mixed roots","Mixed archive roots"){Archive.read(File(work,"mixed-roots.zip"))}
 rejects("deep config root","Unsupported theme root"){Archive.read(File(work,"deep-config.zip"))}
 ck(Archive.read(File(work,"bom.zip")).settings=="{}","UTF8 BOM stripped")
 val empty=File(work,"empty.zip").apply{writeBytes(byteArrayOf())};rejects("empty archive","Archive size rejected"){Archive.read(empty)}
 val huge=File(work,"huge.zip");RandomAccessFile(huge,"rw").use{it.setLength(Archive.MAX_ARCHIVE_BYTES+1)};rejects("archive byte cap","Archive size rejected"){Archive.read(huge)}
 ck(!marker.exists(),"no generated actions/scripts executed throughout suite")
 println("PASS $checks actual WechatThemePackage/Snapshot/Archive JVM assertions; $cases generated Kotlin fixtures")
 println("LIMITS: Java2D/ImageIO and Gson JSON substitutes; NinePatch STRUCTURE ONLY; NOT Android native/rendering or Android JSON validation")
}
'''

before = hashlib.sha256(a.theme_zip.read_bytes()).hexdigest()
with tempfile.TemporaryDirectory(prefix='blackearstud-theme-package-') as tmp:
    w = Path(tmp)
    real = w/'sdk-classes'
    real.mkdir()
    subprocess.run(compiler+['-classpath', ':'.join([str(a.android_jar), std, ann]), '-d', str(real)]+list(map(str, actual)), check=True)
    print('PASS actual package/archive/snapshot SDK37 compile (no JSON/graphics substitutes)', flush=True)
    src, classes, fixtures = w/'src', w/'jvm-classes', w/'fixtures'
    classes.mkdir()
    fixtures.mkdir()

    def put(name, text):
        f = src/name
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding='utf-8')
        return f

    js = [put(name, text) for name, text in stubs.items()]
    subprocess.run(['javac', '-cp', gson, '-d', str(classes)]+list(map(str, js)), check=True)
    for name, entries in {
        'invalid-utf8.zip': [('settings.json', b'\xff')],
        'duplicate.zip': [('settings.json', b'{}'), ('settings.json', b'{}')],
        'no-settings.zip': [('other.json', b'{}')],
        'mixed-roots.zip': [('theme/settings.json', b'{}'), ('outside.dat', b'x')],
        'deep-config.zip': [('a/b/settings.json', b'{}')],
        'bom.zip': [('settings.json', b'\xef\xbb\xbf{}')],
    }.items():
        with warnings.catch_warnings():
            warnings.simplefilter('ignore', UserWarning)
            with zipfile.ZipFile(fixtures/name, 'w') as z:
                for entry, content in entries:
                    z.writestr(entry, content)
    test = put('PackageTest.kt', TEST)
    cp = ':'.join([str(classes), std, ann, gson])
    subprocess.run(compiler+['-classpath', cp, '-d', str(classes)]+list(map(str, actual+[test])), check=True)
    subprocess.run(['java', '-Xmx512m', '-Djava.awt.headless=true', '-cp', cp,
                    'com.luckycry.blackearstud.xposed.PackageTestKt', str(a.theme_zip), str(fixtures)], check=True)
    # Source checks supplement runtime fixtures; they are not a sandbox proof.
    for file in actual:
        source = file.read_text(encoding='utf-8')
        for forbidden in ('ProcessBuilder', 'Runtime.getRuntime', 'java.net.', 'DexClassLoader', 'loadClass(',
                          'getDeclaredMethod', 'ScriptEngine', 'execSQL', 'startActivity(', 'evaluateJavascript'):
            assert forbidden not in source, (file.name, forbidden)
    print('PASS source boundary: no process/network/dynamic-loading/script/activity/database action APIs', flush=True)
after = hashlib.sha256(a.theme_zip.read_bytes()).hexdigest()
assert before == after, 'Real uploaded theme changed'
print('PASS real uploaded ZIP unchanged SHA256='+after, flush=True)
