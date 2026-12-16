plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
 namespace = "online.mraprguild.videoplayer"
 compileSdk = 35
 defaultConfig { applicationId = "online.mraprguild.videoplayer"; minSdk = 23; targetSdk = 34; versionCode = 10; versionName = "4.2.0" }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies {
 implementation("androidx.activity:activity-ktx:1.9.3")
 implementation("androidx.fragment:fragment:1.8.5")
 implementation("androidx.media3:media3-exoplayer:1.5.1")
 implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
 implementation("androidx.media3:media3-exoplayer-dash:1.5.1")
 implementation("androidx.media3:media3-exoplayer-rtsp:1.5.1")
 implementation("androidx.media3:media3-ui:1.5.1")
 implementation("org.videolan.android:libvlc-all:3.5.1")
 testImplementation("junit:junit:4.13.2")
}