import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

dependencies {
    implementation(project(":comun"))
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    implementation("net.java.dev.jna:jna-platform:5.19.1")
    testImplementation("junit:junit:4.13.2")
}

fun dato(n: String) = providers.gradleProperty(n).get()

compose.desktop.application {
    mainClass = "ar.casa.olimpo.EscritorioKt"
    // OpenGL: con Direct3D 12, el controlador de AMD deja un hilo girando y gasta medio núcleo aun con la ventana escondida.
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Xmx512m", "-Dskiko.renderApi=OPENGL")
    jvmArgs("-Dolimpo.version=${dato("olimpoVersion")}", "-Dolimpo.publicaciones=${dato("olimpoPublicaciones")}", "-Dolimpo.firma=${dato("olimpoFirma")}")
    buildTypes.release.proguard.isEnabled = false
    nativeDistributions {
        targetFormats(TargetFormat.Exe)
        packageName = "Olimpo"
        packageVersion = "1.0.0"
        vendor = "Olimpo"
        // jdk.accessibility: sin él no arranca en un Windows con el puente de accesibilidad de Java activado.
        modules("java.instrument", "java.naming", "jdk.accessibility", "jdk.unsupported")
        windows { iconFile = file("olimpo.ico") }
    }
}
