plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// La versión está en gradle.properties, compartida con la app de Windows.
val versionApp = providers.gradleProperty("olimpoVersion").get()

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
    androidResources { localeFilters += listOf("en", "es") }
}

dependencies {
    implementation(project(":comun"))
    implementation("androidx.activity:activity-compose:1.13.1")
}
