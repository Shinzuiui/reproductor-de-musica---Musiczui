plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.musiczui"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.musiczui"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // --- OPTIMIZACIÓN NDK: Fuerza C++ en modo Release aún en pruebas Debug ---
        externalNativeBuild {
            cmake {
                arguments += listOf("-DCMAKE_BUILD_TYPE=Release")
                cppFlags += listOf("-O3", "-ftree-vectorize")
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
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
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    flavorDimensions += "distribution"

    productFlavors {
        create("playStore") {
            dimension = "distribution"
            // Paquete final: com.example.musiczui.store
            applicationIdSuffix = ".store"
            versionNameSuffix = "-store"
        }
        create("github") {
            dimension = "distribution"
            // Paquete final: com.example.musiczui.full
            applicationIdSuffix = ".full"
            versionNameSuffix = "-full"
        }
    }
}


dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation("androidx.media3:media3-exoplayer:1.2.1")
    implementation("androidx.media3:media3-session:1.2.1")
    // Carga fluida de imágenes para Jetpack Compose
    implementation("io.coil-kt:coil-compose:2.6.0")

    // Extracción de paleta de colores desde carátulas
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.media3:media3-datasource:1.2.1")
    implementation("androidx.media3:media3-database:1.2.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    "playStoreImplementation"("com.google.android.gms:play-services-ads:23.0.0")

    // --- SOLO PARA VERSIÓN GITHUB (Extractor de YouTube + HLS SoundCloud) ---
    "githubImplementation"("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    "githubImplementation"("androidx.media3:media3-exoplayer-hls:1.2.1")

}