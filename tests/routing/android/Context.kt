package android.content

import android.content.pm.PackageManager

interface SharedPreferences

open class Context {
    open val packageName: String = "com.tencent.mm"
    open val packageManager: PackageManager = PackageManager()
}
