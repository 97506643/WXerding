plugins {
    id("com.android.application")
}

android {
    namespace = "com.luckycry.blackearstud"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.luckycry.blackearstud"
        minSdk = 26
        targetSdk = 35
        versionCode = 60
        versionName = "0.6.13-rc30-8081"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources { merges += "META-INF/xposed/*" }
    }
    // preBuild explicitly depends on dexWechatEntry below. The SourceSet DSL
    // takes a path string; do not pass Providers or disable AGP9's safety checks.
    sourceSets.getByName("main").assets.directories.add(
        layout.buildDirectory.dir("generated/hostEntryAssets").get().asFile.absolutePath
    )
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}

// Compile a single native WeChat row against ABI-only host stubs. The stubs
// never enter app dependencies, the entry JAR, or the shipped DEX.
val compileWechatEntry = tasks.register<JavaCompile>("compileWechatEntry") {
    source(fileTree(rootProject.file("tools/wechat-entry")) { include("**/*.java") })
    classpath = files(androidComponents.sdkComponents.bootClasspath)
    destinationDirectory.set(layout.buildDirectory.dir("intermediates/wechatEntry/classes"))
    sourceCompatibility = "1.8"
    targetCompatibility = "1.8"
    options.encoding = "UTF-8"
}
val wechatEntryJar = tasks.register<Jar>("wechatEntryJar") {
    dependsOn(compileWechatEntry)
    from(compileWechatEntry.flatMap { it.destinationDirectory }) {
        include("com/luckycry/blackearstud/host/BlackEarStudEntry.class")
    }
    destinationDirectory.set(layout.buildDirectory.dir("intermediates/wechatEntry"))
    archiveFileName.set("entry-only.jar")
}
val wechatStubJar = tasks.register<Jar>("wechatStubJar") {
    dependsOn(compileWechatEntry)
    from(compileWechatEntry.flatMap { it.destinationDirectory }) {
        exclude("com/luckycry/blackearstud/host/**")
    }
    destinationDirectory.set(layout.buildDirectory.dir("intermediates/wechatEntry"))
    archiveFileName.set("compile-only-stubs.jar")
}
val dexWechatEntry = tasks.register<JavaExec>("dexWechatEntry") {
    dependsOn(wechatEntryJar, wechatStubJar)
    mainClass.set("com.android.tools.r8.D8")
    val buildToolsVersion = android.buildToolsVersion
    classpath = files(androidComponents.sdkComponents.sdkDirectory.map { dir ->
        File(dir.asFile, "build-tools/$buildToolsVersion/lib/d8.jar")
    })
    val output = layout.buildDirectory.dir("generated/hostEntryAssets/wechat-entry")
    inputs.file(wechatEntryJar.flatMap { it.archiveFile })
    inputs.file(wechatStubJar.flatMap { it.archiveFile })
    outputs.dir(output)
    doFirst {
        output.get().asFile.mkdirs()
        args = listOf("--release", "--min-api", "26", "--lib",
            androidComponents.sdkComponents.bootClasspath.get().first().asFile.absolutePath,
            "--classpath", wechatStubJar.get().archiveFile.get().asFile.absolutePath,
            "--output", output.get().asFile.absolutePath,
            wechatEntryJar.get().archiveFile.get().asFile.absolutePath)
    }
}
tasks.named("preBuild") { dependsOn(dexWechatEntry) }
