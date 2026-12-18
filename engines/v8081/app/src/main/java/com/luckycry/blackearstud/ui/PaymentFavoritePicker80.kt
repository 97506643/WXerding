/* Hchat MIT reference b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors; see LICENSE-HCHAT-MIT.
 * BlackEarStud: explicit current-account, bounded local favorite selection only.
 */
package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.luckycry.blackearstud.payment.PaymentFavoriteReply80
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

internal object PaymentFavoritePicker80 {
    private val io=ThreadPoolExecutor(1,1,20,TimeUnit.SECONDS,ArrayBlockingQueue(4),
        {task->Thread(task,"BlackEarStud-favorite-picker").apply{isDaemon=true}},ThreadPoolExecutor.AbortPolicy())
        .apply{allowCoreThreadTimeOut(true)}
    private val main=Handler(Looper.getMainLooper())
    fun show(activity:Activity,api:PaymentFavoriteReply80,onSelected:(String)->Unit) {
        check(Looper.myLooper()===Looper.getMainLooper())
        if(activity.isFinishing||activity.isDestroyed)return
        val account=api.account()
        if(account.isBlank()){Toast.makeText(activity,"当前账号不可用",Toast.LENGTH_SHORT).show();return}
        fun dp(n:Int)=(n*activity.resources.displayMetrics.density).toInt()
        val root=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(4),dp(16),0)}
        val search=EditText(activity).apply{hint="搜索已加载的收藏标题或 ID";isSingleLine=true}
        val status=TextView(activity).apply{text="仅读本机收藏，不发起云端下载。文字／图片／网页／文件可选；语音／视频仅完整本地缓存的受限格式，发送时校验。";textSize=12f}
        val list=ListView(activity).apply{choiceMode=ListView.CHOICE_MODE_SINGLE}
        val more=Button(activity).apply{text="加载下一页（20条）";isAllCaps=false}
        root.addView(search);root.addView(status);root.addView(list,LinearLayout.LayoutParams(-1,dp(360)));root.addView(more)
        val dialog=AlertDialog.Builder(activity).setTitle("选择当前账号真实收藏")
            .setView(root).setNegativeButton("取消",null).setPositiveButton("使用此收藏",null).create()
        val items=LinkedHashMap<Long,PaymentFavoriteReply80.Item>()
        var visible=emptyList<PaymentFavoriteReply80.Item>()
        var selected:Long?=null
        var offset=0;var closed=false;var busy=false;var hasMore=true;var capped=false
        fun valid():Boolean {
            if(closed)return false
            if(activity.isFinishing||activity.isDestroyed||api.account()!=account){dialog.dismiss();return false}
            return true
        }
        fun render() {
            if(!valid())return
            val query=search.text.toString().trim()
            visible=items.values.filter{query.isEmpty()||it.title.contains(query,true)||it.localId.toString().contains(query)}
            list.adapter=ArrayAdapter(activity,android.R.layout.simple_list_item_single_choice,visible.map{
                "[${api.typeLabel(it.type)}] ${it.title}\n收藏 ID ${it.localId}"
            })
            val index=visible.indexOfFirst{it.localId==selected}
            if(index>=0)list.setItemChecked(index,true)
            more.isEnabled=!busy&&hasMore
            more.text=if(busy)"正在读取本机收藏…" else if(capped)"达到1000条本地读取上限" else if(hasMore)"加载下一页（20条）" else "当前本地前缀无更多记录"
            status.text="已加载 ${items.size} 条；仅搜索已加载内容，不代表全部收藏。"+
                if(capped)"已达1000条上限，未扫描全部；可在微信收藏页调整后重开。" else
                    "分页可能因收藏变化而移动；语音须缓存AMR，视频须缓存H264/AAC MP4且60秒内，未缓存就停止、不下载，小程序等仍不可选。"
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled=!busy&&selected!=null
        }
        fun load() {
            if(!valid()||busy||!hasMore)return
            busy=true;render()
            val pageOffset=offset
            try{io.execute {
                val result=runCatching{api.loadPage(account,pageOffset)}
                main.post {
                    if(!valid())return@post
                    busy=false
                    result.onSuccess {page->
                        page.items.forEach{items[it.localId]=it};offset=page.nextOffset;hasMore=page.hasMore;capped=page.limitReached
                    }.onFailure {
                        // No raw exception/SQL/favorite content is logged or shown.
                        Toast.makeText(activity,"本机收藏读取未完成，原配置未改变",Toast.LENGTH_LONG).show()
                    }
                    render()
                }
            }}catch(_:RuntimeException){busy=false;render();Toast.makeText(activity,"收藏读取繁忙，请稍后再试",Toast.LENGTH_SHORT).show()}
        }
        val watcher=object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){render()}
            override fun afterTextChanged(s:Editable?){}
        }
        search.addTextChangedListener(watcher)
        list.setOnItemClickListener {_,_,position,_->
            if(valid()) {
                val item=visible[position]
                if(!api.supported(item.type)){
                    Toast.makeText(activity,"该收藏类型暂未适配，未选择",Toast.LENGTH_SHORT).show();render()
                } else {selected=item.localId;render()}
            }
        }
        more.setOnClickListener{load()}
        dialog.setOnDismissListener{closed=true;items.clear();list.adapter=null;search.removeTextChangedListener(watcher)}
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if(!valid()||busy)return@setOnClickListener
                val value=selected?.let{items[it]}?:return@setOnClickListener
                if(!api.supported(value.type)||value.localId<=0L)return@setOnClickListener
                dialog.dismiss()
                if(api.account()==account&&!activity.isFinishing&&!activity.isDestroyed)onSelected(api.reference(account,value.localId))
            }
            load()
        }
        dialog.show()
    }
}
