plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "com.google.ads.interactivemedia.v3.samples.videoplayerapp"
  compileSdk { version = release(37) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.google.ads.interactivemedia.v3.samples.videoplayerapp"
    minSdk = 24
    targetSdk = 37
    versionCode = 1
    versionName = "1.0"
  }

  buildFeatures { compose = true }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }

  compileOptions {
    // Required by IMA SDK v3.37.0+
    isCoreLibraryDesugaringEnabled = true

    // Java 17 required by Gradle 8+
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}

// [START ima_dependency]
dependencies {
  coreLibraryDesugaring(libs.desugar.jdk.libs)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.foundation)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.exoplayer.dash)

  // Adds the IMA ExoPlayer integration for ads.
  implementation(libs.androidx.media3.exoplayer.ima)

  constraints {
    implementation(libs.interactivemedia) {
      because("Upgrade past IMA SDK 3.39.0 pinned by media3-exoplayer-ima 1.11.1")
    }
  }
} // [END ima_dependency]
