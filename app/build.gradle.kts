import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// ---- Versiya (CI: -PversionCode=<git rev-list --count HEAD>) ----
val ciVersionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
val ciVersionName = (project.findProperty("versionName") as String?) ?: "1.0.$ciVersionCode"
val gitSha = (project.findProperty("gitSha") as String?) ?: "local"

// ---- Doimiy imzo kaliti (docs/PHONE_BUILD_GUIDE_UZ.md, 22.3-bo'lim) ----
/** Bo'sh muhit o'zgaruvchisi (GitHub secret yo'q bo'lsa "") — yo'q deb hisoblanadi. */
fun env(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

val keystorePath: String = env("LIFEOS_KEYSTORE_PATH") ?: rootProject.file("signing/personal.jks").path
val signingProps = Properties().apply {
    val f = rootProject.file("signing/personal.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasPersonalKey = file(keystorePath).exists()

android {
    namespace = "uz.lifeos.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "uz.lifeos.app" // L1: o'zgarmas
        minSdk = 26
        targetSdk = 35
        versionCode = ciVersionCode
        versionName = ciVersionName
        buildConfigField("String", "GIT_SHA", "\"$gitSha\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        @Suppress("DEPRECATION")
        resourceConfigurations += listOf("uz", "ru", "en")
    }

    signingConfigs {
        if (hasPersonalKey) {
            create("lifeos") {
                storeFile = file(keystorePath)
                storePassword = env("LIFEOS_KEYSTORE_PASSWORD") ?: signingProps.getProperty("storePassword")
                keyAlias = env("LIFEOS_KEY_ALIAS") ?: signingProps.getProperty("keyAlias")
                keyPassword = env("LIFEOS_KEY_PASSWORD") ?: signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // L1: suffix yo'q — debug va release bir-birining ustiga o'rnatiladi
            if (hasPersonalKey) signingConfig = signingConfigs.getByName("lifeos")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasPersonalKey) signingConfigs.getByName("lifeos") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
        error += listOf("HardcodedText", "MissingTranslation")
    }
    packaging {
        resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/LICENSE*")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(project(":core:engine"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
}
