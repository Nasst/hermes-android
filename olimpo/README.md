# Olimpo for Android

Cliente nativo (Kotlin + Jetpack Compose) para Olimpo, el sistema de agentes con asistente permanente y agentes privilegiados efímeros. Vive como módulo `:olimpo` en este repo, con su propio id `ar.casa.olimpo`, ícono, versión y tema oscuro fijo.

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

### Etapa 2 (pendiente)

Chat con varias conversaciones, respuestas en vivo, trabajo del agente plegable y tarjetas dentro del chat. La API de sesiones de Olimpo llega en M4; hasta entonces se desarrollará contra un servidor de prueba chico que respete los contratos de `docs/plan-implementacion.md` de Olimpo. Voz, fotos, archivos y lanzar agentes quedan para después.

## Seguridad y conexión

- El token se guarda cifrado con AES-GCM y una clave del Android Keystore; nunca se escribe en claro en preferencias ni en logs. La app no tiene `allowBackup`.
- La API administrativa de Olimpo escucha sólo en `127.0.0.1`. Para el teléfono se propone publicarla con Tailscale Serve y HTTPS, sin Funnel ni exponerla a internet, y sin tocar el puerto 9120 que usa Hermes:
  `tailscale serve --bg --https=443 http://127.0.0.1:8788` (no se ejecutó todavía; requiere OK de Santiago). Los contenedores de agentes no tienen ruta a la API administrativa.
- Hoy Olimpo tiene un solo token de administrador (que también maneja secretos). Hasta que Olimpo agregue un token de app propio, revocable y sin acceso a secretos, esta app se prueba sólo contra el daemon de prueba local con su token de admin.

### Pedido para Olimpo (otra sesión)

1. Token de app móvil: alta/listado/revocación por API admin (`POST/GET/DELETE /v1/tokens_app`), mostrado una sola vez y guardado como hash; misma cabecera `Authorization: Bearer`. Alcance: lectura de `salud`, `estado`, `eventos`, `tarjetas`, `permisos`, `acciones`, `tools`; decisión de tarjetas (`POST /v1/tarjetas/{id}/decidir`); revocación de permisos (`POST /v1/permisos/{id}/revocar`). Denegar `secretos` y gestión de tokens; al revocar, cortar SSE abiertos.
2. Filtro `?sesion_id=` en `GET /v1/tarjetas` (y opcional en `/v1/acciones`).
3. Para Etapa 2: API de sesiones y eventos `sesion.*` (`GET /v1/sesiones`, `POST /v1/asistente/sesiones`, `GET/POST /v1/sesiones/{id}/mensajes`, `POST /v1/sesiones/{id}/abortar`), accesible con el token de app.

## Desarrollo

Requiere JDK 25 y el SDK de Android (ver `local.properties`).

- `./gradlew :olimpo:testDevDebugUnitTest` corre los tests JVM de la lógica pura (parser SSE, modelo, completitud de tarjetas, eventos, detalle con texto corto/largo, contenido que no carga y tarjeta desconocida — en los cuatro casos Aprobar queda habilitado y en los dos últimos aparece el aviso).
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
- **No probado todavía** contra un token de app de Olimpo (no existe) ni contra la API de sesiones (Etapa 2, no existe aún); el servidor de prueba de Etapa 2 se agrega cuando empecemos esa etapa.

## Publicación (F-Droid)

Misma repo de F-Droid y misma `REPO_CLAVE`, con etiqueta propia `olimpo-vX.Y.Z` y workflow `.github/workflows/publicar-olimpo.yml`. La clave de firma **de la app Olimpo es nueva y separada** de la de Hermes (`OLIMPO_APP_CLAVE_BASE64` / `OLIMPO_APP_CLAVE` en el environment `publicar`); no se crea ninguna clave ni se publica nada hasta que Santiago lo pida. La metadata F-Droid de `ar.casa.olimpo` y el soporte multi-app de `publicar/armar.py` ya están preparados; el workflow y la página de Hermes conservan su comportamiento para etiquetas `v*`.
