import java.time.Instant

plugins {
    id("com.android.application")
}

val testPackage = providers.gradleProperty("blackearTestPackage").orNull == "true"
val buildTimeUtc = providers.environmentVariable("SOURCE_DATE_EPOCH").orNull
    ?.let { Instant.ofEpochSecond(it.toLong()) } ?: Instant.now()
val generatedEngines = layout.buildDirectory.dir("generated/source/engines")
val generateEngines = tasks.register<Exec>("generateEngines") {
    inputs.file(rootProject.file("tools/generate-engines.py"))
    inputs.file(rootProject.file("engines/BASELINES.json"))
    inputs.files(rootProject.fileTree("overlays") { include("**/*") })
    inputs.file(project.file("build.gradle.kts"))
    for (host in listOf("v8080", "v8081")) {
        inputs.files(rootProject.fileTree("engines/$host") { include("**/*") })
    }
    outputs.dir(generatedEngines)
    commandLine("python3", rootProject.file("tools/generate-engines.py").absolutePath,
        "--output", generatedEngines.get().asFile.absolutePath)
}

android {
    namespace = "com.luckycry.blackearstud"
    buildFeatures { buildConfig = true }
    compileSdk = 37
    defaultConfig {
        applicationId = if (testPackage) "com.luckycry.blackearstud.test" else "com.luckycry.blackearstud"
        minSdk = 26
        targetSdk = 35
        versionCode = 83
        versionName = "2.0.10"
        buildConfigField("String", "BUILD_TIME_UTC", "\"$buildTimeUtc\"")
        manifestPlaceholders["appLabel"] = if (testPackage) "黑耳钉测试版" else "黑耳钉"
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    signingConfigs {
        if (testPackage) {
            create("blackearTest") {
                storeFile = rootProject.file("test-signing.keystore")
                storePassword = providers.environmentVariable("BLACK_EAR_TEST_STORE_PASSWORD").orNull
                keyAlias = "blackearstud-test"
                keyPassword = providers.environmentVariable("BLACK_EAR_TEST_KEY_PASSWORD").orNull ?: storePassword
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }
    buildTypes {
        debug {
            if (testPackage) signingConfig = signingConfigs.getByName("blackearTest")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    packaging {
        resources { merges += "META-INF/xposed/*" }
        jniLibs { useLegacyPackaging = true }
    }
    sourceSets.getByName("main").java.directories.add(generatedEngines.get().asFile.absolutePath)
    sourceSets.getByName("main").kotlin.directories.add(generatedEngines.get().asFile.absolutePath)
    sourceSets.getByName("main").assets.directories.add(
        layout.buildDirectory.dir("generated/hostEntryAssets").get().asFile.absolutePath
    )
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) } }

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.jakewharton.android.repackaged:dalvik-dx:16.0.1")
}

// Keep framework callbacks in the sole root module. Compile both reviewed engines
// under different namespaces; originals and their META-INF entries are never compiled.
tasks.configureEach {
    if (name.startsWith("compile") && (name.endsWith("Kotlin") || name.endsWith("JavaWithJavac"))) {
        dependsOn(generateEngines)
    }
}
tasks.named("preBuild") { dependsOn(generateEngines) }

// Independently compile each host's own ABI row. Program inputs contain only our
// row; all Android/host stubs remain compile-only and D8 classpath-only.
for (host in listOf("v8080", "v8081")) {
    val suffix = host.replaceFirstChar { it.uppercaseChar() }
    val compileEntry = tasks.register<JavaCompile>("compileWechatEntry$suffix") {
        dependsOn(generateEngines)
        source(fileTree(rootProject.file("engines/$host/tools/wechat-entry")) { include("**/*.java") })
        classpath = files(androidComponents.sdkComponents.bootClasspath)
        destinationDirectory.set(layout.buildDirectory.dir("intermediates/wechatEntry/$host/classes"))
        sourceCompatibility = "1.8"
        targetCompatibility = "1.8"
        options.encoding = "UTF-8"
    }
    val entryJar = tasks.register<Jar>("wechatEntryJar$suffix") {
        dependsOn(compileEntry)
        from(compileEntry.flatMap { it.destinationDirectory }) {
            include("com/luckycry/blackearstud/host/BlackEarStudEntry.class")
        }
        destinationDirectory.set(layout.buildDirectory.dir("intermediates/wechatEntry/$host"))
        archiveFileName.set("entry-only.jar")
    }
    val stubJar = tasks.register<Jar>("wechatStubJar$suffix") {
        dependsOn(compileEntry)
        from(compileEntry.flatMap { it.destinationDirectory }) {
            exclude("com/luckycry/blackearstud/host/**")
        }
        destinationDirectory.set(layout.buildDirectory.dir("intermediates/wechatEntry/$host"))
        archiveFileName.set("compile-only-stubs.jar")
    }
    val dexEntry = tasks.register<JavaExec>("dexWechatEntry$suffix") {
        dependsOn(entryJar, stubJar)
        mainClass.set("com.android.tools.r8.D8")
        val buildToolsVersion = android.buildToolsVersion
        classpath = files(androidComponents.sdkComponents.sdkDirectory.map { dir ->
            File(dir.asFile, "build-tools/$buildToolsVersion/lib/d8.jar")
        })
        val output = layout.buildDirectory.dir("generated/hostEntryAssets/wechat-entry/$host")
        inputs.file(entryJar.flatMap { it.archiveFile })
        inputs.file(stubJar.flatMap { it.archiveFile })
        outputs.dir(output)
        doFirst {
            output.get().asFile.mkdirs()
            args = listOf("--release", "--min-api", "26", "--lib",
                androidComponents.sdkComponents.bootClasspath.get().first().asFile.absolutePath,
                "--classpath", stubJar.get().archiveFile.get().asFile.absolutePath,
                "--output", output.get().asFile.absolutePath,
                entryJar.get().archiveFile.get().asFile.absolutePath)
        }
    }
    tasks.named("preBuild") { dependsOn(dexEntry) }
}
