plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.android)
  alias(libs.plugins.kotlin.compose)
  // ksp 플러그인
  id("com.google.devtools.ksp")
  // 직렬화 플러그인
  id("org.jetbrains.kotlin.plugin.serialization") version "2.2.0-RC"
}

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
}

/**
 * 업데이트 때 해야할 것.
 * 1. versionName 올리기, versionCode올리기
 * 2. assets/database/khitomi-db 새거로 교체. Device Explorer의 data/data/com.example.khitomiviewer/databases에 있다.
 * 3. room/DatabaseProvider에서 db새로운 날짜로 교체
 * 4. Build - Generate Signed App Bundle or APK 에서 release빌드
 * */

android {
  namespace = "com.example.khitomiviewer"
  compileSdk = 35

  defaultConfig {
    applicationId = "com.example.khitomiviewer"
    minSdk = 26
    targetSdk = 35
    // db를 asset에서 불러오는 방식으로 2.0.0이 된다.
    // 2.0.0 - 3, 2.1.0 - 7, 2.2.0 - 12, 2.3.0 - 13, 2.4.0 - 15, 2.5.0 - 17, 2.6.0 - 18, 2.7.0 - 20, 2.8.0 - 30, 2.9.0 - 35, 2.10.0 - 36, 2.11.0 - 39
    versionName = "2.11.6"
    versionCode = 45

    testInstrumentationRunner = "com.example.khitomiviewer.ViewerTestRunner"
  }

  buildTypes {
    debug {
      applicationIdSuffix = ".dev"
    }
    release {
      isMinifyEnabled = false
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro"
      )
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  kotlinOptions {
    jvmTarget = "11"
  }
  buildFeatures {
    compose = true
  }
}

dependencies {

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.ui.tooling.preview)
  implementation(libs.androidx.material3)
  testImplementation(libs.junit)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.ui.test.junit4)
  debugImplementation(libs.androidx.ui.tooling)
  debugImplementation(libs.androidx.ui.test.manifest)
  implementation("androidx.compose.foundation:foundation")

  // 인터넷 이미지 로드를 위함.
  implementation("io.coil-kt.coil3:coil-compose:3.2.0")
  implementation("io.coil-kt.coil3:coil-network-okhttp:3.2.0")
  implementation("io.coil-kt.coil3:coil-gif:3.2.0") // 움짤 표시
  // 네비게이션 사용
  implementation("androidx.navigation:navigation-compose:2.9.0")
  // ktor http client
  implementation("io.ktor:ktor-client-core:3.1.3")
  implementation("io.ktor:ktor-client-cio:3.1.3")
  // jsoup
  implementation("org.jsoup:jsoup:1.20.1")
  // room
  val room_version = "2.7.1"
  implementation("androidx.room:room-runtime:$room_version")
  ksp("androidx.room:room-compiler:$room_version")
  // json라이브러리
  implementation("io.ktor:ktor-client-content-negotiation:3.1.3")
  implementation("io.ktor:ktor-serialization-kotlinx-json:3.1.3")
  implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
  // 시스템 ui
  implementation("com.google.accompanist:accompanist-systemuicontroller:0.36.0")
  // 이 라이브러리를 추가하면 수천 개의 아이콘을 사용할 수 있습니다.
  implementation("androidx.compose.material:material-icons-extended")
  // Preferences DataStore
  implementation("androidx.datastore:datastore-preferences:1.2.1")
  // 백그라운드 크롤링
  implementation("androidx.work:work-runtime-ktx:2.10.1")
}
