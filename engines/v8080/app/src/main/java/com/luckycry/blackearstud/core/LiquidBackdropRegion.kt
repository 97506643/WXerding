package com.luckycry.blackearstud.core

import kotlin.math.ceil
import kotlin.math.min

/** Coordinates are integer window pixels. A partial intersection is refused, never stretched to fill. */
internal object LiquidBackdropRegion {
    data class Box(val left:Int,val top:Int,val right:Int,val bottom:Int) {
        val width get()=right.toLong()-left
        val height get()=bottom.toLong()-top
        fun contains(other:Box)=left<=other.left&&top<=other.top&&right>=other.right&&bottom>=other.bottom
    }
    data class Plan(val source:Box,val width:Int,val height:Int)
    fun plan(strip:Box,page:Box,visible:Box,decor:Box):Plan? {
        val w=strip.width;val h=strip.height
        if(w !in 1..4096||h !in 1..512||w*h>1_572_864)return null
        if(!page.contains(strip)||!visible.contains(strip)||!decor.contains(strip))return null
        val scale=min(1.0,min(480.0/w,128.0/h))
        val bw=ceil(w*scale).toInt().coerceIn(1,480)
        val bh=ceil(h*scale).toInt().coerceIn(1,128)
        if(bw.toLong()*bh>61_440)return null
        val x=strip.left.toLong()-page.left;val y=strip.top.toLong()-page.top
        if(x<0||y<0||x+w>Int.MAX_VALUE||y+h>Int.MAX_VALUE)return null
        return Plan(Box(x.toInt(),y.toInt(),(x+w).toInt(),(y+h).toInt()),bw,bh)
    }
}
