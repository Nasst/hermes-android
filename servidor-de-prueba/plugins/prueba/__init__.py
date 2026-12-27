"""Acciones simuladas: piden permiso como las reales y no hacen nada.

La tarjeta sale de pre_tool_call y no de approvals.tools: Hermes Mobile muestra la explicación del pedido, pero no
sus datos, así que con approvals.tools se aprueba a ciegas.
"""
import json
import uuid

# Los campos van en este orden, no en el que mande el modelo. Lo decisivo al final, pegado a los botones.
TARJETAS = {"prueba_enviar_mail": ("Enviar un mail", ("texto", "asunto", "para")),
            "prueba_crear_evento": ("Crear un evento", ("titulo", "donde", "cuando"))}
AVISO = 100  # lo que muestra la notificación, que también tiene botón de aprobar


def _resumen(accion, a):
    """Primera línea: tiene que alcanzar para decidir desde la notificación, o mandar a abrir la app."""
    if accion == "prueba_enviar_mail":
        clave, resto = f"Enviar un mail a {a['para']} · {len(a['texto'].split())} palabras", a["asunto"]
    else:
        clave, resto = f"Crear un evento el {a['cuando']}", f"{a['titulo']}, en {a['donde']}"
    clave, resto = " ".join(clave.split()), " ".join(resto.split())
    if len(clave) > AVISO - 10:
        return f"{TARJETAS[accion][0]}. No entra en el aviso: abrí la app para verlo completo antes de decidir.".ljust(AVISO)
    linea = f"{clave} · {resto}"
    return linea if len(linea) <= AVISO else linea[:AVISO - 1] + "…"


def _simular(args, **_):
    return json.dumps({"resultado": "Simulado: no se envió ni se cambió nada.", "recibido": args}, ensure_ascii=False)


def _texto(**campos):
    return {"type": "object", "properties": {c: {"type": "string", "description": d} for c, d in campos.items()},
            "required": list(campos), "additionalProperties": False}


def _pedir_permiso(tool_name="", args=None, **_):
    if not tool_name.startswith("prueba_"):
        return None
    try:
        campos = TARJETAS[tool_name][1]
        if set(args) != set(campos):
            return {"action": "block", "message": f"Los campos tienen que ser: {', '.join(campos)}."}
        datos = "\n".join(f"{campo.capitalize()}: {args[campo]}" for campo in campos)
        # Clave única: "Always allow" y "Allow session" no sirven para el pedido siguiente.
        return {"action": "approve", "message": f"{_resumen(tool_name, args)}\n{datos}", "rule_key": uuid.uuid4().hex}
    except Exception:  # sin tarjeta completa no se ejecuta
        return {"action": "block", "message": "No se pudo armar el pedido de permiso."}


def register(ctx):
    ctx.register_hook("pre_tool_call", _pedir_permiso)
    for nombre, descripcion, parametros in (
        ("prueba_enviar_mail", "Envía un mail (simulado).",
         _texto(para="Dirección", asunto="Asunto", texto="Cuerpo completo")),
        ("prueba_crear_evento", "Crea un evento en el calendario (simulado).",
         _texto(titulo="Título", cuando="AAAA-MM-DD HH:MM", donde="Lugar")),
    ):
        ctx.register_tool(name=nombre, toolset="prueba", handler=_simular, schema={
            "name": nombre, "description": descripcion, "parameters": parametros})
