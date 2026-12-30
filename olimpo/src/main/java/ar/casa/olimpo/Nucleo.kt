package ar.casa.olimpo

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

enum class EstadoConexion { SIN_CONFIG, CONECTANDO, EN_VIVO, RECONECTANDO, ERROR_TOKEN }

private class SenalRefresco : Exception()

/** Estado global de la app y conexión SSE con Olimpo. Todo se actualiza en el hilo principal. */
object Nucleo {
    lateinit var app: Context
        private set

    private val prefs: SharedPreferences by lazy { app.getSharedPreferences("olimpo", Context.MODE_PRIVATE) }
    private val caja: CajaSegura by lazy { CajaSegura(app) }
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var servidor by androidx.compose.runtime.mutableStateOf("")
        private set
    var tieneToken by androidx.compose.runtime.mutableStateOf(false)
        private set
    var segundoPlano by androidx.compose.runtime.mutableStateOf(true)
        private set
    var conexion by androidx.compose.runtime.mutableStateOf(EstadoConexion.SIN_CONFIG)
        private set
    var problema by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set
    var datos by androidx.compose.runtime.mutableStateOf(EstadoDatos())
        private set
    var ultimaActualizacion by androidx.compose.runtime.mutableStateOf<Long?>(null)
        private set
    var aviso by androidx.compose.runtime.mutableStateOf<String?>(null)
    var visible by androidx.compose.runtime.mutableStateOf(false)
    var chat by androidx.compose.runtime.mutableStateOf<ChatDatos?>(null)
        private set
    /** El servidor contestó y no hay ninguna sesión de asistente. */
    var sinAsistente by androidx.compose.runtime.mutableStateOf(false)
        private set

    private var iniciado = false
    private var red: RedOlimpo? = null
    private var trabajo: Job? = null
    private var refresco: Job? = null
    private var cargaChat: Job? = null
    private var chatCambio = false
    private val notificadas = mutableSetOf<String>()

    val configurado: Boolean get() = servidor.isNotBlank() && tieneToken

    fun iniciar(c: Context) {
        if (iniciado) return
        iniciado = true
        app = c.applicationContext
        servidor = prefs.getString("servidor", "").orEmpty()
        segundoPlano = prefs.getBoolean("segundo_plano", true)
        notificadas.clear()
        notificadas.addAll(prefs.getStringSet("notificadas", emptySet()).orEmpty())
        tieneToken = leerToken() != null
        if (configurado) {
            iniciarConexion()
            if (segundoPlano) ServicioConexion.ajustar(app)
        } else {
            conexion = EstadoConexion.SIN_CONFIG
        }
    }

    private fun leerToken(): String? = runCatching { caja.leer() }.getOrNull()

    fun mensajeError(e: Throwable?): String = when (e) {
        is SinPermiso -> app.getString(R.string.token_rechazado)
        is ErrorApi -> if (e.codigo == 401) app.getString(R.string.token_rechazado) else (e.message ?: app.getString(R.string.error_http, e.codigo))
        is IOException -> app.getString(R.string.error_red)
        else -> e?.message ?: app.getString(R.string.error_red)
    }

    // ---- configuración

    fun configurar(direccion: String, tokenNuevo: String, avisosSegundoPlano: Boolean, fin: (String?) -> Unit) {
        val texto = direccion.trim().trimEnd('/')
        val normalizada = if ("://" in texto) texto else "http://$texto"
        val url = normalizada.toHttpUrlOrNull()
        if (url == null) {
            fin(app.getString(R.string.url_invalida))
            return
        }
        val token = tokenNuevo.trim().ifEmpty { leerToken().orEmpty() }
        if (token.isBlank()) {
            fin(app.getString(R.string.token_invalido))
            return
        }
        alcance.launch {
            fin(try {
                val prueba = RedOlimpo(url, token)
                prueba.salud()
                val tokenAnterior = leerToken()
                val cambioConexion = servidor != url.toString() || (tokenNuevo.isNotBlank() && tokenNuevo.trim() != tokenAnterior)
                if (cambioConexion) limpiarEstadoLocal()
                if (tokenNuevo.isNotBlank()) caja.guardar(tokenNuevo.trim())
                prefs.edit().putString("servidor", url.toString()).putBoolean("segundo_plano", avisosSegundoPlano).apply()
                servidor = url.toString()
                tieneToken = true
                segundoPlano = avisosSegundoPlano
                problema = null
                iniciarConexion()
                ServicioConexion.ajustar(app)
                null
            } catch (e: Throwable) {
                mensajeError(e)
            })
        }
    }

    fun ponerSegundoPlano(v: Boolean) {
        segundoPlano = v
        prefs.edit().putBoolean("segundo_plano", v).apply()
        ServicioConexion.ajustar(app)
        if (v && configurado) asegurarConexionActiva()
    }

    private fun limpiarEstadoLocal() {
        detenerConexion()
        datos = EstadoDatos()
        ultimaActualizacion = null
        chat = null
        sinAsistente = false
        notificadas.clear()
        prefs.edit().remove("notificadas").remove("chat_visto").apply()
        AvisosOlimpo.borrarTodo(app)
    }

    fun cerrarSesion() {
        detenerConexion()
        caja.borrar()
        prefs.edit().remove("servidor").remove("notificadas").remove("chat_visto").apply()
        servidor = ""
        tieneToken = false
        datos = EstadoDatos()
        ultimaActualizacion = null
        chat = null
        sinAsistente = false
        notificadas.clear()
        conexion = EstadoConexion.SIN_CONFIG
        problema = null
        AvisosOlimpo.borrarTodo(app)
        ServicioConexion.ajustar(app)
    }

    // ---- conexión SSE

    fun iniciarConexion() {
        if (!configurado) return
        detenerConexion()
        val url = servidor.toHttpUrlOrNull() ?: return
        val token = leerToken() ?: return
        red = RedOlimpo(url, token)
        conexion = EstadoConexion.CONECTANDO
        problema = null
        trabajo = alcance.launch { bucleConexion() }
    }

    fun asegurarConexionActiva() {
        if (configurado && trabajo?.isActive != true) iniciarConexion()
    }

    fun detenerConexion() {
        refresco?.cancel()
        refresco = null
        cargaChat?.cancel()
        cargaChat = null
        trabajo?.cancel()
        trabajo = null
        red?.cancelarEventos()
        red = null
    }

    private suspend fun bucleConexion() {
        var espera = 900L
        while (currentCoroutineContext().isActive) {
            val r = red ?: return
            try {
                if (conexion == EstadoConexion.CONECTANDO || datos.ultimoSeq == 0L || datos.necesitaRefresco) {
                    val snap = r.estado()
                    aplicarSnapshot(estadoDesdeSnapshot(snap))
                }
                conexion = EstadoConexion.EN_VIVO
                problema = null
                espera = 900L
                r.leerEventos(datos.ultimoSeq) { ev ->
                    if (ev.evento == "resync") throw SenalRefresco()
                    withContext(Dispatchers.Main.immediate) { procesarEvento(ev) }
                }
                conexion = EstadoConexion.RECONECTANDO
                delay(700)
            } catch (e: SenalRefresco) {
                try {
                    val snap = r.estado()
                    aplicarSnapshot(estadoDesdeSnapshot(snap))
                    conexion = EstadoConexion.EN_VIVO
                } catch (e2: CancellationException) {
                    throw e2
                } catch (e2: Throwable) {
                    conexion = EstadoConexion.RECONECTANDO
                    problema = mensajeError(e2)
                    delay(espera)
                    espera = (espera * 2).coerceAtMost(15_000)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SinPermiso) {
                conexion = EstadoConexion.ERROR_TOKEN
                problema = app.getString(R.string.token_rechazado)
                return
            } catch (e: Throwable) {
                conexion = EstadoConexion.RECONECTANDO
                problema = mensajeError(e)
                delay(espera)
                espera = (espera * 2).coerceAtMost(15_000)
            }
        }
    }

    private fun procesarEvento(ev: EventoSse) {
        val nuevo = aplicarEvento(datos, ev)
        datos = nuevo
        val payload = ev.data
        if (ev.evento.startsWith("sesion.") && payload?.txt("sesion_id") == nuevo.asistente) refrescarChat()
        if (ev.evento.startsWith("tarjeta.") && payload?.txt("id") != null) {
            val id = payload.txt("id")!!
            if (payload.txt("estado") == "pendiente") notificarSiNueva(payload) else cancelarNotificada(id)
        }
        if (ev.evento == "resync" || nuevo.necesitaRefresco) programarRefresco()
    }

    private fun aplicarSnapshot(nuevo: EstadoDatos) {
        datos = nuevo.copy(necesitaRefresco = false)
        sinAsistente = nuevo.asistente == null
        refrescarChat()
        ultimaActualizacion = System.currentTimeMillis()
        val pendientes = nuevo.pendientes.filter { it.txt("id") != null }
        val idsPendientes = pendientes.mapNotNull { it.txt("id") }.toSet()
        for (card in pendientes) notificarSiNueva(card)
        val sobran = notificadas.filter { it !in idsPendientes }
        for (id in sobran) {
            notificadas.remove(id)
            AvisosOlimpo.cancelarTarjeta(app, id)
        }
        guardarNotificadas()
    }

    private fun notificarSiNueva(card: JsonObject) {
        val id = card.txt("id") ?: return
        if (debeNotificar(card, notificadas)) {
            notificadas.add(id)
            guardarNotificadas()
            AvisosOlimpo.notificarTarjeta(app, card)
        }
    }

    private fun cancelarNotificada(id: String) {
        val estaba = notificadas.remove(id)
        if (estaba) guardarNotificadas()
        AvisosOlimpo.cancelarTarjeta(app, id)
    }

    private fun guardarNotificadas() {
        prefs.edit().putStringSet("notificadas", HashSet(notificadas)).apply()
    }

    private fun programarRefresco(retraso: Long = 250) {
        if (!configurado) return
        refresco?.cancel()
        refresco = alcance.launch {
            delay(retraso)
            refrescarAhora()
        }
    }

    fun refrescar() {
        if (!configurado) return
        refresco?.cancel()
        refresco = alcance.launch { refrescarAhora() }
    }

    private suspend fun refrescarAhora() {
        val r = red ?: return
        var intentos = 0
        while (intentos < 4 && currentCoroutineContext().isActive) {
            intentos++
            val snap = try {
                r.estado()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SinPermiso) {
                conexion = EstadoConexion.ERROR_TOKEN
                problema = app.getString(R.string.token_rechazado)
                return
            } catch (e: Throwable) {
                problema = mensajeError(e)
                return
            }
            val est = estadoDesdeSnapshot(snap)
            if (est.ultimoSeq >= datos.ultimoSeq) {
                aplicarSnapshot(est)
                return
            }
            delay(120)
        }
        datos = datos.copy(necesitaRefresco = false)
    }

    // ---- chat

    /** Trae lo nuevo de la conversación. Si ya se está trayendo, lo repite al terminar. */
    private fun refrescarChat() {
        chatCambio = true
        if (cargaChat?.isActive == true) return
        cargaChat = alcance.launch {
            var espera = 1000L
            while (chatCambio) {
                chatCambio = false
                val r = red ?: return@launch
                val id = datos.asistente ?: run { chat = null; return@launch }
                val antes = chat?.takeIf { it.sesionId == id }
                try {
                    chat = sumarSesion(antes, r.sesion(id, antes?.ultimoSeq ?: 0L))
                    marcarVistoOAvisar()
                    espera = 1000L
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SinPermiso) {
                    return@launch // lo informa la conexión de eventos
                } catch (_: IOException) {
                    delay(espera)
                    espera = (espera * 2).coerceAtMost(15_000)
                    chatCambio = true
                }
            }
        }
    }

    private fun marcarVistoOAvisar() {
        val c = chat ?: return
        val visto = if (prefs.contains("chat_visto")) prefs.getLong("chat_visto", 0L) else null
        if (!visible) respuestaSinVer(c, visto)?.let { AvisosOlimpo.notificarRespuesta(app, it.obj("datos")?.txt("texto").orEmpty()) }
        // Lo avisado también cuenta como visto: no se avisa dos veces.
        if (visto == null || c.ultimoSeq != visto) prefs.edit().putLong("chat_visto", c.ultimoSeq).apply()
    }

    suspend fun escribir(texto: String) {
        val r = red ?: throw RedCaida("sin conexión")
        val id = chat?.sesionId ?: throw RedCaida("sin conexión")
        val mensaje = r.escribir(id, texto)
        // Se muestra enseguida; al tomarlo la cabeza pasa a ser una entrada con el mismo id.
        chat = chat?.let { it.copy(pendientes = it.pendientes + mensaje, estadoCabeza = "idle", detalleCabeza = null) }
        refrescarChat()
    }

    suspend fun abortar() {
        val r = red ?: throw RedCaida("sin conexión")
        r.abortar(chat?.sesionId ?: return)
    }

    // ---- acciones puntuales

    suspend fun traerTarjeta(id: String): JsonObject {
        val r = red ?: throw RedCaida("sin conexión")
        val card = r.tarjeta(id)
        datos = datos.copy(tarjetas = datos.tarjetas + (id to card))
        if (card.txt("estado") != "pendiente") cancelarNotificada(id)
        return card
    }

    suspend fun traerAccion(id: String): JsonObject {
        val r = red ?: throw RedCaida("sin conexión")
        val accion = r.accion(id)
        datos = datos.copy(acciones = datos.acciones + (id to accion))
        return accion
    }

    suspend fun decidir(id: String, decision: String, comentario: String? = null): JsonObject {
        val r = red ?: throw RedCaida("sin conexión")
        val card = r.decidir(id, decision, comentario)
        datos = datos.copy(tarjetas = datos.tarjetas + (id to card))
        if (card.txt("estado") != "pendiente") cancelarNotificada(id)
        return card
    }

    suspend fun revocarPermiso(id: String, motivo: String? = null): JsonObject {
        val r = red ?: throw RedCaida("sin conexión")
        val permiso = r.revocarPermiso(id, motivo)
        datos = datos.copy(permisos = datos.permisos + (id to permiso))
        return permiso
    }

    suspend fun rechazarDesdeAviso(id: String): Boolean = try {
        decidir(id, "rechazar", null)
        true
    } catch (_: Throwable) {
        false
    }
}
