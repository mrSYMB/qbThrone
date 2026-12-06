@file:Suppress("UnstableApiUsage")

import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("kotlin-android")
    id("com.google.devtools.ksp")
    id("kotlin-parcelize")
}

setupApp()

val generatedLicenseAssets = layout.buildDirectory.dir("generated/assets/rootLicense")
val generateRootLicenseAsset by tasks.registering(Copy::class) {
    from(rootProject.layout.projectDirectory.file("LICENSE"))
    into(generatedLicenseAssets)
}

val nativeTransportLock = rootProject.layout.projectDirectory.file("native-transports.lock.json")
val nativeLibsDir = layout.projectDirectory.dir("src/main/jniLibs")

/** Fails the build when a bundled carrier binary does not match its pinned SHA-256. */
val verifyNativeTransports by tasks.registering {
    inputs.file(nativeTransportLock)
    inputs.dir(nativeLibsDir)
    doLast {
        val lock = groovy.json.JsonSlurper().parse(nativeTransportLock.asFile) as Map<*, *>
        val artifacts = lock["artifacts"] as Map<*, *>
        val root = nativeLibsDir.asFile
        var checked = 0
        artifacts.forEach { (name, value) ->
            val files = (value as Map<*, *>)["files"] as Map<*, *>
            files.forEach { (path, expected) ->
                val file = File(root, path.toString())
                if (!file.isFile) throw GradleException("native-transports: $name is missing $path")
                val actual = MessageDigest.getInstance("SHA-256")
                    .digest(file.readBytes())
                    .joinToString("") { "%02x".format(it) }
                if (!actual.equals(expected.toString(), ignoreCase = true)) {
                    throw GradleException(
                        "native-transports: $path does not match the lock\n" +
                            "  expected $expected\n" +
                            "  actual   $actual",
                    )
                }
                checked++
            }
        }
        logger.lifecycle("native-transports: $checked files verified")
    }
}

android {
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
    }
    ksp {
        arg("room.incremental", "true")
        arg("room.schemaLocation", "$projectDir/schemas")
        arg("room.generateKotlin", "false")
    }
    bundle {
        language {
            enableSplit = false
        }
    }
    buildFeatures {
        buildConfig = true
        viewBinding = true
        aidl = true
    }
    namespace = "io.nekohasekai.sagernet"
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
    androidResources {
        generateLocaleConfig = true
    }
    sourceSets.named("main") {
        assets.srcDir(generatedLicenseAssets)
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(generateRootLicenseAsset, verifyNativeTransports)
}

dependencies {

    implementation(fileTree("libs"))

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.recyclerview:recyclerview:1.3.0")
    implementation("androidx.activity:activity-ktx:1.11.0")
    implementation("androidx.fragment:fragment-ktx:1.5.7")
    implementation("androidx.browser:browser:1.10.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.work:work-multiprocess:2.9.1")

    implementation("com.google.android.material:material:1.8.0")
    implementation("com.google.code.gson:gson:2.11.0")

    implementation("com.github.jenly1314:zxing-lite:2.1.1")
    // 0.24.x reworks the editor's rendering
    implementation("io.github.rosemoe:editor:0.23.7")

    implementation("com.squareup.okhttp3:okhttp:5.0.0-alpha.8")
    implementation("org.yaml:snakeyaml:1.30")
    implementation("com.github.daniel-stoneuk:material-about-library:3.2.0-rc01")
    implementation("com.jakewharton:process-phoenix:3.0.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")

    implementation("com.simplecityapps:recyclerview-fastscroll:2.0.1") {
        exclude(group = "androidx.recyclerview")
        exclude(group = "androidx.appcompat")
    }

    implementation("androidx.room:room-runtime:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
}
