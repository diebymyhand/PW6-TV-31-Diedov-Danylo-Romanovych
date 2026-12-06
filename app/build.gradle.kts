plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Параметри ключа встановлюються у середовищі збірки; без них release збирається без підпису.
val releaseStore = providers.environmentVariable("STATION_KEYSTORE").orNull
val releaseStorePassword = providers.environmentVariable("STATION_STORE_PASSWORD").orNull
val releaseAlias = providers.environmentVariable("STATION_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("STATION_KEY_PASSWORD").orNull
val hasDistributionKey = listOf(releaseStore, releaseStorePassword, releaseAlias, releaseKeyPassword)
    .all { !it.isNullOrBlank() }

android {
    namespace = "com.example.thermalpowerstation"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.thermalpowerstation"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val distributionKey = if (hasDistributionKey) signingConfigs.create("distribution") {
        storeFile = rootProject.file(requireNotNull(releaseStore))
        storePassword = releaseStorePassword
        keyAlias = releaseAlias
        keyPassword = releaseKeyPassword
    } else null

    flavorDimensions += "edition"
    productFlavors {
        create("demo") {
            dimension = "edition"
            applicationIdSuffix = ".demo"
            versionNameSuffix = "-demo"
        }
        create("full") {
            dimension = "edition"
        }
    }

    buildTypes {
        release {
            signingConfig = distributionKey
            // AGP 9.5 вмикає R8, оптимізовані правила ProGuard та скорочення ресурсів разом.
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}