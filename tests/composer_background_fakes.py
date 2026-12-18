"""JVM Android drawing doubles; no device rendering is represented by these events."""
from pathlib import Path
import runpy

ROOT = Path(__file__).resolve().parents[1]
LEGACY = runpy.run_path(str(ROOT / 'tests/verify-composer-capsule.py'))

JAVA = {
'android/graphics/Rect.java': '''package android.graphics;
public class Rect {
 public int left,top,right,bottom;
 public Rect(){} public Rect(int l,int t,int r,int b){set(l,t,r,b);}
 public void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}
 public void set(Rect r){set(r.left,r.top,r.right,r.bottom);}
 public int width(){return right-left;} public int height(){return bottom-top;}
}''',
'android/graphics/RectF.java': '''package android.graphics;
public class RectF {public float left,top,right,bottom;
 public void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}}
''',
'android/graphics/Path.java': '''package android.graphics;
public class Path {public enum Direction {CW,CCW} public float radius; public RectF rect;
 public void rewind(){radius=0;rect=null;}
 public void addRoundRect(RectF r,float x,float y,Direction d){rect=r;radius=x;}}
''',
'android/graphics/Canvas.java': '''package android.graphics;
import java.util.*;
public class Canvas {
 public static class Event {
  public final String kind;public final int clipDepth,color,alpha,width,height;public final float radius;
  Event(String k,int d,float r,int c,int a,int w,int h){kind=k;clipDepth=d;radius=r;color=c;alpha=a;width=w;height=h;}
 }
 public final List<Event> events=new ArrayList<>();
 private final List<Integer> saves=new ArrayList<>();public int clipDepth;
 public int save(){saves.add(clipDepth);record("save",0,0,255,0,0);return saves.size();}
 public boolean clipPath(Path p){clipDepth++;record("clip",p.radius,0,255,0,0);return true;}
 public void restoreToCount(int n){while(saves.size()>=n){clipDepth=saves.remove(saves.size()-1);}record("restore",0,0,255,0,0);}
 public void record(String k,float r,int c,int a,int w,int h){events.add(new Event(k,clipDepth,r,c,a,w,h));}
}''',
'android/graphics/PixelFormat.java': '''package android.graphics;public class PixelFormat {public static final int TRANSLUCENT=-3;}''',
'android/graphics/ColorFilter.java': '''package android.graphics;public class ColorFilter {}''',
'android/graphics/drawable/Drawable.java': '''package android.graphics.drawable;
import android.graphics.*;import java.lang.ref.WeakReference;import java.util.Arrays;
public class Drawable {
 public interface Callback {void invalidateDrawable(Drawable d);void scheduleDrawable(Drawable d,Runnable r,long when);void unscheduleDrawable(Drawable d,Runnable r);}
 private WeakReference<Callback> callback=new WeakReference<>(null);
 private final Rect bounds=new Rect();private int alpha=255,level,layoutDirection;
 private int[] state=new int[0];private boolean visible=true;private ColorFilter filter;
 public Object tint;public Rect padding=new Rect();public int invalidations;public boolean throwDraw;
 public void setCallback(Callback c){callback=new WeakReference<>(c);}public Callback getCallback(){return callback.get();}
 public void invalidateSelf(){invalidations++;Callback c=getCallback();if(c!=null)c.invalidateDrawable(this);}
 public void scheduleSelf(Runnable r,long t){Callback c=getCallback();if(c!=null)c.scheduleDrawable(this,r,t);}
 public void unscheduleSelf(Runnable r){Callback c=getCallback();if(c!=null)c.unscheduleDrawable(this,r);}
 public Rect getBounds(){return bounds;}public void setBounds(Rect r){setBounds(r.left,r.top,r.right,r.bottom);}
 public void setBounds(int l,int t,int r,int b){bounds.set(l,t,r,b);onBoundsChange(bounds);}
 protected void onBoundsChange(Rect r){}
 public int getAlpha(){return alpha;}public void setAlpha(int a){if(alpha!=a){alpha=a;invalidateSelf();}}
 public int getLevel(){return level;}public boolean setLevel(int v){if(level==v)return false;level=v;return onLevelChange(v);}
 protected boolean onLevelChange(int v){invalidateSelf();return true;}
 public int[] getState(){return state;}public boolean setState(int[] s){if(Arrays.equals(state,s))return false;state=s;return onStateChange(s);}
 protected boolean onStateChange(int[] s){invalidateSelf();return true;}public boolean isStateful(){return true;}
 public int getLayoutDirection(){return layoutDirection;}public boolean setLayoutDirection(int v){layoutDirection=v;return onLayoutDirectionChanged(v);}
 public boolean onLayoutDirectionChanged(int v){return true;}
 public boolean isVisible(){return visible;}public boolean setVisible(boolean v,boolean restart){boolean c=visible!=v;visible=v;if(c)invalidateSelf();return c;}
 public ColorFilter getColorFilter(){return filter;}public void setColorFilter(ColorFilter f){filter=f;invalidateSelf();}
 public void setTintList(Object t){tint=t;invalidateSelf();}public int getOpacity(){return -3;}
 public boolean getPadding(Rect out){out.set(padding);return padding.left!=0||padding.top!=0||padding.right!=0||padding.bottom!=0;}
 public Drawable mutate(){return this;}
 public void draw(Canvas c){c.record("native",0,0,getAlpha(),bounds.width(),bounds.height());if(throwDraw)throw new IllegalStateException("DRAW_FAILURE");}
}''',
'android/graphics/drawable/DrawableWrapper.java': '''package android.graphics.drawable;
import android.graphics.*;
public class DrawableWrapper extends Drawable implements Drawable.Callback {
 private Drawable drawable;
 public DrawableWrapper(Drawable d){setDrawable(d);}
 public Drawable getDrawable(){return drawable;}
 public void setDrawable(Drawable d){
  if(drawable!=null)drawable.setCallback(null);drawable=d;
  if(d!=null){d.setCallback(this);d.setVisible(isVisible(),true);d.setState(getState());d.setLevel(getLevel());d.setBounds(getBounds());d.setLayoutDirection(getLayoutDirection());}
  invalidateSelf();
 }
 public void draw(Canvas c){if(drawable!=null)drawable.draw(c);}
 protected void onBoundsChange(Rect r){if(drawable!=null)drawable.setBounds(r);}
 protected boolean onStateChange(int[] s){return drawable!=null&&drawable.setState(s);}
 protected boolean onLevelChange(int v){return drawable!=null&&drawable.setLevel(v);}
 public boolean onLayoutDirectionChanged(int v){return drawable!=null&&drawable.setLayoutDirection(v);}
 public boolean isStateful(){return drawable!=null&&drawable.isStateful();}
 public boolean setVisible(boolean v,boolean r){boolean c=super.setVisible(v,r);return (drawable!=null&&drawable.setVisible(v,r))||c;}
 public int getAlpha(){return drawable!=null?drawable.getAlpha():255;}
 public void setAlpha(int a){if(drawable!=null)drawable.setAlpha(a);}
 public ColorFilter getColorFilter(){return drawable!=null?drawable.getColorFilter():null;}
 public void setColorFilter(ColorFilter f){if(drawable!=null)drawable.setColorFilter(f);}
 public void setTintList(Object t){if(drawable!=null)drawable.setTintList(t);}
 public boolean getPadding(Rect r){return drawable!=null&&drawable.getPadding(r);}
 public void invalidateDrawable(Drawable d){invalidateSelf();}
 public void scheduleDrawable(Drawable d,Runnable r,long t){scheduleSelf(r,t);}
 public void unscheduleDrawable(Drawable d,Runnable r){unscheduleSelf(r);}
}''',
'android/graphics/drawable/GradientDrawable.java': '''package android.graphics.drawable;
import android.graphics.*;
public class GradientDrawable extends Drawable {
 public float cornerRadius;public int fillColor,strokeWidth,strokeColor;
 public void setColor(int c){fillColor=c;invalidateSelf();}
 public void setStroke(int w,int c){strokeWidth=w;strokeColor=c;invalidateSelf();}
 public void setCornerRadius(float r){cornerRadius=r;invalidateSelf();}
 public void draw(Canvas c){c.record(strokeWidth>0?"border":"gradient",cornerRadius,strokeColor,getAlpha(),getBounds().width(),getBounds().height());}
}'''
}


def fixture_stubs(label, generated):
    stubs = LEGACY['fixture_stubs'](label, generated)
    stubs.pop('Drawable.kt')
    # Java owns Rect/RectF/Path/Canvas so drawing events are observable. Keep
    # only non-drawing outlines in Kotlin; RectF past the old string removal
    # would otherwise become an invalid "F(...)" declaration.
    stubs['Graphics.kt'] = '''package android.graphics
object Color {const val TRANSPARENT=0;const val WHITE=-1}
class Outline {var rounds=0;var clears=0;var lastRect=intArrayOf();var radius=0f;fun setEmpty(){clears++};fun setRoundRect(l:Int,t:Int,r:Int,b:Int,radius:Float){rounds++;lastRect=intArrayOf(l,t,r,b);this.radius=radius}}
'''
    stubs.update(JAVA)
    view = stubs['View.kt']
    view = view.replace('open class View(val context:Context) {',
        'open class View(val context:Context):android.graphics.drawable.Drawable.Callback {')
    old_background = '''  private var backgroundValue:android.graphics.drawable.Drawable?=null
  var background:android.graphics.drawable.Drawable?
   get()=backgroundValue
   set(value){
    val previous=backgroundValue
    if(previous!=null&&previous.callback===this)previous.callback=null
    backgroundValue=value
    if(value!=null){
     value.callback=this;value.state=drawableState
     value.setVisible(visibility==VISIBLE,false);value.setBounds(0,0,width,height)
     setPadding(value.padding[0],value.padding[1],value.padding[2],value.padding[3])
    }
   }'''
    assert view.count(old_background)==1, 'capsule View background fixture changed'
    view = view.replace(old_background, '''  var failBackgroundOnce=false
  var background:android.graphics.drawable.Drawable?=null
   set(value){
    if(failBackgroundOnce){failBackgroundOnce=false;error("BACKGROUND_SET_FAILURE")}
    field?.callback=null;field=value
    if(value!=null){
     val p=android.graphics.Rect();if(value.getPadding(p))setPadding(p.left,p.top,p.right,p.bottom)
     value.callback=this
     if(value.isStateful)value.state=drawableState
     value.setVisible(visibility==VISIBLE,false);value.setBounds(0,0,width,height)
    }
   }
  var scheduled=0;var unscheduled=0
  override fun invalidateDrawable(who:android.graphics.drawable.Drawable){invalidate()}
  override fun scheduleDrawable(who:android.graphics.drawable.Drawable,r:Runnable,at:Long){scheduled++}
  override fun unscheduleDrawable(who:android.graphics.drawable.Drawable,r:Runnable){unscheduled++}''')
    stubs['View.kt'] = view
    native = stubs['Native.kt']
    native = native.replace('class NativeEdit(c:Context):TextView(c) {',
        '''class NativeEdit(c:Context):FrameLayout(c) {
 val inner=TextView(c).apply{setPadding(12,8,12,8)}
 init{addView(inner,android.view.ViewGroup.LayoutParams(300,44))}
 ''')
    stubs['Native.kt'] = native
    return stubs
