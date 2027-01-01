package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import kotlinx.coroutines.launch

object AvisosOlimpo {
    const val CANAL_TARJETAS = "tarjetas"
    const val CANAL_RESPUESTAS = "respuestas"
    const val ID_RESPUESTA = 8
    const val CANAL_SEGURIDAD = "seguridad"
    const val CANAL_CONEXION = "conexion"
    const val ACCION_RECHAZAR = "ar.casa.olimpo.RECHAZAR"

    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun canales(c: Context) {
        nm(c).createNotificationChannels(
            listOf(
                NotificationChannel(CANAL_TARJETAS, tx(Res.string.canal_tarjetas), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = tx(Res.string.canal_tarjetas_desc)
                },
                NotificationChannel(CANAL_RESPUESTAS, tx(Res.string.canal_respuestas), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CANAL_SEGURIDAD, tx(Res.string.canal_seguridad), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CANAL_CONEXION, tx(Res.string.canal_conexion), NotificationManager.IMPORTANCE_MIN),
            )
        )
    }

    fun etiquetaTipo(c: Context, tipo: String?): String = when (tipo) {
        "permiso" -> tx(Res.string.tipo_permiso)
        "acciones" -> tx(Res.string.tipo_acciones)
        "entorno" -> tx(Res.string.tipo_entorno)
        else -> tx(Res.string.tipo_desconocido, tipo ?: "?")
    }

    private fun abrirTarjeta(c: Context, id: String): PendingIntent {
        val intent = Intent(c, MainActivity::class.java)
            .setAction(MainActivity.ACCION_ABRIR_TARJETA)
            .putExtra(MainActivity.EXTRA_TARJETA, id)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            c, id.hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    fun notificarTarjeta(c: Context, card: kotlinx.serialization.json.JsonObject) {
        val id = card.txt("id") ?: return
        val resumen = resumenTarjeta(card).take(300)
        val tipo = etiquetaTipo(c, card.txt("tipo"))
        val cuerpo = if (resumen.isNotBlank()) "$tipo · $resumen" else tipo
        val titulo = tx(Res.string.notif_titulo)
        val abrir = abrirTarjeta(c, id)
        val n = Notification.Builder(c, CANAL_TARJETAS)
            .setSmallIcon(R.drawable.aviso_olimpo)
            .setColor(c.getColor(R.color.acento_olimpo))
            .setContentTitle(titulo)
            .setContentText(cuerpo)
            .setStyle(Notification.BigTextStyle().bigText(cuerpo))
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PRIVATE)

        val rechazar = PendingIntent.getBroadcast(
            c, id.hashCode() + 31,
            Intent(c, AccionRechazar::class.java).setAction(ACCION_RECHAZAR).putExtra(MainActivity.EXTRA_TARJETA, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        n.addAction(Notification.Action.Builder(null, tx(Res.string.rechazar), rechazar).setAuthenticationRequired(true).build())
        n.addAction(Notification.Action.Builder(null, tx(Res.string.revisar), abrir).setAuthenticationRequired(true).build())
        // A propósito no hay acción para aprobar desde el aviso: aprobar requiere ver la tarjeta completa.
        nm(c).notify(id.hashCode(), n.build())
    }

    fun notificarRespuesta(c: Context, charla: String, texto: String, titulo: String) {
        val intent = Intent(c, MainActivity::class.java).setAction(MainActivity.ACCION_ABRIR_CHAT).putExtra(MainActivity.EXTRA_CHARLA, charla)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val abrir = PendingIntent.getActivity(c, charla.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val plano = Markdown.plano(texto).take(600)
        nm(c).notify(
            charla,
            ID_RESPUESTA,
            Notification.Builder(c, CANAL_RESPUESTAS)
                .setSmallIcon(R.drawable.aviso_olimpo)
                .setColor(c.getColor(R.color.acento_olimpo))
                .setContentTitle(titulo)
                .setContentText(plano)
                .setStyle(Notification.BigTextStyle().bigText(plano))
                .setContentIntent(abrir)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .build(),
        )
    }

    fun notificarSecreto(c: Context, texto: String) {
        val intent = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        nm(c).notify(
            9,
            Notification.Builder(c, CANAL_SEGURIDAD)
                .setSmallIcon(R.drawable.aviso_olimpo)
                .setColor(c.getColor(R.color.acento_olimpo))
                .setContentTitle(tx(Res.string.notif_secreto))
                .setContentText(texto)
                .setStyle(Notification.BigTextStyle().bigText(texto))
                .setContentIntent(PendingIntent.getActivity(c, 9, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .build(),
        )
    }

    fun cancelarRespuesta(c: Context) = nm(c).activeNotifications.filter { it.id == ID_RESPUESTA }.forEach { nm(c).cancel(it.tag, it.id) }

    fun cancelarTarjeta(c: Context, id: String) {
        nm(c).cancel(id.hashCode())
    }

    fun borrarTodo(c: Context) {
        nm(c).cancelAll()
    }

    fun notificarFalloRechazo(c: Context) {
        val intent = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val abrir = PendingIntent.getActivity(c, 999, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(c, CANAL_TARJETAS)
            .setSmallIcon(R.drawable.aviso_olimpo)
            .setColor(c.getColor(R.color.acento_olimpo))
            .setContentTitle(tx(Res.string.notif_rechazo_fallo))
            .setContentText(tx(Res.string.notif_rechazo_fallo_desc))
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        nm(c).notify(999, n)
    }
}

class AccionRechazar : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != AvisosOlimpo.ACCION_RECHAZAR) return
        val id = i.getStringExtra(MainActivity.EXTRA_TARJETA) ?: return
        val pendiente = goAsync()
        Nucleo.alcance.launch {
            try {
                if (!Nucleo.rechazarDesdeAviso(id)) AvisosOlimpo.notificarFalloRechazo(c)
            } finally {
                pendiente.finish()
            }
        }
    }
}

/** Conexión en segundo plano mediante SSE, para que las notificaciones lleguen con la app cerrada. */
class ServicioConexion : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val notif = Notification.Builder(this, AvisosOlimpo.CANAL_CONEXION)
            .setSmallIcon(R.drawable.aviso_olimpo)
            .setColor(getColor(R.color.acento_olimpo))
            .setContentTitle(tx(Res.string.notif_conexion))
            .setOngoing(true)
            .build()
        startForeground(7, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING)
        Nucleo.iniciar(PlataformaAndroid(applicationContext))
        Nucleo.asegurarConexionActiva()
        return START_STICKY
    }

    companion object {
        fun ajustar(c: Context) {
            if (Nucleo.configurado && Nucleo.segundoPlano) {
                runCatching { c.startForegroundService(Intent(c, ServicioConexion::class.java)) }
            } else {
                runCatching { c.stopService(Intent(c, ServicioConexion::class.java)) }
            }
        }
    }
}

class ArranqueOlimpo : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Nucleo.iniciar(PlataformaAndroid(c.applicationContext))
        if (Nucleo.configurado && Nucleo.segundoPlano) ServicioConexion.ajustar(c)
    }
}

class AppOlimpo : android.app.Application() {
    override fun onCreate() {
        super.onCreate()
        kotlin.concurrent.thread { cargarTextos() }
        AvisosOlimpo.canales(this)
        Nucleo.iniciar(PlataformaAndroid(this))
    }
}
