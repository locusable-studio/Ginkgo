plugins {
    id("com.android.application") version "9.5.1"
}

android {
    namespace = "com.locusable.ginkgo"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.locusable.ginkgo"
        minSdk = 27
        targetSdk = 34
        versionCode = 89
        versionName = "0.4.79"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
