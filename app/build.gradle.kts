plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.taehyeon.workcalendar"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.taehyeon.workcalendar"
        minSdk = 26
        targetSdk = 35
        versionCode = 19
        versionName = "1.3.5"
        // v1.2.4~: 앱 안 '버전 · 업데이트 내역' 표시용 배포 날짜
        buildConfigField("String", "BUILD_DATE", "\"2026-12-31\"")
    }

    signingConfigs {
        getByName("debug") {
            // 고정 디버그 키스토어(업데이트마다 같은 서명 유지).
            // -PWC_DEBUG_KEYSTORE=... 또는 환경변수 WC_DEBUG_KEYSTORE 경로가 있을 때만 사용하고,
            // 없으면 Android Studio/AGP 기본 디버그 키스토어(~/.android/debug.keystore)를 그대로 씁니다.
            val ksPath = (findProperty("WC_DEBUG_KEYSTORE") as String?) ?: System.getenv("WC_DEBUG_KEYSTORE")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    // 의존성 최소화: AppCompat + Core KTX + Material(칩/바텀시트)만 사용합니다.
    // JSON 파싱은 Android 내장 org.json을 사용합니다.
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    testImplementation("junit:junit:4.13.2")
    // JVM 단위 테스트에서 org.json(Android 내장)과 같은 구현을 쓰기 위한 테스트 전용 의존성
    testImplementation("org.json:json:20231013")
    // v1.3.4: JVM 단위 테스트에서 XlsxTaskParser의 XmlPullParser(Android 내장 kxml2와 동일 계열)를 실제로 돌리기 위한 테스트 전용 의존성
    testImplementation("net.sf.kxml:kxml2:2.3.0")
}
