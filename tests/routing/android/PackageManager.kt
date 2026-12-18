package android.content.pm

class PackageInfo(
    var versionName: String? = "8.0.80",
    var versionCode: Int = 3220,
    var longVersionCode: Long = 3220L,
)

open class PackageManager(val info: PackageInfo = PackageInfo()) {
    val reads = mutableListOf<Pair<String, Int>>()
    var failure: Throwable? = null
    open fun getPackageInfo(packageName: String, flags: Int): PackageInfo {
        reads += packageName to flags
        failure?.let { throw it }
        return info
    }
}
