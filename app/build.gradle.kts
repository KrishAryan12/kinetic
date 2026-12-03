plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "dev.kinetic.app"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "dev.kinetic.app"
        minSdk = 31
        targetSdk = 36
        versionCode = 13
        versionName = "0.12.1"
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildTypes {
        release {
            // Signed with the debug key on purpose: the OAuth client is registered for that SHA-1, and the
            // phone can update in place over the debug build. Compose runs several times faster without
            // debuggable + with R8, which is what removes most of the jank.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

dependencies {
    implementation(project(":designsystem"))
    implementation(project(":data-local"))
    implementation(project(":feature-system"))
    implementation(project(":feature-today"))
    implementation(project(":feature-log"))
    implementation(project(":feature-explore"))
    implementation(project(":data-food"))
    implementation(project(":data-ble"))
    testImplementation(libs.junit)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.okhttp)
    implementation(libs.androidx.profileinstaller)
}
