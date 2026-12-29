plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Para publicar: cambiar este número, commitear y subir la etiqueta olimpo-vX.Y.Z.
val versionApp = "0.1.0"

android {
    namespace = "ar.casa.olimpo"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "ar.casa.olimpo"
        minSdk = 34
        targetSdk = 36
        versionCode = versionApp.split(".").fold(0) { n, p -> n * 100 + p.toInt() }
        versionName = versionApp
    }
    // Clave propia de Olimpo; no se comparte con Hermes y nunca entra al repositorio.
    val clave = System.getenv("OLIMPO_CLAVE_ARCHIVO")
    if (clave != null) signingConfigs.create("propia") {
        storeFile = file(clave)
        storePassword = System.getenv("OLIMPO_CLAVE")
        keyAlias = System.getenv("OLIMPO_CLAVE_ALIAS") ?: "olimpo"
        keyPassword = System.getenv("OLIMPO_CLAVE")
    }
    flavorDimensions += "canal"
    productFlavors {
        create("estable") {
            dimension = "canal"
            resValue("string", "app_nombre", "Olimpo")
        }
        create("dev") {
            dimension = "canal"
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            resValue("string", "app_nombre", "Olimpo dev")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("propia")
        }
        create("rapida") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    buildFeatures {
        compose = true
        resValues = true
    }
    androidResources { generateLocaleConfig = true; localeFilters += listOf("en", "es") }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation("junit:junit:4.13.2")
}
