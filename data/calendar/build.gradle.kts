plugins { alias(libs.plugins.android.library) }

android {
    namespace = "dev.kinetic.calendar"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 31 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies {
    api(project(":analytics"))
    implementation(libs.coroutines.core)
    testImplementation(libs.junit)
}
