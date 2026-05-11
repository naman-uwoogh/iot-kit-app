plugins {
//    alias(libs.plugins.android.application)
//    alias(libs.plugins.kotlin.compose)
    id("com.android.application")
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.project.ni"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.project.ni"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    packaging{
        resources{
            excludes += "META-INF/INDEX.LIST"
            excludes += "META_INF/io.netty.versions.properties"
        }
    }
    buildFeatures {
        compose = true
    }
}

//dependencies {
//    implementation(libs.androidx.core.ktx)
//    implementation(libs.androidx.lifecycle.runtime.ktx)
//    //implementation(libs.androidx.activity.compose)
//    //implementation(platform(libs.androidx.compose.bom))
//    //implementation(libs.androidx.compose.ui)
//    //implementation(libs.androidx.compose.ui.graphics)
//    //implementation(libs.androidx.compose.ui.tooling.preview)
//    //implementation(libs.androidx.compose.material3)
//    testImplementation(libs.junit)
//    androidTestImplementation(libs.androidx.junit)
//    androidTestImplementation(libs.androidx.espresso.core)
//    //androidTestImplementation(platform(libs.androidx.compose.bom))
//    //androidTestImplementation(libs.androidx.compose.ui.test.junit4)
//    debugImplementation(libs.androidx.compose.ui.tooling)
//    debugImplementation(libs.androidx.compose.ui.test.manifest)
    dependencies {
        implementation("androidx.appcompat:appcompat:1.6.1")
        implementation("com.google.android.material:material:1.11.0")
        implementation("androidx.constraintlayout:constraintlayout:2.1.4")
        implementation("androidx.core:core:1.12.0")

        implementation("org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5")
       // implementation("org.eclipse.paho:org.eclipse.paho.android.service:1.1.1")

        implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")
    }

