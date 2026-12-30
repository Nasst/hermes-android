package ar.casa.olimpo

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

/** En el teléfono Enter baja de línea; se manda con el botón. */
const val ENTER_ENVIA = false
const val DIRECCION_EJEMPLO = "https://mi-pc.ejemplo.ts.net"

@Composable
fun AlVolver(activo: Boolean, accion: () -> Unit) = BackHandler(activo, accion)
