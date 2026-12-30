# Olimpo for Android and desktop

Cliente nativo (Kotlin + Compose Multiplatform) para Olimpo, el sistema de agentes con asistente permanente y agentes privilegiados efímeros. Tiene su propio id `ar.casa.olimpo`, ícono, versión y tema oscuro fijo.

| Módulo | Qué tiene |
|---|---|
| `:comun` | Lógica, conexión, pantallas y textos. `jvmComun` lo usan las dos apps; lo propio de cada sistema va detrás de `Plataforma` y `Adaptacion.kt`. |
| `:olimpo` | App Android: avisos, servicio en segundo plano y token en el Keystore. |
| `:escritorio` | App de Windows: ventana, ícono junto al reloj, avisos y token cifrado con DPAPI. |

Compose Resources 1.13.0 puede bloquear el hilo principal si dibuja un texto sin cargar desde una corrutina `Unconfined` o `Main.immediate`; por eso las dos apps llaman a `cargarTextos()` al arrancar.

## Estado

### Etapa 1 (implementada y probada en emulador contra un daemon Olimpo real)

- Conexión con dirección y token de la API administrativa.
- Tarjetas pendientes en cola, en vivo por SSE (`/v1/eventos` con `desde_seq`), con reconexión y snapshot de resincronización (`/v1/estado`).
- Detalle de tarjeta con todos los datos que vengan de la API (sin fijar herramientas, operaciones ni alcances en el código), motivo del asistente aparte y marcado como texto no confiable.
- Detalle pensado para decidir: arriba qué va a hacer, a quién, el contenido, si lleva adjuntos, el motivo del asistente y hasta cuándo vale; IDs, hash y JSON van plegados en **Detalles técnicos**. Fechas amigables («mañana 14:54») y estados en castellano claro; los campos desconocidos se muestran tal como llegan.
- El contenido se pide completo a `GET /v1/acciones/{id}` (sus `argumentos`): si es corto se ve entero; si es largo se muestran las primeras líneas con un botón **Ver mail completo** (o **Ver contenido completo** si la operación no es de correo) que abre un lector a pantalla completa. **Aprobar** y **Rechazar** quedan fijos abajo, siempre visibles. Rechazo con comentario opcional.
- **La app informa, no bloquea**: una tarjeta pendiente siempre se puede aprobar, también si el tipo es desconocido, la tarjeta está incompleta o no se pudo cargar el contenido. En esos casos se muestra un aviso claro junto con los datos disponibles y Aprobar sigue habilitado.
- Permisos vigentes con alcance, origen, vencimiento y usos; se pueden revocar. Los permisos de lectura que llegan sin `desde`/`hasta` no se marcan como incompletos: se muestra «Dura 30 minutos desde que aprobás» según `vigencia_por_defecto_seg`. El origen `tipo_agente` se muestra como «De fábrica» y un vencimiento en el año 2999 como «Sin vencimiento».
- Acciones con su estado; `resultado_incierto` se destaca con borde y aviso propios.
- Notificaciones de tarjetas nuevas, también con la app cerrada (servicio en primer plano + SSE). Desde la notificación se puede **Revisar** (abre el detalle) o **Rechazar**; no hay acción para aprobar.
- Ante eventos desconocidos no falla: refresca el snapshot y sigue.

### Chat

Conversación con el asistente, con sus pasos, cortar la respuesta, tarjetas pendientes a mano y aviso cuando contesta con la app cerrada. Faltan varias conversaciones, respuestas en vivo, voz, fotos, archivos y lanzar agentes.

### Escritorio

En una ventana ancha, el chat va a la izquierda y las tarjetas, permisos y acciones a la derecha. Enter manda, Shift+Enter baja de línea y Escape vuelve atrás. Al cerrarla queda junto al reloj. Sólo Windows por ahora.

## Seguridad y conexión

- El token se guarda cifrado con AES-GCM y una clave del Android Keystore; nunca se escribe en claro en preferencias ni en logs. La app no tiene `allowBackup`.
- La API administrativa de Olimpo escucha sólo en `127.0.0.1`. Para el teléfono se propone publicarla con Tailscale Serve y HTTPS, sin Funnel ni exponerla a internet, y sin tocar el puerto 9120 que usa Hermes:
  `tailscale serve --bg --https=443 http://127.0.0.1:8788` (no se ejecutó todavía; requiere OK de Santiago). Los contenedores de agentes no tienen ruta a la API administrativa.
- Cada equipo usa su propio token de app (`olimpo app crear <nombre>`), revocable y sin acceso a secretos. Con `--secretos` puede cargarlos, reemplazarlos y borrarlos, nunca leerlos; en Android cada cambio pide huella o PIN.
- En Windows el token se guarda en `%APPDATA%\Olimpo\token`, cifrado para ese usuario.

## Desarrollo

Requiere JDK 25 y el SDK de Android (ver `local.properties`).

- `./gradlew :comun:escritorioTest :escritorio:test` corre los tests de la lógica compartida y de lo propio de escritorio.
- `escritorio/instalar.ps1` compila e instala la app de Windows para el usuario actual; `./gradlew :escritorio:run` la corre sin instalar. `OLIMPO_APP_DATOS` cambia la carpeta de ajustes, para probar aparte.
- `./gradlew :olimpo:assembleDevDebug` compila la variante de desarrollo.
- `./probar-inalambrico.sh [IP:PUERTO]` (o `.\probar-inalambrico.ps1`) compila, corre los tests e instala por ADB inalámbrico (o en el emulador conectado) el APK `ar.casa.olimpo.dev` **Olimpo dev**, que convive con la estable `ar.casa.olimpo` **Olimpo**.

### Daemon Olimpo de prueba

No se modifica el checkout de Olimpo del proyecto: se clona aparte y se levanta con otros puertos, otra carpeta de datos y `--tools-demo`:

```powershell
git clone <ruta-a-olimpo> otra-carpeta\olimpo-prueba
cd otra-carpeta\olimpo-prueba
python -m olimpo_daemon --dir-datos ..\datos-prueba --host 127.0.0.1 --puerto 18788 `
  --host-gateway 127.0.0.1 --puerto-gateway 18787 --tools-demo --espera-max-seg 0.5
```

Desde el emulador la dirección es `http://10.0.2.2:18788`; el token es el de `datos-prueba/admin_token` de ese daemon de prueba. Los datos de prueba (mails, tarjetas, permisos, acciones) son ficticios.

### Qué está probado y contra qué

- Tests unitarios JVM con `kotlinx.serialization` puro (`ModeloTest`).
- En emulador Android 35 contra un clon real de Olimpo en M3 (`--tools-demo`): login, tarjetas en vivo por SSE, aprobación y rechazo con comentario, permiso revocado, acciones con `resultado_incierto` destacado, notificación con la app cerrada, rechazo desde la notificación (sin abrir la app; sin acción de aprobar), reconexión con daemon reiniciado y evento reproducido por `desde_seq`, tarjeta incompleta y tarjeta desconocida con aviso y Aprobar habilitado igual, falla al cargar el contenido de la acción con aviso y Aprobar habilitado, detalle de mail largo con lector completo, pago y pedido de permiso, token cifrado y ausente de preferencias en claro y de logcat.
- Escritorio, contra Olimpo en contenedores con un modelo simulado: conectar, conversar, cortar, aprobar una tarjeta, aviso con la ventana cerrada, segunda apertura y consumo en reposo.

## Publicación

Una sola publicación sirve para las dos apps:

1. Cambiar `olimpoVersion` en `gradle.properties` y commitear.
2. Subir la etiqueta `olimpo-vX.Y.Z`.

`.github/workflows/publicar-olimpo.yml` prueba, compila y firma. El APK va al mismo repo de F-Droid que Hermes; el paquete de Windows, a la versión de GitHub. Publicar requiere OK de Santiago.

**Windows se actualiza sola.** Al abrir y cada una hora busca en las versiones de GitHub una `olimpo-v*` más nueva. Comprueba la firma Ed25519 del manifiesto (`olimpo-windows.json`) y el SHA-256 del paquete, lo deja al lado de la instalada y muestra el aviso. Al tocarlo se cierra, `actualizar.ps1` intercambia las carpetas y la vuelve a abrir. Si la nueva no abre en un minuto, vuelve la anterior y no se ofrece más esa versión (`version-fallida` en `%APPDATA%\Olimpo`). Sólo anda instalada, no desde Gradle.

**Claves.** `publicar/crear-claves-olimpo.sh` crea en `~/claves-olimpo-app` la de Android (separada de la de Hermes) y la de Windows; con `subir` las carga en el environment `publicar` (`OLIMPO_APP_CLAVE_BASE64`, `OLIMPO_APP_CLAVE`, `OLIMPO_WINDOWS_CLAVE`). Sin ellas no se puede actualizar lo instalado: guardar una copia. Los environments `publicar` y `github-pages` tienen que aceptar etiquetas `olimpo-v*`.
