import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Parse config/app.env as single source of truth
val appEnv = Properties().apply {
    val f = rootProject.file("config/app.env")
    if (f.isFile) {
        f.readLines(Charsets.UTF_8).forEach { raw ->
            val line = raw.trim()
            if (line.isNotEmpty() && !line.startsWith("#") && '=' in line) {
                val idx = line.indexOf('=')
                val k = line.substring(0, idx).trim()
                val v = line.substring(idx + 1).trim().trim('"', '\'')
                setProperty(k, v)
            }
        }
    }
}

val cfgPkg = appEnv.getProperty("PKG", "com.agy")
val cfgPort = appEnv.getProperty("PORT", "45157").toInt()
val cfgPortDev = appEnv.getProperty("PORT_DEV", "45158").toInt()
val cfgCoreVersion = appEnv.getProperty("CORE_VERSION", "2.43.3")
val cfgOauthScheme = appEnv.getProperty("OAUTH_SCHEME", "antigravity")
val cfgAppName = appEnv.getProperty("APP_NAME", "Antigravity")
val cfgMinApi = appEnv.getProperty("MIN_API", "24").toInt()

// Load optional local keystore.properties (supports local Windows builds with alias "scratch")
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}

fun resolveSignProp(envKey1: String, envKey2: String, propKey: String, defaultVal: String = ""): String {
    return System.getenv(envKey1)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey2)?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: defaultVal
}

android {
    namespace = "com.agy"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = cfgPkg
        minSdk = cfgMinApi
        // targetSdk 28 is REQUIRED for Android 10-16 W^X exec() of liblanguage_server.so in filesDir.
        @Suppress("ExpiredTargetSdkVersion")
        targetSdk = 28
        versionCode = 68
        versionName = cfgCoreVersion

        buildConfigField("int", "PORT", "$cfgPort")
        buildConfigField("int", "PORT_DEV", "$cfgPortDev")
        buildConfigField("String", "CORE_VERSION", "\"$cfgCoreVersion\"")
        buildConfigField("String", "OAUTH_SCHEME", "\"$cfgOauthScheme\"")
        buildConfigField("String", "APP_NAME", "\"$cfgAppName\"")
        buildConfigField("int", "MIN_API", "$cfgMinApi")
    }

    signingConfigs {
        create("release") {
            val storePath = resolveSignProp("AGY_KEYSTORE_PATH", "KEYSTORE", "storeFile")
            val alias = resolveSignProp("AGY_KEY_ALIAS", "KEY_ALIAS", "keyAlias", "scratch")
            val storePass = resolveSignProp("AGY_STORE_PASS", "STORE_PASS", "storePassword")
            val keyPass = resolveSignProp("AGY_KEY_PASS", "KEY_PASS", "keyPassword", storePass)

            if (storePath.isNotEmpty() && File(storePath).isFile) {
                storeFile = File(storePath)
                keyAlias = alias
                storePassword = storePass
                keyPassword = keyPass
            } else {
                val relStore = rootProject.file(storePath)
                if (storePath.isNotEmpty() && relStore.isFile) {
                    storeFile = relStore
                    keyAlias = alias
                    storePassword = storePass
                    keyPassword = keyPass
                } else {
                    val debugKs = File(System.getProperty("user.home"), ".android/debug.keystore")
                    if (debugKs.isFile) {
                        storeFile = debugKs
                        keyAlias = "androiddebugkey"
                        storePassword = "android"
                        keyPassword = "android"
                    }
                }
            }
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlinOptions {
        jvmTarget = "21"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            assets.srcDirs("staged-assets")
        }
    }

    androidResources {
        noCompress += listOf("gz", "xz", "tar", "zip", "pak", "bin", "so", "mp3", "dex")
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES"
            )
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
}
