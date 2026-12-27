plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Para publicar: cambiar este número, commitear y subir la etiqueta v0.0.0 correspondiente.
val versionApp = "0.1.0"

android {
    namespace = "ar.casa.hermes"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "ar.casa.hermes"
        minSdk = 34
        targetSdk = 36
        versionCode = versionApp.split(".").fold(0) { n, p -> n * 100 + p.toInt() }
        versionName = versionApp
    }
    // La clave la crea y guarda su dueño; se pasa por variables de entorno y nunca entra al repositorio.
    val clave = System.getenv("HERMES_CLAVE_ARCHIVO")
    if (clave != null) signingConfigs.create("propia") {
        storeFile = file(clave); storePassword = System.getenv("HERMES_CLAVE"); keyAlias = System.getenv("HERMES_CLAVE_ALIAS") ?: "hermes"; keyPassword = System.getenv("HERMES_CLAVE")
    }
    buildTypes {
        release {
            isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("propia")
        }
        // Igual a la final, firmada con la clave de desarrollo: para probar velocidad en el emulador.
        create("rapida") { initWith(getByName("release")); signingConfig = signingConfigs.getByName("debug"); matchingFallbacks += "release" }
    }
    buildFeatures { compose = true }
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
