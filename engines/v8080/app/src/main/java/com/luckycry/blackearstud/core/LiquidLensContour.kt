package com.luckycry.blackearstud.core

import kotlin.math.abs
import kotlin.math.min

/** Closed tangent-continuous cubic capsule. Control points stay inside the authorized lens rectangle. */
internal object LiquidLensContour {
    data class Point(val x:Float,val y:Float)
    data class Cubic(val from:Point,val c1:Point,val c2:Point,val to:Point)
    fun segments(left:Float,top:Float,right:Float,bottom:Float,bend:Float):List<Cubic> {
        require(listOf(left,top,right,bottom,bend).all{it.isFinite()}&&right>left&&bottom>top)
        val rx=(right-left)*.5f;val ry=(bottom-top)*.5f
        val r=min(rx,ry)
        // A subtle vertical compression in motion keeps the shadow away from the clip boundary.
        val squeeze=abs(bend.coerceIn(-1f,1f))*.035f*(bottom-top)
        val y0=top+squeeze;val y1=bottom-squeeze;val rr=min(r,(y1-y0)*.5f)
        val k=.55228475f
        val p0=Point(left+rr,y0);val p1=Point(right-rr,y0);val p2=Point(right,y0+rr)
        val p3=Point(right,y1-rr);val p4=Point(right-rr,y1);val p5=Point(left+rr,y1)
        val p6=Point(left,y1-rr);val p7=Point(left,y0+rr)
        fun line(a:Point,b:Point)=Cubic(a,Point(a.x+(b.x-a.x)/3,a.y+(b.y-a.y)/3),Point(a.x+(b.x-a.x)*2/3,a.y+(b.y-a.y)*2/3),b)
        return listOf(
            line(p0,p1),Cubic(p1,Point(p1.x+k*rr,y0),Point(right,p2.y-k*rr),p2),
            line(p2,p3),Cubic(p3,Point(right,p3.y+k*rr),Point(p4.x+k*rr,y1),p4),
            line(p4,p5),Cubic(p5,Point(p5.x-k*rr,y1),Point(left,p6.y+k*rr),p6),
            line(p6,p7),Cubic(p7,Point(left,p7.y-k*rr),Point(p0.x-k*rr,y0),p0))
    }
}
