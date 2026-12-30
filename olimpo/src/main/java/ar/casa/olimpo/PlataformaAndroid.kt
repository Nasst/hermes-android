package ar.casa.olimpo

import android.content.Context
import kotlinx.serialization.json.JsonObject

class PlataformaAndroid(private val app: Context) : Plataforma {
    private val prefs by lazy { app.getSharedPreferences("olimpo", Context.MODE_PRIVATE) }
    private val caja by lazy { CajaSegura(app) }

    // Las primeras versiones guardaban cada valor con su tipo.
    override fun leer(clave: String): String? = when (val v = prefs.all[clave]) {
        is Set<*> -> v.joinToString("\n")
        else -> v?.toString()
    }

    override fun guardar(vararg valores: Pair<String, String?>) = prefs.edit().apply {
        valores.forEach { (k, v) -> if (v == null) remove(k) else putString(k, v) }
    }.apply()

    override fun leerToken() = caja.leer()
    override fun guardarToken(token: String) = caja.guardar(token)
    override fun borrarToken() = caja.borrar()
    override fun ajustarSegundoPlano() = ServicioConexion.ajustar(app)
    override fun avisarTarjeta(card: JsonObject) = AvisosOlimpo.notificarTarjeta(app, card)
    override fun avisarRespuesta(texto: String) = AvisosOlimpo.notificarRespuesta(app, texto)
    override fun cancelarTarjeta(id: String) = AvisosOlimpo.cancelarTarjeta(app, id)
    override fun borrarAvisos() = AvisosOlimpo.borrarTodo(app)
}
