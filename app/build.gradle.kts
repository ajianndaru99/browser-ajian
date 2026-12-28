plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "id.ajian.browser"
    compileSdk = 35
    defaultConfig { applicationId = "id.ajian.browser"; minSdk = 29; targetSdk = 34; versionCode = 3; versionName = "0.3" }
    buildTypes {
        getByName("release") {
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("androidx.webkit:webkit:1.12.1") }
