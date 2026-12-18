package android.app

import android.content.Context
import android.content.pm.PackageManager

open class Application(
    override val packageName: String = "com.tencent.mm",
    override val packageManager: PackageManager = PackageManager(),
) : Context() {
    // Exact reflective target used by the production module; framework fake captures it.
    @Suppress("UNUSED_PARAMETER")
    fun attach(context: Context) = Unit
}
