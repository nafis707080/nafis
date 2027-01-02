plugins {
  alias(libs.plugins.android); alias(libs.plugins.kotlin); alias(libs.plugins.compose)
  alias(libs.plugins.ksp); alias(libs.plugins.hilt)
}
android {
  namespace = "com.studymate.app"
  compileSdk = 35
  defaultConfig { applicationId = "com.studymate.app"; minSdk = 26; targetSdk = 35; versionCode = 24; versionName = "1.12" }
  signingConfigs { getByName("debug") { storeFile = file("debug.keystore") } }
  buildFeatures { compose = true }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  kotlinOptions { jvmTarget = "17" }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
  implementation("com.google.android.gms:play-services-auth:21.2.0")
  implementation("androidx.work:work-runtime-ktx:2.9.1")
  implementation("androidx.datastore:datastore-preferences:1.1.1")
  testImplementation("junit:junit:4.13.2"); testImplementation("org.json:json:20240303")
  implementation("androidx.core:core-ktx:1.15.0"); implementation(platform(libs.bom)); implementation(libs.material3); implementation(libs.icons)
  implementation(libs.activity); implementation(libs.nav)
  implementation(libs.hilt); implementation(libs.hilt.nav); ksp(libs.hilt.compiler)
  implementation(libs.room); ksp(libs.room.compiler)
}
