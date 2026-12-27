import asyncio, base64, http.cookiejar, json, sys, urllib.request as u, uuid, websockets
B = "http://127.0.0.1:9120"
jar = http.cookiejar.CookieJar(); op = u.build_opener(u.HTTPCookieProcessor(jar))
def http(r, d=None):
    try: return json.load(op.open(u.Request(B + r, None if d is None else json.dumps(d).encode(), {"Content-Type": "application/json"})))
    except u.HTTPError as e: return e.code, e.read()[:300]
http("/auth/password-login", {"provider": "basic", "username": "prueba", "password": "prueba-local-1234567890"})
print("files", json.dumps(http("/api/files"))[:500])
png = base64.b64encode(open(sys.argv[1], "rb").read()).decode()
CALLA = {"message.delta", "thinking.delta", "session.info", "sessions.changed", "platforms.changed", "projects.changed", "agent.step", "gateway.ready"}
async def main():
    async with websockets.connect(B.replace("http", "ws") + "/api/ws?ticket=" + http("/api/auth/ws-ticket", {})["ticket"], max_size=None) as ws:
        n = 0; esperas = {}; gen = {}
        async def leer():
            async for m in ws:
                d = json.loads(m)
                if "id" in d and "method" not in d: esperas.pop(d["id"]).set_result(d); continue
                p = d.get("params", {}); t = p.get("type")
                if t in CALLA: continue
                print("<<", t or d.get("method"), json.dumps(p.get("payload", p), ensure_ascii=False)[:900])
                if t == "approval.request":
                    asyncio.create_task(pedir("approval.respond", session_id=p["session_id"], execution_generation=p["execution_generation"], prompt_id=p["payload"]["prompt_id"], choice="once"))
                if t == "clarify.request":
                    asyncio.create_task(pedir("clarify.respond", session_id=p["session_id"], execution_generation=p["execution_generation"], prompt_id=p["payload"]["prompt_id"], answer="Martes"))
        async def pedir(met, **p):
            nonlocal n; n += 1; f = esperas[n] = asyncio.get_running_loop().create_future()
            await ws.send(json.dumps({"jsonrpc": "2.0", "id": n, "method": met, "params": p}))
            r = await asyncio.wait_for(f, 20); print(">>", met, json.dumps(r, ensure_ascii=False)[:700 if met != "session.resume" else 5000]); return r.get("result")
        asyncio.create_task(leer())
        s = await pedir("session.create", request_id=str(uuid.uuid4()), source="gui"); sid = s["session_id"]
        async def decir(t, espera=5, **k):
            print("\n==", t); await pedir("prompt.submit", session_id=sid, text=t, submission_id=str(uuid.uuid4()), **k); await asyncio.sleep(espera)
        await decir("mandá un mail")
        await decir("preguntame")
        await decir("usá la terminal", 6)
        a = await pedir("image.attach_bytes", session_id=sid, content_base64=png, filename="foto.png")
        await decir("qué ves", 4, attachments=[{"path": a["path"], "mime": a["mime"]}])
        f = await pedir("file.attach", session_id=sid, data_url="data:text/plain;base64," + base64.b64encode(b"hola").decode(), name="nota.txt")
        await decir("archivo " + f["ref_text"], 3)
        await decir("lento", 3)
        r = await pedir("session.resume", session_id=sid, omit_messages=True)
        await pedir("session.interrupt", session_id=sid, execution_generation=r["execution_generation"])
        await asyncio.sleep(2)
        await pedir("session.list", scope="stored", limit=5, picker=True); await pedir("session.list", scope="live"); await pedir("session.resume", session_id=sid)
asyncio.run(main())
