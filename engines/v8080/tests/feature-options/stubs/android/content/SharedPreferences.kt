package android.content

/** JVM-only test surface; not included in the APK or claimed to emulate Android IPC. */
interface SharedPreferences {
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getString(key: String, default: String?): String?
    fun getInt(key: String, default: Int): Int
    fun getFloat(key: String, default: Float): Float
}
