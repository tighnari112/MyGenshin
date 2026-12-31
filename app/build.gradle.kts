import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val releaseKeystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) {
        file.inputStream().use(::load)
    }
}
val releaseStoreFilePath = System.getenv("MYGENSHIN_KEYSTORE_PATH")
    ?: releaseKeystoreProps.getProperty("storeFile")
val releaseStorePassword = System.getenv("MYGENSHIN_KEYSTORE_PASSWORD")
    ?: releaseKeystoreProps.getProperty("storePassword")
val releaseKeyAlias = System.getenv("MYGENSHIN_KEY_ALIAS")
    ?: releaseKeystoreProps.getProperty("keyAlias")
val releaseKeyPassword = System.getenv("MYGENSHIN_KEY_PASSWORD")
    ?: releaseKeystoreProps.getProperty("keyPassword")
val hasReleaseSigning = !releaseStoreFilePath.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank() &&
    file(releaseStoreFilePath).isFile

android {
    namespace = "com.mygenshin.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.mygenshin.app"
        minSdk = 31
        targetSdk = 36
        versionCode = providers.gradleProperty("mygenshinVersionCode")
            .orNull?.toIntOrNull() ?: 10000
        versionName = providers.gradleProperty("mygenshinVersionName")
            .orNull?.takeIf { it.isNotBlank() } ?: "1.0.0"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                // Local dev fallback when no release keystore is configured
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:ui"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":core:ptc"))
    implementation(project(":core:genui"))
    implementation(project(":feature:today"))
    implementation(project(":feature:box"))
    implementation(project(":feature:wiki"))
    implementation(project(":feature:assistant"))
    implementation(project(":feature:profile"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
