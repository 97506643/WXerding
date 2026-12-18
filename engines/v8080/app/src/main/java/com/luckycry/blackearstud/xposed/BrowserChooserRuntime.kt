package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ResolveInfo
import android.os.Looper
import android.view.View
import com.luckycry.blackearstud.config.WebMenuOptions
import com.luckycry.blackearstud.core.BrowserChooserOrder
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap

/** Fixed8.0.80 BrowserChooseUI grid, distinct from the WebView horizontal external-app row.
 * Changes only a cloned display list. Native binder captures the same p55.x model/ResolveInfo in
 * t55.d; click/permission/launch and native controller/preferred-browser order are never changed.
 * install is called only for the existing explicit JD-first startup preference.
 */
internal class BrowserChooserRuntime(private val api: XposedInterface,
    private val report: (String, Throwable?) -> Unit) {
    private var installed = false
    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val viewType=loader.loadClass("com.tencent.mm.plugin.webview.ui.tools.browser.view.BrowserChooseDialogView")
        val ownerType=loader.loadClass("com.tencent.mm.plugin.webview.ui.tools.browser.BrowserChooseUI")
        val adapterType=loader.loadClass("t55.e")
        val modelType=loader.loadClass("p55.x")
        val callbackType=loader.loadClass("p55.d")
        val callbackInterface=loader.loadClass("q55.a")
        val controllerType=loader.loadClass("p55.p")
        val ownerInterface=loader.loadClass("r55.a")
        check(View::class.java.isAssignableFrom(viewType)&&Activity::class.java.isAssignableFrom(ownerType))
        fun field(type:Class<*>,name:String,expected:Class<*>)=type.getDeclaredField(name).apply {
            check(this.type==expected&&!Modifier.isStatic(modifiers));isAccessible=true
        }
        val adapter=field(viewType,"i",adapterType)
        val adapterOwner=field(adapterType,"f",viewType)
        val adapterRows=field(adapterType,"e",ArrayList::class.java)
        val callback=field(viewType,"n",callbackInterface)
        val callbackController=field(callbackType,"a",controllerType)
        val controllerOwner=field(controllerType,"a",ownerInterface)
        val controllerRows=field(controllerType,"c",List::class.java)
        val kind=field(modelType,"a",Int::class.javaPrimitiveType!!)
        val resolve=field(modelType,"b",ResolveInfo::class.java)
        val label=field(modelType,"d",String::class.java)
        val setter=viewType.getDeclaredMethod("setBrowserList",List::class.java).apply {
            check(returnType==Void.TYPE&&!Modifier.isStatic(modifiers));isAccessible=true
        }
        api.hook(setter).setId("blackearstud.browser_chooser.jd_first").intercept { chain ->
            // Catch read-only validation only, never retry an original setter that has thrown.
            val replacement=try {
                if(Looper.myLooper()!==Looper.getMainLooper())null else {
                    val view=chain.thisObject as? View
                    val rows=chain.args.singleOrNull() as? List<*>
                    val owner=view?.let{activity(it.context)}
                    if(view==null||view.javaClass!==viewType||owner==null||owner.javaClass!==ownerType||
                        owner.isFinishing||owner.isDestroyed||rows==null||rows.size !in 1..128) null
                    else {
                        @Suppress("DEPRECATION")
                        val target=owner.intent?.getParcelableExtra("targetintent") as? Intent
                        val uri=target?.data
                        val nativeAdapter=adapter.get(view)
                        val nativeCallback=callback.get(view)
                        if(target?.action!=Intent.ACTION_VIEW||uri?.scheme !in setOf("http","https")||uri?.host.isNullOrBlank()||
                            nativeAdapter?.javaClass!==adapterType||adapterOwner.get(nativeAdapter)!==view||
                            (adapterRows.get(nativeAdapter) as? List<*>)?.isNotEmpty()!=false||
                            nativeCallback?.javaClass!==callbackType) null
                        else {
                            val controller=callbackController.get(nativeCallback)
                            val source=controllerRows.get(controller) as? List<*>
                            if(controller?.javaClass!==controllerType||controllerOwner.get(controller)!==owner||
                                source==null||source.size!=rows.size||rows.indices.any{rows[it]!==source[it]})null
                            else {
                                val identities=Collections.newSetFromMap(IdentityHashMap<Any,Boolean>())
                                val models=ArrayList<Any>(rows.size)
                                val packages=IdentityHashMap<Any,String>()
                                var valid=true
                                for(row in rows) {
                                    if(row==null||row.javaClass!==modelType||!identities.add(row)||kind.getInt(row)!=1){valid=false;break}
                                    val info=resolve.get(row) as? ResolveInfo
                                    val activityInfo=info?.activityInfo
                                    val title=label.get(row) as? String
                                    if(activityInfo?.packageName.isNullOrBlank()||activityInfo?.name.isNullOrBlank()||title.isNullOrBlank()) {valid=false;break}
                                    models.add(row);packages[row]=activityInfo!!.packageName
                                }
                                if(!valid)null else BrowserChooserOrder.promoteUniqueJdFirst(models) {
                                    packages[it] == WebMenuOptions.JD_PACKAGE
                                }
                            }
                        }
                    }
                }
            }catch(error:Exception){runCatching{report("browser_chooser.validation_failed",IllegalStateException(error.javaClass.name))};null}
            if(replacement==null)chain.proceed() else chain.proceed(arrayOf<Any?>(replacement))
        }
        installed=true
    }
    private fun activity(context:Context):Activity? {
        var current:Context?=context
        repeat(12){val value=current;if(value is Activity)return value;current=(value as? ContextWrapper)?.baseContext}
        return null
    }
}
