package android.os

/** JVM-only typed map substitute. Deliberately keeps primitive types distinct. */
class Bundle {
    private val values = mutableMapOf<String, Any?>()
    fun putBoolean(key: String, value: Boolean) { values[key] = value }
    fun putString(key: String, value: String?) { values[key] = value }
    fun putFloat(key: String, value: Float) { values[key] = value }
    fun putInt(key: String, value: Int) { values[key] = value }
    fun putDouble(key: String, value: Double) { values[key] = value }
    fun putLong(key: String, value: Long) { values[key] = value }
    fun containsKey(key: String): Boolean = values.containsKey(key)
    fun get(key: String): Any? = values[key]
    fun keySet(): Set<String> = values.keys.toSet()
}
