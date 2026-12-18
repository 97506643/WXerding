package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.luckycry.blackearstud.payment.PaymentChatDirectory80
import java.lang.ref.WeakReference
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Explicit local directory selection. Persists actual friend/group IDs, never label IDs. */
internal object PaymentTargetPicker {
    private val main = Handler(Looper.getMainLooper())
    private val io = ThreadPoolExecutor(1,1,20,TimeUnit.SECONDS,ArrayBlockingQueue(4),
        { task -> Thread(task,"BlackEarStud-payment-picker").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }

    fun show(activity: Activity, directory: PaymentChatDirectory80, initial: List<String>,
             done: (List<Pair<String,String>>) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val account = directory.currentAccount()
        if (account.isBlank()) { Toast.makeText(activity,"请先登录微信",Toast.LENGTH_SHORT).show(); return }
        val owner = WeakReference(activity)
        Toast.makeText(activity,"正在读取本机好友和群聊…",Toast.LENGTH_SHORT).show()
        try { io.execute {
            val result = runCatching { directory.loadTargets() }
            val labelsAvailable = directory.labelsAvailable
            if (directory.currentAccount() != account) return@execute
            main.post {
                val current = owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@post
                if (directory.currentAccount() != account) return@post
                val targets = result.getOrNull()
                if (targets == null) {
                    Toast.makeText(current,"联系人读取未完成，未显示截断名单，请稍后重试",Toast.LENGTH_LONG).show()
                    return@post
                }
                showLoaded(current,targets,labelsAvailable,initial,{ directory.currentAccount() == account },done)
            }
        } } catch (_: RuntimeException) { Toast.makeText(activity,"联系人读取繁忙，请稍后重试",Toast.LENGTH_SHORT).show() }
    }

    private fun showLoaded(activity: Activity, targets: List<PaymentChatDirectory80.Target>,
                           labelsAvailable: Boolean, initial: List<String>, sameAccount: () -> Boolean,
                           done: (List<Pair<String,String>>) -> Unit) {
        val all=targets.distinctBy{it.id}
        val labels=all.associate{it.id to it.label}
        val selected=initial.filter{PaymentChatDirectory80.validId(it)}.toCollection(LinkedHashSet())
        val density=activity.resources.displayMetrics.density
        fun dp(v:Int)=(v*density+.5f).toInt()
        val dark=activity.resources.configuration.uiMode and 0x30==0x20
        val pageBackground=if(dark)0xff15161a.toInt() else 0xfff5f5f8.toInt()
        val surface=if(dark)0xff24252b.toInt() else Color.WHITE
        val ink=if(dark)0xfff3f3f6.toInt() else 0xff202126.toInt()
        val secondary=if(dark)0xffb5b6bf.toInt() else 0xff74757e.toInt()
        val accent=if(dark)0xff76a7ff.toInt() else 0xff345bd1.toInt()
        val line=if(dark)0xff383940.toInt() else 0xffe9e9ee.toInt()
        fun shape(color:Int,radius:Int=12)=GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
        fun ripple(color:Int)=RippleDrawable(ColorStateList.valueOf(if(dark)0x28ffffff else 0x16000000),shape(color),null)
        fun text(value:String,size:Float,color:Int=ink)=TextView(activity).apply{
            text=value;textSize=size;setTextColor(color);includeFontPadding=false
        }
        fun column()=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL}

        val dialog=Dialog(activity,if(dark)android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root=column().apply{setBackgroundColor(pageBackground)}
        val toolbar=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(6),dp(5),dp(12),dp(5));setBackgroundColor(surface)}
        val back=text("‹",32f).apply{gravity=Gravity.CENTER;contentDescription="取消选择";background=ripple(surface);isClickable=true;isFocusable=true}
        val title=column().apply{addView(text("选择好友或群聊",19f));addView(text("仅保存所选会话 ID",12f,secondary).apply{setPadding(0,dp(4),0,0)})}
        val chosenCount=text("0 已选",12f,accent).apply{gravity=Gravity.CENTER;minWidth=dp(62)}
        val confirm=text("确定",15f,accent).apply{gravity=Gravity.CENTER;minWidth=dp(54);minHeight=dp(48);background=ripple(surface);isClickable=true;isFocusable=true}
        toolbar.addView(back,LinearLayout.LayoutParams(dp(44),dp(48)))
        toolbar.addView(title,LinearLayout.LayoutParams(0,-2,1f))
        toolbar.addView(chosenCount);toolbar.addView(confirm);root.addView(toolbar)

        var type=0 // 0 all; 1 friends; 2 groups; 3 friends with selected local label.
        var selectedLabelId:String?=null
        var selectedLabelName:String?=null
        val availableLabels=all.asSequence().filter{!it.group}.flatMap{it.contactLabels.entries.asSequence()}
            .map{it.key to it.value}.distinctBy{it.first}.sortedBy{it.second}.toList()
        var visible=all
        var closed=false
        lateinit var refresh:()->Unit
        lateinit var valid:()->Boolean

        val filterRow=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL;setPadding(dp(16),dp(10),dp(16),dp(4))}
        val modeViews=mutableListOf<TextView>()
        val modeLabels=listOf("全部","好友","群聊","标签")
        fun styleMode(){modeViews.forEachIndexed{i,v->
            val active=i==type
            v.setTextColor(if(active)Color.WHITE else accent)
            v.background=shape(if(active)accent else if(dark)0xff303138.toInt() else 0xffe9edf8.toInt(),18)
        }}
        modeLabels.forEachIndexed{i,name->
            val chip=text(name,13f,accent).apply{gravity=Gravity.CENTER;minHeight=dp(38);isClickable=true;isFocusable=true}
            modeViews+=chip
            filterRow.addView(chip,LinearLayout.LayoutParams(0,dp(38),1f).apply{marginEnd=dp(6)})
            chip.setOnClickListener{
                if(!valid())return@setOnClickListener
                if(i==3&&(!labelsAvailable||availableLabels.isEmpty())){Toast.makeText(activity,"当前好友标签不可用",Toast.LENGTH_SHORT).show();return@setOnClickListener}
                type=i
                if(type!=3){selectedLabelId=null;selectedLabelName=null}
                styleMode();refresh()
            }
        }
        root.addView(filterRow)
        val searchRow=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),dp(5),dp(16),dp(4))}
        val search=EditText(activity).apply{
            hint="搜索昵称、备注、微信 ID 或标签";isSingleLine=true;textSize=14f;setTextColor(ink);setHintTextColor(secondary)
            background=shape(surface,12);setPadding(dp(13),0,dp(13),0);minHeight=dp(46)
        }
        val clearSearch=text("×",23f,secondary).apply{gravity=Gravity.CENTER;minWidth=dp(40);minHeight=dp(44);contentDescription="清除搜索";isClickable=true}
        searchRow.addView(search,LinearLayout.LayoutParams(0,dp(46),1f));searchRow.addView(clearSearch);root.addView(searchRow)
        clearSearch.setOnClickListener{if(search.text.isNotEmpty())search.text.clear()}

        val labelRow=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(18),dp(2),dp(18),dp(4));visibility=View.GONE}
        val labelButton=text("选择好友标签　›",13f,accent).apply{gravity=Gravity.CENTER_VERTICAL;minHeight=dp(38);isClickable=true;isFocusable=true}
        labelRow.addView(labelButton);root.addView(labelRow)

        val list=ListView(activity).apply{dividerHeight=dp(1);divider=android.graphics.drawable.ColorDrawable(line);choiceMode=ListView.CHOICE_MODE_NONE;cacheColorHint=Color.TRANSPARENT;setBackgroundColor(pageBackground);isVerticalScrollBarEnabled=false}
        val adapter=object:BaseAdapter(){
            override fun getCount()=visible.size
            override fun getItem(position:Int)=visible[position]
            override fun getItemId(position:Int)=position.toLong()
            override fun getView(position:Int,convertView:View?,parent:ViewGroup?):View{
                val target=visible[position]
                val isSelected=target.id in selected
                val row=convertView as? LinearLayout ?: LinearLayout(activity).apply{
                    orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),dp(9),dp(16),dp(9));minimumHeight=dp(64);isClickable=true;isFocusable=true
                    addView(column().apply{
                        addView(text("",15f).apply{tag="target-title";maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END})
                        addView(text("",12f,secondary).apply{tag="target-detail";maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(0,dp(4),0,0)})
                    },LinearLayout.LayoutParams(0,-2,1f))
                    addView(text("",15f).apply{tag="target-check";gravity=Gravity.CENTER;minWidth=dp(28);minHeight=dp(28)})
                }
                row.findViewWithTag<TextView>("target-title").text=(if(target.group)"群聊" else "好友")+"　"+target.label
                row.findViewWithTag<TextView>("target-detail").text=target.id+(if(target.contactLabels.isEmpty())"" else "　·　"+target.contactLabels.values.distinct().joinToString("、"))
                row.findViewWithTag<TextView>("target-check").apply{ text=if(isSelected)"✓" else "○";setTextColor(if(isSelected)accent else secondary);contentDescription=if(isSelected)"已选择" else "未选择" }
                row.setBackgroundColor(if(isSelected&&dark)0xff292d38.toInt() else if(isSelected)0xfff1f4fb.toInt() else surface)
                row.contentDescription="${if(target.group)"群聊" else "好友"} ${target.label}，${if(isSelected)"已选择" else "未选择"}"
                row.setOnClickListener{if(valid()){if(!selected.remove(target.id))selected.add(target.id);refresh()}}
                return row
            }
        }
        list.adapter=adapter
        val count=text("",12f,secondary).apply{gravity=Gravity.CENTER_VERTICAL;setPadding(dp(18),dp(4),dp(18),dp(4));minHeight=dp(34)}
        val listArea=column().apply{addView(count);addView(list,LinearLayout.LayoutParams(-1,0,1f))}
        root.addView(listArea,LinearLayout.LayoutParams(-1,0,1f))
        val footer=column().apply{setBackgroundColor(surface);setPadding(dp(14),dp(7),dp(14),dp(8))}
        val bulk=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL;setPadding(0,dp(5),0,0)}
        fun bulkAction(title:String,action:()->Unit,weight:Float=1f){
            val chip=text(title,12f,accent).apply{gravity=Gravity.CENTER;minHeight=dp(40);background=ripple(pageBackground);isClickable=true;isFocusable=true}
            chip.setOnClickListener{if(valid())action()}
            bulk.addView(chip,LinearLayout.LayoutParams(0,dp(40),weight).apply{marginEnd=dp(6)})
        }
        bulkAction("全选当前",{selected.addAll(visible.map{it.id});refresh()})
        bulkAction("取消当前",{selected.removeAll(visible.map{it.id}.toSet());refresh()})
        bulkAction("清空已选",{selected.clear();refresh()},.82f)
        footer.addView(bulk);root.addView(footer)

        valid={
            if(closed) false
            else if(activity.isFinishing||activity.isDestroyed||!sameAccount()){dialog.dismiss();false}
            else true
        }
        refresh={
            if(valid()) {
                val query=search.text.toString().trim()
                visible=all.filter{(type==0||(type==2)==it.group)&&
                    (selectedLabelId?.let{id->!it.group&&id in it.contactLabels}?:true)&&
                    (query.isEmpty()||it.label.contains(query,true)||it.id.contains(query,true)||it.contactLabels.values.any{name->name.contains(query,true)})}
                count.text="已选 ${selected.size} 项　·　显示 ${visible.size} 项"
                if(type==3){labelRow.visibility=View.VISIBLE;labelButton.text=selectedLabelName?.let{"标签：$it　›"}?:"选择好友标签　›"}else labelRow.visibility=View.GONE
                adapter.notifyDataSetChanged()
            }
        }
        labelButton.setOnClickListener{
            if(!valid()||availableLabels.isEmpty())return@setOnClickListener
            val options=availableLabels.map{it.second}.toTypedArray()
            val current=availableLabels.indexOfFirst{it.first==selectedLabelId}.let{if(it<0)0 else it}
            AlertDialog.Builder(activity).setTitle("选择好友标签").setSingleChoiceItems(options,current){d,index->
                selectedLabelId=availableLabels[index].first;selectedLabelName=availableLabels[index].second;type=3;styleMode();d.dismiss();refresh()
            }.setNegativeButton("取消",null).show()
        }
        val watcher=object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()}
            override fun afterTextChanged(s:Editable?){}
        }
        search.addTextChangedListener(watcher)
        var finalCallbackCalled=false
        back.setOnClickListener{if(valid())dialog.dismiss()}
        confirm.setOnClickListener{
            if(valid()&&!finalCallbackCalled){
                val result=selected.map{it to (labels[it]?:it)}
                finalCallbackCalled=true;closed=true;dialog.dismiss();if(sameAccount())done(result)
            }
        }
        dialog.setOnKeyListener{_,code,event->if(code==KeyEvent.KEYCODE_BACK){if(event.action==KeyEvent.ACTION_UP)back.performClick();true}else false}
        dialog.setOnDismissListener{closed=true;search.removeTextChangedListener(watcher);list.adapter=null;list.setOnItemClickListener(null)}
        styleMode();dialog.show()
        dialog.window?.apply{
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawableResource(android.R.color.transparent)
            if(Build.VERSION.SDK_INT>=30)setDecorFitsSystemWindows(true)
            statusBarColor=surface;navigationBarColor=surface;setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            @Suppress("DEPRECATION")
            decorView.systemUiVisibility=if(dark)0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        refresh()
    }
}
