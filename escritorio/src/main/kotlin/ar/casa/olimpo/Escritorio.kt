package ar.casa.olimpo

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import ar.casa.olimpo.recursos.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import kotlin.io.path.*

private fun carpetaDatos(): Path =
    (System.getenv("OLIMPO_APP_DATOS")?.let(::Path) ?: (Path(System.getenv("APPDATA") ?: System.getProperty("user.home")) / "Olimpo"))
        .createDirectories()

/** Tamaño inicial: cómodo, pero siempre con la barra de título a la vista. [area] es la pantalla sin la barra de tareas. */
fun tamanoInicial(area: Rectangle) = DpSize(minOf(1180, area.width * 94 / 100).dp, minOf(800, area.height * 94 / 100).dp)

fun main() {
    val carpeta = carpetaDatos()
    val pedido = carpeta / "mostrar"
    // Una sola a la vez: si ya está abierta (quizás sólo junto al reloj), le pide que se muestre.
    val traba = FileChannel.open(carpeta / "en-uso", CREATE, WRITE).tryLock()
    if (traba == null) {
        pedido.writeText("")
        return
    }
    pedido.deleteIfExists()
    cargarTextos()
    val plataforma = PlataformaEscritorio(carpeta)
    val icono = BitmapPainter(PlataformaEscritorio::class.java.getResourceAsStream("/icono.png")!!.use { it.readBytes() }.decodeToImageBitmap())

    application {
        var abierta by remember { mutableStateOf(true) }
        var alFrente by remember { mutableIntStateOf(0) }
        var tarjeta by remember { mutableStateOf<String?>(null) }
        var abrirChat by remember { mutableStateOf(false) }
        val area = remember { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
        val ventana = rememberWindowState(size = tamanoInicial(area), position = WindowPosition(androidx.compose.ui.Alignment.Center))

        fun mostrar() {
            abierta = true
            ventana.isMinimized = false
            alFrente++
        }

        fun salir() {
            Nucleo.detenerConexion()
            exitApplication()
        }

        LaunchedEffect(Unit) {
            val actualizador = ActualizadorWindows.crear(carpeta, ::salir) ?: return@LaunchedEffect
            plataforma.actualizador = actualizador
            while (true) {
                actualizador.buscar()
                delay(3_600_000)
            }
        }

        LaunchedEffect(Unit) {
            Nucleo.iniciar(plataforma)
            while (true) {
                delay(400)
                if (pedido.deleteIfExists()) mostrar()
            }
        }

        // Siempre está: sin ícono junto al reloj, Windows no muestra avisos.
        Tray(
            icon = icono, state = plataforma.bandeja, tooltip = "Olimpo",
            onAction = {
                when (val destino = plataforma.ultimoAviso) {
                    is Destino.Tarjeta -> tarjeta = destino.id
                    Destino.Chat -> abrirChat = true
                    Destino.App, null -> {}
                }
                plataforma.ultimoAviso = null
                mostrar()
            },
            menu = {
                Item(stringResource(Res.string.abrir), onClick = ::mostrar)
                Item(stringResource(Res.string.salir), onClick = ::salir)
            },
        )

        Window(
            onCloseRequest = {
                Nucleo.dictado?.terminar() // escondida no puede seguir escuchando: se queda con lo dicho
                if (plataforma.enBandeja) abierta = false else salir()
            },
            state = ventana, visible = abierta, title = "Olimpo", icon = icono,
            onKeyEvent = { it.type == KeyEventType.KeyDown && it.key == Key.Escape && volverAtras() },
        ) {
            LaunchedEffect(Unit) { window.minimumSize = java.awt.Dimension(minOf(420, area.width), minOf(560, area.height)) }
            LaunchedEffect(Unit) {
                // Ya se dibujó y sigue viva: si venía de una actualización, quedó bien.
                repeat(10) { withFrameNanos {} }
                ActualizadorWindows.confirmarArranque(carpeta)
            }
            LaunchedEffect(alFrente) { if (alFrente > 0) { window.toFront(); window.requestFocus() } }
            val mirando = abierta && LocalWindowInfo.current.isWindowFocused
            LaunchedEffect(mirando) { Nucleo.visible = mirando }
            TemaOlimpo { RaizOlimpo(tarjeta, { tarjeta = null }, abrirChat, { abrirChat = false }) }
        }
    }
}
