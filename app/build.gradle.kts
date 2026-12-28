plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
}
if (file("google-services.json").exists()) {
 apply(plugin = "com.google.gms.google-services")
}
android {
 namespace = "vn.hung.locket"
 compileSdk = 35
 defaultConfig {
  applicationId = "vn.hung.locket"
  minSdk = 26
  targetSdk = 35
  versionCode = 1
  versionName = "0.1.0"
 }
 compileOptions {
  sourceCompatibility = JavaVersion.VERSION_17
  targetCompatibility = JavaVersion.VERSION_17
 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies {
 implementation("androidx.activity:activity-ktx:1.9.3")
 implementation("androidx.core:core-ktx:1.13.1")
 implementation("androidx.work:work-runtime-ktx:2.9.1")
 implementation("androidx.camera:camera-camera2:1.4.1")
 implementation("androidx.camera:camera-lifecycle:1.4.1")
 implementation("androidx.camera:camera-view:1.4.1")
 implementation("androidx.exifinterface:exifinterface:1.3.7")
 implementation("com.google.firebase:firebase-messaging:24.1.0")
}
