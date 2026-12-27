package ar.casa.hermes

import android.app.*
import android.app.RemoteInput
import android.content.*
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.IBinder
import kotlinx.coroutines.launch

object Avisos {
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun canales(c: Context) = nm(c).createNotificationChannels(listOf(
        NotificationChannel("aprobar", tx(R.string.canal_aprobar), NotificationManager.IMPORTANCE_HIGH).apply { description = tx(R.string.canal_aprobar_d) },
        NotificationChannel("respuestas", tx(R.string.canal_respuestas), NotificationManager.IMPORTANCE_DEFAULT),
        NotificationChannel("silencioso", tx(R.string.canal_silencioso), NotificationManager.IMPORTANCE_LOW).apply { description = tx(R.string.canal_silencioso_d) },
        NotificationChannel("conexion", tx(R.string.canal_conexion), NotificationManager.IMPORTANCE_MIN),
    ))

    /** Con la app a la vista no hace falta tapar la pantalla: el botón de chats ya muestra que algo espera. */
    private fun canal(c: String) = if (Nucleo.visible) "silencioso" else c

    fun abrir(c: Context, sid: String?): PendingIntent = PendingIntent.getActivity(c, sid.hashCode(),
        Intent(c, MainActivity::class.java).setAction("abrir").setData(Uri.parse("hermes:${sid.orEmpty()}")).putExtra("sid", sid).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun accion(c: Context, que: String, clave: String, mutable: Boolean = false, f: Intent.() -> Unit) = PendingIntent.getBroadcast(c, 0,
        Intent(c, Acciones::class.java).setAction(que).setData(Uri.parse("hermes:$que/$clave")).apply(f),
        PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE)

    private fun base(c: Context, canal: String, titulo: String, texto: String, sid: String) = Notification.Builder(c, canal)
        .setSmallIcon(R.drawable.aviso).setColor(c.getColor(R.color.rosa)).setContentTitle(titulo).setContentText(texto)
        .setStyle(Notification.BigTextStyle().bigText(texto)).setContentIntent(abrir(c, sid)).setAutoCancel(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)

    /**
     * Desde el aviso se puede rechazar, pero no aprobar: Android lo muestra resumido con los botones a la vista, y se podría
     * aprobar sin haber leído todo. «Ver y aprobar» pide desbloquear y abre la tarjeta entera.
     */
    fun tarjeta(c: Context, sid: String, titulo: String, t: Tarjeta) {
        val nombre = if (t.esPregunta) tx(R.string.te_pregunta) else tx(R.string.necesito_aprobacion)
        val n = base(c, canal("aprobar"), nombre, t.texto.take(400) + if (t.texto.length > 400) "…" else "", sid).setSubText(titulo.take(40)).setCategory(Notification.CATEGORY_REMINDER)
            .setPublicVersion(Notification.Builder(c, "aprobar").setSmallIcon(R.drawable.aviso).setColor(c.getColor(R.color.rosa)).setContentTitle(nombre).setContentText(tx(R.string.desbloquea)).build())
        if (t.vence > 0) n.setTimeoutAfter((t.vence - System.currentTimeMillis()).coerceAtLeast(1000))
        if (!t.esPregunta) n.addAction(Notification.Action.Builder(null, tx(R.string.rechazar), accion(c, "rechazar", t.id) {
            putExtra("sid", sid); putExtra("tarjeta", t.id); putExtra("generacion", t.generacion)
        }).setAuthenticationRequired(true).build())
        n.addAction(Notification.Action.Builder(null, if (t.esPregunta) tx(R.string.contestar) else tx(R.string.ver_y_aprobar), abrir(c, sid)).setAuthenticationRequired(true).build())
        nm(c).notify(t.id, 1, n.build())
    }

    fun respuesta(c: Context, sid: String, titulo: String, texto: String) {
        val r = RemoteInput.Builder("texto").setLabel(tx(R.string.escribile)).build()
        nm(c).notify(sid, 1, base(c, canal("respuestas"), titulo, Markdown.plano(texto).take(500), sid)
            .addAction(Notification.Action.Builder(null, tx(R.string.responder), accion(c, "responder", sid, true) { putExtra("sid", sid) }).addRemoteInput(r).setAuthenticationRequired(true).build())
            .build())
    }

    fun fallo(c: Context, sid: String, clave: String) =
        nm(c).notify(clave, 1, base(c, "aprobar", tx(R.string.no_llego_respuesta), tx(R.string.no_llego_respuesta_d), sid).build())

    fun borrar(c: Context, clave: String?) { if (clave != null) nm(c).cancel(clave, 1) }
    fun borrarTodo(c: Context) = nm(c).cancelAll()
}

class Acciones : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val sid = i.getStringExtra("sid") ?: return
        val tarjeta = i.getStringExtra("tarjeta")
        val texto = RemoteInput.getResultsFromIntent(i)?.getCharSequence("texto")?.toString()
        if (tarjeta == null && texto.isNullOrBlank()) return
        val espera = goAsync()
        Nucleo.alcance.launch {
            try { if (!Nucleo.desdeAviso(sid, tarjeta, i.getIntExtra("generacion", 0), texto)) Avisos.fallo(c, sid, tarjeta ?: sid) }
            finally { espera.finish() }
        }
    }
}

/** Mantiene la conexión con la app cerrada. Es opcional: se prende en Ajustes. */
class Servicio : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        startForeground(7, Notification.Builder(this, "conexion").setSmallIcon(R.drawable.aviso).setContentTitle(tx(R.string.puede_avisarte)).setContentIntent(Avisos.abrir(this, Nucleo.actual)).setOngoing(true).build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING)
        return START_STICKY
    }
    companion object {
        fun ajustar(c: Context) {
            val i = Intent(c, Servicio::class.java)
            if (Nucleo.segundoPlano) runCatching { c.startForegroundService(i) } else c.stopService(i)
        }
    }
}

class Arranque : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (Nucleo.segundoPlano) Servicio.ajustar(c) } }
