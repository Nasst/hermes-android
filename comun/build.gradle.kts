// Lo que comparten la app Android y la de escritorio: lógica, conexión, pantallas y textos.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    android {
        namespace = "ar.casa.olimpo.comun"
        compileSdk { version = release(37) { minorApiLevel = 2 } }
        minSdk = 34
        androidResources.enable = true
    }
    jvm("escritorio")

    sourceSets {
        commonMain.dependencies {
            api("org.jetbrains.compose.runtime:runtime:1.13.0")
            api("org.jetbrains.compose.foundation:foundation:1.13.0")
            api("org.jetbrains.compose.ui:ui:1.13.0")
            api("org.jetbrains.compose.material3:material3:1.13.0")
            api("org.jetbrains.compose.components:components-resources:1.13.0")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            api("com.squareup.okhttp3:okhttp:5.5.1")
        }
        // Los dos destinos son JVM: el código usa java.time y OkHttp, así que va en cada uno y no en commonMain.
        androidMain {
            kotlin.srcDir("src/jvmComun/kotlin")
            dependencies { implementation("androidx.activity:activity-compose:1.13.1") }
        }
        named("escritorioMain") { kotlin.srcDir("src/jvmComun/kotlin") }
        named("escritorioTest").dependencies {
            implementation("junit:junit:4.13.2")
            implementation("com.squareup.okhttp3:mockwebserver3:5.5.1")
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "ar.casa.olimpo.recursos"
}
