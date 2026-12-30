import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun props(name: String) = Properties().apply {
    rootProject.file(name).takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

val local = props("local.properties")
val signing = props("keystore.properties")

android {
    namespace = "com.stefanvasilescu.tvlauncher"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.stefanvasilescu.tvlauncher"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "TMDB_KEY", "\"${local.getProperty("tmdb.key", "").trim()}\"")
        buildConfigField("String", "TMDB_API", "\"https://api.themoviedb.org/3\"")
        buildConfigField("String", "TMDB_IMG", "\"https://image.tmdb.org/t/p\"")
    }

    signingConfigs {
        if (signing.containsKey("storeFile")) create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }

    buildTypes {
        // Installs next to the release build.
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Sideloaded only: no Play dependency metadata needed in the APK.
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    lint { disable += setOf("QueryAllPackagesPermission", "ExpiredTargetSdkVersion") }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.04.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.tv:tv-material:1.1.0")
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    // Installs the bundled baseline profile, since there is no Play Store to do it.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    testImplementation("junit:junit:4.13.2")
}
