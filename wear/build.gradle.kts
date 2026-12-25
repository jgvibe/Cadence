plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "com.example.wear"
  compileSdk { version = release(37) { minorApiLevel = 1 } }

  defaultConfig {
    // Must match :app ("com.aistudio.cadence.mxbqkp") and share debug.keystore so Google Play
    // Services Wearable DataLayer routes DataItems, Messages, and Capabilities across watch & phone.
    applicationId = "com.aistudio.cadence.mxbqkp"
    minSdk = 30
    targetSdk = 37
    versionCode = 39
    versionName = "39.0"
  }

  signingConfigs {
    create("debugConfig") {
      val projectDebugKeystore = rootProject.file("debug.keystore")
      val userDebugKeystore = file("${System.getProperty("user.home")}/.android/debug.keystore")
      storeFile = if (projectDebugKeystore.exists()) projectDebugKeystore else userDebugKeystore
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
    debug {
      // Prefer the project-root debug keystore when present so phone and Wear stay aligned.
      // If it is absent, use Gradle's default debug signing (~/.android/debug.keystore).
      signingConfig = if (rootProject.file("debug.keystore").exists()) {
        signingConfigs.getByName("debugConfig")
      } else {
        signingConfigs.getByName("debug")
      }
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }

  buildFeatures {
    compose = true
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
    }
  }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.wear.compose.foundation)
  implementation(libs.androidx.wear.compose.material3)
  implementation(libs.androidx.wear.compose.ui.tooling)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.coroutines.play.services)
  implementation(libs.play.services.wearable)
  testImplementation(libs.androidx.core)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
