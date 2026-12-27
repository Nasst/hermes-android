"""Habla con Hermes como lo hace la app, para ver el protocolo. Uso: python sonda.py "mensaje" [once|deny]"""
import asyncio, http.cookiejar, json, sys, urllib.request as u, uuid
import websockets
B = "http://127.0.0.1:9120"
jar = http.cookiejar.CookieJar(); op = u.build_opener(u.HTTPCookieProcessor(jar))
def post(r, d=None):
    q = u.Request(B + r, json.dumps(d or {}).encode(), {"Content-Type": "application/json", "Origin": B})
    return json.load(op.open(q))
async def main(texto, eleccion="once"):
    print(json.load(op.open(B + "/api/auth/providers")))
    print(post("/auth/password-login", {"provider": "basic", "username": "prueba", "password": "prueba-local-1234567890"}), [(c.name, c.expires) for c in jar])
    t = post("/api/auth/ws-ticket")
    async with websockets.connect(B.replace("http", "ws") + "/api/ws?ticket=" + t["ticket"], origin=B, max_size=None) as ws:
        n = 0; esperas = {}
        async def leer():
            async for m in ws:
                d = json.loads(m)
                if "id" in d and "method" not in d and d["id"] in esperas: esperas.pop(d["id"]).set_result(d)
                else:
                    print("<<", m[:1500])
                    if d.get("method") == "approval" and "id" in d:
                        await ws.send(json.dumps({"jsonrpc": "2.0", "id": d["id"], "result": {"choice": eleccion}}))
        async def pedir(met, **p):
            nonlocal n; n += 1; f = esperas[n] = asyncio.get_running_loop().create_future()
            await ws.send(json.dumps({"jsonrpc": "2.0", "id": n, "method": met, "params": p}))
            r = await asyncio.wait_for(f, 20); print(">>", met, json.dumps(r, ensure_ascii=False)[:2500]); return r.get("result")
        l = asyncio.create_task(leer())
        await asyncio.sleep(1)
        s = await pedir("session.create", request_id=str(uuid.uuid4()), source="gui")
        sid = s["session_id"]
        await pedir("prompt.submit", session_id=sid, text=texto, submission_id=str(uuid.uuid4()))
        await asyncio.sleep(9)
        await pedir("session.list", scope="stored", limit=5, picker=True)
        await pedir("session.resume", session_id=sid)
        l.cancel()
asyncio.run(main(*sys.argv[1:]))
