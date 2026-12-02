plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
}

// Robolectric URL-encodes spaces in its cache path (user folders like "C:\Users\First Last" break its native
// runtime). A machine can point the test JVM's home elsewhere with kinetic.testHome in ~/.gradle/gradle.properties.
subprojects {
    tasks.withType<Test>().configureEach {
        providers.gradleProperty("kinetic.testHome").orNull?.let { systemProperty("user.home", it) }
    }
}
