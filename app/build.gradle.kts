import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

android {
    namespace = "cz.radekvlk.voidvanguard"
    compileSdk = 35

    defaultConfig {
        applicationId = "cz.radekvlk.voidvanguard"
        minSdk = 29
        targetSdk = 35
        versionCode = 25
        versionName = "1.6.6"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("sideload") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("boolean", "ENABLE_GITHUB_OTA", "true")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("boolean", "ENABLE_GITHUB_OTA", "false")
        }
    }

    signingConfigs {
        val storeFileName = keystoreProperties.getProperty("storeFile") ?: "voidvanguard-release.keystore"
        val storePass = keystoreProperties.getProperty("storePassword") ?: System.getenv("VOIDVANGUARD_STORE_PASS")
        val keyAliasProp = keystoreProperties.getProperty("keyAlias") ?: "voidvanguard"
        val keyPass = keystoreProperties.getProperty("keyPassword") ?: System.getenv("VOIDVANGUARD_KEY_PASS")
        val ksFile = file(storeFileName)
        if (ksFile.exists() && !storePass.isNullOrBlank() && !keyPass.isNullOrBlank()) {
            create("release") {
                storeFile = ksFile
                storePassword = storePass
                keyAlias = keyAliasProp
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            val releaseSigning = signingConfigs.findByName("release")
            if (releaseSigning != null) {
                signingConfig = releaseSigning
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    val releaseRequested = gradle.startParameter.taskNames.any {
        it.contains("Release", ignoreCase = true)
    }
    if (releaseRequested && signingConfigs.findByName("release") == null) {
        throw GradleException("Release signing keystore is not configured; refusing to fall back to debug keystore.")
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
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
        }
    }

    applicationVariants.all {
        val variant = this
        outputs.all {
            val output = this as? com.android.build.gradle.internal.api.BaseVariantOutputImpl
            if (variant.buildType.name == "debug") {
                output?.outputFileName = "VoidVanguard_v${defaultConfig.versionName}-${variant.flavorName}-debug.apk"
            } else if (variant.buildType.name == "release") {
                if (variant.flavorName == "sideload") {
                    output?.outputFileName = "VoidVanguard_v${defaultConfig.versionName}.apk"
                } else {
                    output?.outputFileName = "VoidVanguard_v${defaultConfig.versionName}-${variant.flavorName}.apk"
                }
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.window)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
