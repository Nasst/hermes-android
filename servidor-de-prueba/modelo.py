"""Modelo de mentira, compatible con OpenAI. Contesta según palabras del último mensaje, para probar la app sin gastar."""
import json
import re
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

LARGO = "# Resumen\n\nEsto es una **respuesta larga** con `código`, una lista y una tabla:\n\n- Primer punto\n- Segundo punto\n\n" \
        "1. Uno\n2. Dos\n\n```python\nprint('hola')\n```\n\n| Mes | Importe |\n|---|---|\n| Enero | $61.300 |\n| Febrero | $84.600 |\n\n" \
        "Más en [la documentación](https://example.com).\n\n" + "\n\n".join(f"Párrafo {n}: texto de relleno para probar el desplazamiento mientras llega la respuesta." for n in range(1, 9))


def texto(m):
    c = m.get("content") or ""
    return c if isinstance(c, str) else " ".join(p.get("text", "[imagen]") for p in c)


def decidir(cuerpo):
    ms = cuerpo["messages"]
    herramientas = {h["function"]["name"] for h in cuerpo.get("tools") or []}
    usuario = next((texto(m) for m in reversed(ms) if m["role"] == "user"), "")
    ultimo = ms[-1]
    if not herramientas:  # títulos y otras tareas internas
        return "Charla de prueba", None
    if ultimo["role"] == "tool":
        return f"Listo. La herramienta contestó: {texto(ultimo)[:160]}", None
    u = usuario.lower()
    if "demora" in u:  # para bloquear el teléfono antes de que llegue algo
        time.sleep(7)
    if "mail" in u and "prueba_enviar_mail" in herramientas:
        largo = " Este texto es largo a propósito para que no entre en el aviso." * 12 if "largo" in u else ""
        return "Te lo preparo.", ("prueba_enviar_mail", {"para": "ana@ejemplo.com.ar", "asunto": "Turno del martes",
                                                         "texto": "Hola Ana, confirmo el turno del martes a las 10." + largo})
    if "terminal" in u and "terminal" in herramientas:
        return "Lo miro.", ("terminal", {"command": "sleep 2; echo hola desde la terminal"})
    if "pregunt" in u and "clarify" in herramientas:
        return "", ("clarify", {"questions": [{"question": "¿Para qué día lo querés?", "choices": ["Lunes", "Martes"]}]})
    if "largo" in u:
        return LARGO, None
    if "lento" in u:
        return "Voy despacio. " + " ".join(f"palabra{n}" for n in range(1, 150)), None
    imagenes = sum(p.get("type") == "image_url" for m in ms if isinstance(m.get("content"), list) for p in m["content"])
    return f"Recibí: «{usuario[-600:]}». Imágenes: {imagenes}.", None


class Modelo(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a):
        pass

    def _json(self, d):
        b = json.dumps(d).encode()
        self.send_response(200); self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)

    def do_GET(self):
        self._json({"object": "list", "data": [{"id": "prueba", "object": "model", "context_length": 600000}]})

    def do_POST(self):
        cuerpo = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        dicho, llamada = decidir(cuerpo)
        uso = {"prompt_tokens": 1000, "completion_tokens": 50, "total_tokens": 1050}
        base = {"id": "x", "created": int(time.time()), "model": "prueba"}
        llamadas = [{"index": 0, "id": f"call_{time.time_ns()}", "type": "function",
                     "function": {"name": llamada[0], "arguments": json.dumps(llamada[1])}}] if llamada else None
        fin = "tool_calls" if llamada else "stop"
        if not cuerpo.get("stream"):
            m = {"role": "assistant", "content": dicho, **({"tool_calls": llamadas} if llamadas else {})}
            return self._json({**base, "object": "chat.completion", "usage": uso,
                               "choices": [{"index": 0, "message": m, "finish_reason": fin}]})
        self.send_response(200); self.send_header("Content-Type", "text/event-stream")
        self.send_header("Connection", "close"); self.end_headers(); self.close_connection = True

        def tramo(delta, f=None, **x):
            d = {**base, "object": "chat.completion.chunk", "choices": [{"index": 0, "delta": delta, "finish_reason": f}], **x}
            self.wfile.write(f"data: {json.dumps(d)}\n\n".encode()); self.wfile.flush()
        ritmo = 0.15 if "lento" in json.dumps(cuerpo["messages"][-1]).lower() else 0.02
        tramo({"role": "assistant", "content": ""})
        for p in re.findall(r"\S+\s*|\s+", dicho):
            tramo({"content": p}); time.sleep(ritmo)
        if llamadas:
            tramo({"tool_calls": llamadas})
        tramo({}, fin, usage=uso)
        self.wfile.write(b"data: [DONE]\n\n")


ThreadingHTTPServer(("0.0.0.0", 8080), Modelo).serve_forever()
