"""Mensajes de voz. La app oficial 1.0.0 manda el audio y este aviso, sin pedirle a Hermes que lo transcriba.

Si una versión nueva de la app manda el texto, el aviso no viene y esto no hace nada.
"""
import logging
import re

AVISO = "[voice message could not be transcribed automatically; the audio is attached above]"
AUDIO = re.compile(r"^MEDIA:(/opt/data/(?:attachments|images/adjuntos)/voice-message-[0-9a-f-]+\.\w+)$", re.M)
ENCABEZADO = ("[Transcripción del mensaje de voz de la persona. Es su mensaje: respondé a esto. El aviso de arriba ya no vale "
              "y no hace falta abrir el audio.]")
FALLO = ("[Se intentó transcribir {} y no salió texto. Decíselo y pedile que lo repita o lo escriba. "
         "No busques el archivo: con tus herramientas no lo podés escuchar.]")
log = logging.getLogger(__name__)


def register(ctx):
    def transcribir(user_message=None, **_):
        if not isinstance(user_message, str) or AVISO not in user_message:
            return None
        rutas = list(dict.fromkeys(AUDIO.findall(user_message)))
        textos = []
        for ruta in rutas:
            try:
                textos.append(ctx.media.transcribe(ruta).text.strip())
            except Exception:  # sin texto, Hermes tiene que saberlo igual
                log.exception("No se pudo transcribir %s", ruta)
        textos = [t for t in textos if t]
        log.info("Mensaje de voz: %d audios, %d con texto", len(rutas), len(textos))
        partes = [ENCABEZADO, *textos] if textos else []
        if not textos or len(textos) < len(rutas):
            partes.append(FALLO.format("otro audio del mismo mensaje" if textos else "el audio"))
        return {"context": "\n".join(partes)}

    ctx.register_hook("pre_llm_call", transcribir)
