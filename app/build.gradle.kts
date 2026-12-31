import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun properties(name: String) = Properties().apply {
    val file = rootProject.file(name)
    if (file.exists()) file.inputStream().use { load(it) }
}

val localProperties = properties("local.properties")

// The release key and its password stay out of git. scripts/create-release-key.sh writes this file.
val keystoreProperties = properties("keystore.properties")
val canSignRelease = keystoreProperties.getProperty("storeFile") != null

android {
    namespace = "app.hearthflix.firetv"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "app.hearthflix.firetv"
        // Fire OS 6 is API 25. The first target, Fire TV Stick 3rd Gen, is API 28.
        minSdk = 25
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        // The server address is never written in source. A builder can pre-fill it locally.
        val defaultServer = localProperties.getProperty("hearthflix.defaultServerUrl")
            ?: localProperties.getProperty("streamflix.defaultServerUrl").orEmpty()
        buildConfigField("String", "DEFAULT_SERVER_URL", "\"$defaultServer\"")
    }

    signingConfigs {
        if (canSignRelease) create("release") {
            storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
            storePassword = keystoreProperties.getProperty("storePassword")
            keyAlias = keystoreProperties.getProperty("keyAlias")
            keyPassword = keystoreProperties.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            // Without a key the APK is left unsigned, and Android won't install it.
            if (canSignRelease) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.okhttp)
    // Only for its subtitle view. The controls are this app's own.
    implementation(libs.media3.ui)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
