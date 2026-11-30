plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "dev.kinetic.local"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 31 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions { unitTests.isIncludeAndroidResources = true }
    sourceSets { getByName("test").assets.directories.add("$projectDir/schemas") }
}

room { schemaDirectory("$projectDir/schemas") }

dependencies {
    api(project(":data-health"))
    api(project(":data-calendar"))
    implementation(project(":analytics"))
    api(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.sqlcipher)
    implementation(libs.androidx.sqlite)
    api(libs.androidx.datastore)
    implementation(libs.coroutines.core)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.room.testing)
    testImplementation(libs.coroutines.test)
}

// Robolectric resolves android-all jars under ~/.m2 and extracts natives to java.io.tmpdir. A space or quote in
// the user path (e.g. a Windows user name with an apostrophe) breaks both, so tests then use a sandbox home without one.
// Override the location with -Pkinetic.testHome=<dir>.
tasks.withType<Test>().configureEach {
    val home = System.getProperty("user.home")
    if (home.any { it == ' ' || it == '\'' }) {
        val sandbox = File((project.findProperty("kinetic.testHome") as String?) ?: "D:/KineticDev/testhome")
        systemProperty("user.home", sandbox.absolutePath)
        systemProperty("java.io.tmpdir", File(sandbox, "tmp").absolutePath)
        doFirst { File(sandbox, "tmp").mkdirs() }
    }
}
