package ar.casa.olimpo

import androidx.compose.runtime.*

/** Enter manda y Shift+Enter baja de línea. */
const val ENTER_ENVIA = true
const val DIRECCION_EJEMPLO = "http://127.0.0.1:8788"

private val volver = mutableListOf<() -> Unit>()

/** Escape hace lo mismo que el botón Atrás del teléfono. Falso si no había a dónde volver. */
fun volverAtras(): Boolean {
    val accion = volver.lastOrNull() ?: return false
    accion()
    return true
}

@Composable
fun AlVolver(activo: Boolean, accion: () -> Unit) {
    val actual by rememberUpdatedState(accion)
    DisposableEffect(activo) {
        val propia = { actual() }
        if (activo) volver += propia
        onDispose { volver -= propia }
    }
}

/** Windows no pregunta por cada app: si el micrófono está bloqueado, falla al abrirlo. */
@Composable
fun conMicrofono(seguir: (Boolean) -> Unit): () -> Unit = { seguir(true) }

@Composable
fun PantallaPrendida() {}
