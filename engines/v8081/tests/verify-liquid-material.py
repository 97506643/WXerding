#!/usr/bin/env python3
"""Compile actual API33 material with strict uniform/bitmap/shader substitutes; not AGSL/GPU execution."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);a=p.parse_args()
r=Path(__file__).resolve().parents[1];w=Path(tempfile.mkdtemp(prefix='blackearstud-liquid-material-'));out=w/'classes';out.mkdir()
def jar(g,n,v):
 x=list((a.cache/g/n/v).glob(f'*/{n}-{v}.jar'));assert len(x)==1,(n,x);return str(x[0])
def put(n,s):
 f=w/n;f.write_text(s);return str(f)
files=[put('Annotation.kt','package android.annotation\nannotation class TargetApi(val value:Int)'),put('Os.kt','package android.os\nobject Build {object VERSION {var SDK_INT=33}}'),put('Graphics.kt',r'''package android.graphics
open class Shader {enum class TileMode{CLAMP};var matrix:Matrix?=null;fun setLocalMatrix(m:Matrix){matrix=m}}
class Matrix {var x=0f;var y=0f;fun setScale(a:Float,b:Float){x=a;y=b}}
class Bitmap(val width:Int,val height:Int){var isRecycled=false}
class BitmapShader(val bitmap:Bitmap,val xTile:Shader.TileMode,val yTile:Shader.TileMode):Shader()
class Paint(flags:Int){var shader:Shader?=null;companion object{const val ANTI_ALIAS_FLAG=1}}
class Path
class RectF(val left:Float,val top:Float,val right:Float,val bottom:Float){fun width()=right-left;fun height()=bottom-top}
class RuntimeShader(val source:String):Shader(){
 val uniforms=Regex("uniform\\s+(float2|float|shader)\\s+(\\w+)\\s*;").findAll(source).associate{it.groupValues[2] to it.groupValues[1]}
 val floats=mutableMapOf<String,List<Float>>();val inputs=mutableMapOf<String,Shader>()
 init{all+=this;check("half4 main(" in source)}
 fun setFloatUniform(n:String,vararg values:Float){check(uniforms[n]==if(values.size==2)"float2" else "float"){"wrong uniform $n"};check(values.all{it.isFinite()});floats[n]=values.toList()}
 fun setInputShader(n:String,s:Shader){check(uniforms[n]=="shader");inputs[n]=s}
 companion object{val all=mutableListOf<RuntimeShader>()}
}
class Canvas(val isHardwareAccelerated:Boolean){val drawn=mutableListOf<Pair<Path,Shader?>>();fun drawPath(p:Path,paint:Paint){drawn+=p to paint.shader}}
'''),put('Test.kt',r'''package com.luckycry.blackearstud.xposed
import android.graphics.*
import android.os.Build
var count=0
fun ok(v:Boolean,m:String){count++;check(v){m}}
fun field(o:Any,n:String)=o.javaClass.getDeclaredField(n).apply{isAccessible=true}.get(o)
fun main(){
 Build.VERSION.SDK_INT=32;ok(LiquidGlassMaterials.create()==null,"old Android never loads RuntimeShader material")
 Build.VERSION.SDK_INT=33;val m=LiquidGlassMaterials.create()!!;val path=Path();val rect=RectF(110f,4f,200f,56f)
 val software=Canvas(false);m.draw(software,path,rect,1f,false);ok(software.drawn.isEmpty(),"software path skipped")
 val hw=Canvas(true);m.draw(hw,path,rect,0f,false);ok(hw.drawn.size==1&&hw.drawn.single().first===path,"no source paints only clipped procedural material path")
 val first=Bitmap(480,96);m.setBackdrop(first,960f,192f);val warp=field(m,"image") as RuntimeShader
 val input=warp.inputs["backdrop"] as BitmapShader
 ok(input.bitmap===first&&input.xTile==Shader.TileMode.CLAMP&&input.yTile==Shader.TileMode.CLAMP,"exact source with clamp sampling")
 ok(input.matrix!!.x==2f&&input.matrix!!.y==2f,"bitmap coordinate system maps to navigation strip")
 ok(warp.floats["stripSize"]==listOf(960f,192f),"authorized strip size bound supplied")
 val imageCanvas=Canvas(true);m.draw(imageCanvas,path,rect,3f,true)
 ok(imageCanvas.drawn.size==2&&imageCanvas.drawn.all{it.first===path},"refraction and light only draw through original lens path")
 ok(warp.floats["bend"]==listOf(1f)&&warp.floats["origin"]==listOf(110f,4f)&&warp.floats["size"]==listOf(90f,52f),"draw uniforms match local lens rectangle and bounded bend")
 val other=Bitmap(240,48);m.setBackdrop(other,960f,192f)
 ok(field(m,"image")===warp&&(warp.inputs["backdrop"] as BitmapShader).bitmap===other,"replace image input without compiling another warp")
 m.setBackdrop(null,0f,0f);ok(field(m,"image")==null&&field(m,"frame")==null&&(field(m,"imagePaint") as Paint).shader==null,"clear releases all retained source shader/image references")
 val cleared=Canvas(true);m.draw(cleared,path,rect,0f,false);ok(cleared.drawn.size==1,"no stale image after clear")
 m.setBackdrop(other,960f,192f);other.isRecycled=true;m.setBackdrop(other,960f,192f)
 ok(field(m,"image")==null&&field(m,"frame")==null,"invalid source clears previous source")
 m.setBackdrop(first,Float.NaN,192f);ok(field(m,"frame")==null,"nonfinite dimensions rejected")
 m.setBackdrop(first,960f,192f);val zero=Canvas(true);m.draw(zero,path,RectF(0f,0f,0f,1f),0f,false);ok(zero.drawn.isEmpty(),"empty lens cannot draw")
 println("PASS $count actual material input/lifecycle assertions; fake RuntimeShader validates bindings only, NOT AGSL/GPU or device rendering")
}''')]
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0');compiler=[jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),stdlib,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]
actual=[r/'app/src/main/java/com/luckycry/blackearstud/xposed/LiquidGlassMaterial33.kt',r/'app/src/main/java/com/luckycry/blackearstud/xposed/LiquidGlassMaterials.kt']
subprocess.run(['java','-cp',':'.join(compiler),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-nowarn','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',f'{stdlib}:{ann}','-d',str(out),*files,*map(str,actual)],check=True)
subprocess.run(['java','-cp',f'{out}:{stdlib}:{ann}','com.luckycry.blackearstud.xposed.TestKt'],check=True)
print('Actual API33 material and factory compiled:',w)
