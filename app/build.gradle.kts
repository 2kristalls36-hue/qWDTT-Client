import java.util.Properties
import org.gradle.api.tasks.Exec

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    val targetAbis = providers.gradleProperty("targetAbis")
        .orNull
        ?.split(',')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.ifEmpty { null }
        ?: listOf("arm64-v8a", "armeabi-v7a", "x86_64")

    namespace = "com.wdtt.client"   
    compileSdk = 35
    
    defaultConfig {
        applicationId = "net.qwdttclient.app"
        // Android 8.0+: one API newer than 26 was used (process name), now version-guarded.
        minSdk = 26
        targetSdk = 35
        // Minutes since 2020-01-01: grows with every build, local or CI,
        // so a newer APK always installs over an older one.
        val buildMinute = ((System.currentTimeMillis() - 1_577_836_800_000L) / 60_000L).toInt()
        versionCode = buildMinute
        // Release version. The release workflow checks that the tag (v1.0.0) matches it;
        // the in-app update check compares it with the latest GitHub release.
        versionName = "1.6.2"
        // -Pbeta=true: a test build, «1.4.0b». The in-app update check takes it for older
        // than the release 1.4.0 and offers the release over it. Whether one APK installs
        // over another is decided by versionCode above, not by this name.
        val beta = providers.gradleProperty("beta").orNull.toBoolean()
        if (beta) versionName = versionName + "b"
        // Test builds also write to the journal how smooth each scroll of the long lists was.
        buildConfigField("boolean", "BETA", beta.toString())

        // -PlogcatMirror=true: test builds copy the journal to logcat (tag qWDTT),
        // so a phone on USB can be checked with adb. Off in published builds.
        val logcatMirror = providers.gradleProperty("logcatMirror").orNull.toBoolean()
        buildConfigField("boolean", "LOGCAT_MIRROR", logcatMirror.toString())
        // -PfestivePreview=true: the New Year decoration on any date (preview builds only).
        val festivePreview = providers.gradleProperty("festivePreview").orNull.toBoolean()
        buildConfigField("boolean", "FESTIVE_PREVIEW", festivePreview.toString())

        // The key that lets the app send reports to the private repository of the reports, from
        // local.properties or the environment (the release workflow writes it from a secret).
        // Without it the build has no reports: nothing of them is shown.
        val localProperties = Properties().apply {
            rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
        }
        val reportsToken = (localProperties.getProperty("REPORTS_TOKEN") ?: System.getenv("REPORTS_TOKEN") ?: "").trim()
        require(reportsToken.isEmpty() || reportsToken.matches(Regex("[A-Za-z0-9_]+"))) { "REPORTS_TOKEN is not a GitHub token" }
        buildConfigField("String", "REPORTS_TOKEN", "\"$reportsToken\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

    }

    splits {
        abi {
            isEnable = true
            reset()
            include(*targetAbis.toTypedArray())
            isUniversalApk = targetAbis.size > 1
        }
    }

    // Release key comes from local.properties or the environment (CI secrets), never from
    // the repository. Without it a release build falls back to the debug key, so local
    // builds work but do not install over published releases.
    val signingProps = Properties().apply {
        val f = rootProject.file("local.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    fun signingValue(name: String): String? =
        signingProps.getProperty(name)?.takeIf { it.isNotBlank() } ?: System.getenv(name)?.takeIf { it.isNotBlank() }
    val releaseKeystore = signingValue("KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = signingValue("KEYSTORE_PASSWORD")
                keyAlias = signingValue("KEY_ALIAS")
                keyPassword = signingValue("KEY_PASSWORD")
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (releaseKeystore != null) signingConfigs.getByName("release")
                else signingConfigs.getByName("debug")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/INDEX.LIST"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Screenshot tests hold whole-screen bitmaps: the default 512 MB ran out on CI (1.5.0).
            it.maxHeapSize = "3g"
            // Classes side by side on a machine with room for it: -PtestForks=3.
            it.maxParallelForks = providers.gradleProperty("testForks").orNull?.toInt() ?: 1
            // Each process is replaced now and then: the pictures' memory outside the heap only grows.
            // One process for the whole suite outgrew the CI runner, which was then shut down.
            it.setForkEvery(10)
            // The runner's log is all there is of a failure there: the message and the whole trace.
            it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
            it.systemProperty("roborazzi.test.record", "true")
            // AppUpdate.NO_AUTO_CHECK: no update check against GitHub from the app's own start.
            it.systemProperty("qwdtt.noAutoUpdateCheck", "true")
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/")
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        getByName("main") {
            jniLibs.setSrcDirs(listOf("src/main/jniLibs"))
            // «Что нового»: the description of this version (copyWhatsNew below).
            assets.srcDir(layout.buildDirectory.dir("generated/whatsNew").get().asFile)
        }
    }
}

// docs/releases/v<versionName>.md goes into the app as release_notes.md (a test build
// 1.4.0b takes v1.4.0.md); without that file the app has nothing to show in «Что нового».
val copyWhatsNew = tasks.register<Sync>("copyWhatsNew") {
    val version = android.defaultConfig.versionName?.removeSuffix("b")
    from(rootDir.resolve("docs/releases")) {
        include("v$version.md")
        rename { "release_notes.md" }
    }
    into(layout.buildDirectory.dir("generated/whatsNew"))
}

tasks.register<Exec>("buildNativeLibs") {
    group = "build"
    description = "Build Go client binaries for Android ABIs and copy them into app/src/main/jniLibs"
    workingDir = rootDir
    commandLine("bash", rootDir.resolve("scripts/build-native-libs.sh").absolutePath)
    environment(
        "TARGET_ABIS",
        providers.gradleProperty("targetAbis").orNull?.replace(',', ' ')
            ?: "arm64-v8a armeabi-v7a x86_64",
    )
}

tasks.named("preBuild").configure {
    dependsOn("buildNativeLibs")
    dependsOn(copyWhatsNew)
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    constraints {
        // The QR scanner brings in Fragment 1.0, which predates the Activity Result API.
        implementation("androidx.fragment:fragment:1.8.5")
    }
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.39.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.39.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test.espresso:espresso-core:3.6.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
