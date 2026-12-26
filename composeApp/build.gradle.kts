import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val fxPlatform: String = System.getProperty("os.name").lowercase().let {
    when {
        it.contains("win") -> "win"
        it.contains("mac") -> if (System.getProperty("os.arch") == "aarch64") "mac-aarch64" else "mac"
        else -> "linux"
    }
}

val appVersion: String = Regex("VERSION = \"(.+?)\"")
    .find(file("src/commonMain/kotlin/app/nocturne/BuildInfo.kt").readText())!!.groupValues[1]
// 1.10.6 -> 110060, hotfix 1.10.6.1 -> 110061
val appVersionCode: Int = appVersion.split(".").map { it.toInt() }.let { v -> v[0] * 100000 + v[1] * 1000 + v[2] * 10 + v.getOrElse(3) { 0 } }
// installers only take MAJOR.MINOR.BUILD
val packageVer: String = appVersion.split(".").take(3).joinToString(".")

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    jvm("desktop") {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    compilerOptions {
        freeCompilerArgs.addAll(
            "-Xexpect-actual-classes",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=kotlin.io.encoding.ExperimentalEncodingApi",
            "-opt-in=kotlinx.coroutines.FlowPreview",
        )
    }

    sourceSets {
        val desktopMain by getting
        val desktopTest by getting {
            // the Android Ed25519 check, tested here too
            kotlin.srcDir("src/jvmBc/kotlin")
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.bouncycastle)
            }
        }

        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.material3)
            implementation(libs.compose.icons)
            implementation(libs.coroutines.core)
            implementation(libs.serialization.json)
            implementation(libs.ktor.core)
            implementation(libs.ktor.negotiation)
            implementation(libs.ktor.json)
            implementation(libs.coil.compose)
            implementation(libs.materialkolor)
            implementation("dev.chrisbanes.haze:haze:1.6.10")
            implementation("io.github.kyant0:backdrop:2.0.0")
        }

        androidMain {
            kotlin.srcDir("src/jvmShared/kotlin")
            kotlin.srcDir("src/jvmBc/kotlin")
            dependencies {
                implementation(libs.coroutines.android)
                // Ed25519 for update signatures (Android has it only from API 33)
                implementation(libs.bouncycastle)
                implementation(libs.ktor.okhttp)
                implementation(libs.coil.okhttp)
                implementation(libs.okhttp)
                implementation(libs.newpipe)
                implementation(libs.activity.compose)
                // installs Compose's bundled baseline profiles on sideloaded APKs (faster cold start and scrolling)
                implementation("androidx.profileinstaller:profileinstaller:1.4.1")
                implementation(libs.core.ktx)
                implementation(libs.media3.exoplayer)
                implementation(libs.media3.hls)
                implementation(libs.media3.session)
                implementation(libs.media3.datasource)
                implementation(libs.media3.ui)
                implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
                implementation("androidx.fragment:fragment-ktx:1.8.9")
            }
        }

        // Robolectric tests for the Android side (testDebugUnitTest)
        val androidUnitTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.junit)
                implementation(libs.robolectric)
                implementation(libs.androidx.test.core)
            }
        }

        iosMain.dependencies {
            implementation("io.ktor:ktor-client-darwin:${libs.versions.ktor.get()}")
            implementation("io.coil-kt.coil3:coil-network-ktor3:${libs.versions.coil.get()}")
        }

        desktopMain.kotlin.srcDir("src/jvmShared/kotlin")
        desktopMain.resources.srcDir("fontpack")
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.coroutines.swing)
            implementation(libs.ktor.okhttp)
            implementation(libs.coil.okhttp)
            implementation(libs.okhttp)
            implementation(libs.newpipe)
            implementation(libs.vlcj)
            implementation(libs.jna)
            implementation(libs.jna.platform)
            implementation("com.google.zxing:core:3.5.3")
            // offline speech-to-text for radio and podcasts
            implementation("io.github.givimad:whisper-jni:1.7.1")
            // MPRIS (media keys / panel controls) on Linux
            implementation("com.github.hypfvieh:dbus-java-core:5.2.2")
            implementation("com.github.hypfvieh:dbus-java-transport-native-unixsocket:5.2.2")
            listOf("base", "graphics", "controls", "media", "web", "swing").forEach {
                implementation("org.openjfx:javafx-$it:${libs.versions.javafx.get()}:$fxPlatform")
            }
        }
    }
}

android {
    namespace = "app.nocturne"
    sourceSets["main"].assets.srcDir("fontpack")
    compileSdk = 37

    defaultConfig {
        applicationId = "app.nocturne"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
    }

    packaging {
        resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/INDEX.LIST", "META-INF/DEPENDENCIES") }
    }

    signingConfigs {
        create("release") {
            val ks = System.getenv("NOCTURNE_KEYSTORE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("NOCTURNE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("NOCTURNE_KEY_ALIAS")
                keyPassword = System.getenv("NOCTURNE_KEY_PASSWORD")
            } else {
                storeFile = file("nocturne-release.jks")
                storePassword = "nocturne"
                keyAlias = "nocturne"
                keyPassword = "nocturne"
            }
        }
    }

    buildTypes {
        getByName("release") {
            // R8 drops the unused Material icons (most of the APK); see proguard-icons.pro
            isMinifyEnabled = true
            proguardFiles("proguard-icons.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        getByName("debug") {
            applicationIdSuffix = ".debug"
        }
    }

    testOptions {
        // Robolectric needs the merged resources (Media3's notification strings and icons)
        unitTests.isIncludeAndroidResources = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar)
}

// Robolectric's Android jar comes through Gradle (cached, retried) instead of its own
// downloader, which Maven Central answers with 429s often enough to flake.
val robolectricAndroidAll: Configuration by configurations.creating { isTransitive = false }
dependencies { robolectricAndroidAll(libs.robolectric.android.all) }
val robolectricJars = tasks.register<Sync>("robolectricJars") {
    from(robolectricAndroidAll)
    into(layout.buildDirectory.dir("robolectric-jars"))
}
tasks.withType<Test>().matching { it.name.endsWith("UnitTest") }.configureEach {
    dependsOn(robolectricJars)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricJars.get().destinationDir.absolutePath)
}

compose.desktop {
    application {
        mainClass = "app.nocturne.MainKt"
        // lean heap: live data is ~30-80 MB, G1 hands the rest back to the OS while idle
        jvmArgs += listOf(
            "-Dfile.encoding=UTF-8",
            "-Xms48m", "-Xmx512m",
            "-XX:+UseG1GC", "-XX:G1PeriodicGCInterval=15000", "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=20",
            "-XX:+UseStringDeduplication", "-XX:ReservedCodeCacheSize=96m",
        )

        // release image: ProGuard drops the unused Material icons (~35 MB); see proguard-icons.pro
        buildTypes.release.proguard {
            configurationFiles.from(project.file("proguard-icons.pro"))
            obfuscate.set(false)
            optimize.set(false)
            joinOutputJars.set(false)
        }

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Nocturne"
            packageVersion = packageVer
            description = "Nocturne music player"
            vendor = "Nocturne"
            includeAllModules = true
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))

            linux {
                iconFile.set(project.file("icons/nocturne-transparent-1024.png"))
            }
            macOS {
                iconFile.set(project.file("icons/nocturne.icns"))
                bundleID = "app.nocturne.desktop"
                appCategory = "public.app-category.music"
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSMicrophoneUsageDescription</key>
                        <string>Nocturne listens to recognise the song playing around you.</string>
                        <key>CFBundleURLTypes</key>
                        <array><dict><key>CFBundleURLName</key><string>Nocturne link</string><key>CFBundleURLSchemes</key><array><string>nocturne</string></array></dict></array>
                    """.trimIndent()
                }
            }
            windows {
                iconFile.set(project.file("icons/nocturne.ico"))
                menuGroup = "Nocturne"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "6f1d2a4e-8c3b-4f7a-9e21-5b0c7d3e9a14"
            }
        }
    }
}

// Test stdout (e.g. RelayTest's per-relay results) goes to the CI log.
tasks.withType<Test>().configureEach {
    testLogging {
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
