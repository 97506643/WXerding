package android.os

object Build {
    var SUPPORTED_ABIS: Array<String> = arrayOf("arm64-v8a")
    object VERSION { var SDK_INT: Int = 37 }
}

object Process {
    var bit64 = true
    fun is64Bit(): Boolean = bit64
}
