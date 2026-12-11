plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.diag.logger"
    compileSdk = 35
    defaultConfig { applicationId = "com.diag.logger"; minSdk = 30; targetSdk = 34; versionCode = 1; versionName = "1.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.car.app:app:1.4.0")
    implementation("androidx.lifecycle:lifecycle-livedata:2.8.7")
    implementation("androidx.core:core-ktx:1.13.1")
}
