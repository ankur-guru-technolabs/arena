plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.arena.wrapper"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.arena.wrapper"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "BASE_URL", "\"https://arena.ai/\"")
        buildConfigField("String", "USER_AGENT_MODE", "\"chrome_mobile\"")
        buildConfigField("boolean", "ENABLE_PULL_TO_REFRESH", "true")
        buildConfigField("boolean", "ENABLE_FILE_UPLOADS", "true")
        buildConfigField("boolean", "ENABLE_BLOB_DOWNLOADS", "true")
        buildConfigField("boolean", "ENABLE_AV_CAPTURE", "true")
        buildConfigField("boolean", "ENABLE_OAUTH_POPUPS", "true")
        buildConfigField("boolean", "EXTERNAL_IN_CUSTOM_TABS", "true")
        buildConfigField("boolean", "KEEP_SCREEN_ON", "false")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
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
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.core.splashscreen)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
