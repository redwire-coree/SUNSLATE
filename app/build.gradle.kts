plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "app.sunslate.planner"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.sunslate.planner"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "0.11.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Test-only key, so that new test builds install over old ones. Never use it for a store release.
    signingConfigs { getByName("debug") { storeFile = rootProject.file("test-signing.keystore") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    // Test-only; the app itself has no libraries.
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
