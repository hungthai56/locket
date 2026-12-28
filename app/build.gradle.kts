plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
}
android {
 namespace = "vn.hung.locket"
 compileSdk = 35
 defaultConfig {
  applicationId = "vn.hung.locket"
  minSdk = 26
  targetSdk = 35
  versionCode = 2
  versionName = "0.2.0"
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
 implementation("androidx.camera:camera-camera2:1.4.1")
 implementation("androidx.camera:camera-lifecycle:1.4.1")
 implementation("androidx.camera:camera-view:1.4.1")
 implementation("androidx.exifinterface:exifinterface:1.3.7")
 testImplementation("junit:junit:4.13.2")
}
