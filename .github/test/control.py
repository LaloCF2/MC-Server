"""Control a distancia de CubeHost, hecho aparte para probar que Android y iPhone hablan igual.

  control.py relevos                      ¿qué servidores de relevo contestan y cuánto tardan?
  control.py controlar <enlace> <orden…>  hace de aparato que controla
  control.py probar <enlace>              enciende, manda comandos y apaga un CubeHost de verdad
  control.py modem <ip> <segundos>        hace de módem que abre puertos (UPnP)
  control.py servir <segundos>            hace de servidor: imprime su enlace y contesta

Todo va cifrado de punta a punta (AES-256-GCM). La clave solo viaja en el enlace o el QR; el relevo ve bytes sin sentido.
"""
import base64, hashlib, hmac, json, os, queue, socket, ssl, struct, sys, threading, time, urllib.parse
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

RELEVOS = ["mqtts://broker.emqx.io:8883", "mqtts://broker.hivemq.com:8883"]
b64 = lambda b: base64.urlsafe_b64encode(b).decode().rstrip("=")
unb64 = lambda s: base64.urlsafe_b64decode(s + "=" * (-len(s) % 4))

class Sello:
    def __init__(self, k):
        m = lambda t: hmac.new(k, t.encode(), hashlib.sha256).digest()
        self.tema = "cubehost/1/" + m("tema")[:16].hex()
        self.h, self.c = AESGCM(m("a-anfitrion")), AESGCM(m("a-control"))
    def cerrar(self, al_anfitrion, o):
        n = os.urandom(12); return n + (self.h if al_anfitrion else self.c).encrypt(n, json.dumps(o).encode(), None)
    def abrir(self, al_anfitrion, d):
        try: return json.loads((self.h if al_anfitrion else self.c).decrypt(d[:12], d[12:], None))
        except Exception: return None

class Mqtt:
    def __init__(self, url, temas, recibe):
        u = urllib.parse.urlparse(url); self.recibe, self.url = recibe, url
        s = socket.create_connection((u.hostname, u.port), 12)
        if u.scheme == "mqtts": s = ssl.create_default_context().wrap_socket(s, server_hostname=u.hostname)
        self.s, self.lock = s, threading.Lock()
        txt = lambda t: struct.pack("!H", len(t)) + t.encode()
        self.envia(0x10, txt("MQTT") + bytes([4, 2]) + struct.pack("!H", 60) + txt("cube" + os.urandom(8).hex()))
        t, d = self.lee(); assert t == 0x20 and d[1] == 0, (t, d)
        self.envia(0x82, b"\0\1" + b"".join(txt(x) + b"\0" for x in temas))
        t, d = self.lee(); assert t == 0x90, (t, d)
        s.settimeout(None); threading.Thread(target=self.ciclo, daemon=True).start(); threading.Thread(target=self.late, daemon=True).start()
    def envia(self, t, d):
        n, L = len(d), b""
        while True:
            b, n = n % 128, n // 128; L += bytes([b | (128 if n else 0)])
            if not n: break
        with self.lock: self.s.sendall(bytes([t]) + L + d)
    def exacto(self, n):
        r = b""
        while len(r) < n:
            x = self.s.recv(n - len(r))
            if not x: raise EOFError
            r += x
        return r
    def lee(self):
        t = self.exacto(1)[0]; n = k = 0
        while True:
            b = self.exacto(1)[0]; n |= (b & 127) << k; k += 7
            if b < 128: return t, self.exacto(n)
    def ciclo(self):
        try:
            while True:
                t, d = self.lee()
                if t >> 4 == 3:
                    n = struct.unpack("!H", d[:2])[0]; self.recibe(self, d[2:2 + n].decode(), d[2 + n:])
        except Exception as e: print("relevo caído", self.url, repr(e)[:80], flush=True)
    def late(self):
        while True:
            time.sleep(40)
            try: self.envia(0xC0, b"")
            except Exception: return
    def publica(self, tema, d): self.envia(0x30, struct.pack("!H", len(tema)) + tema.encode() + d)

def leer_enlace(s):
    q = dict(urllib.parse.parse_qsl(urllib.parse.urlparse(s.strip()).query)); return unb64(q["k"]), q

def conectar(relevos, temas, recibe):
    out = []
    for r in relevos:
        try: out.append(Mqtt(r, temas, recibe))
        except Exception as e: print("no conecta", r, repr(e)[:120], flush=True)
    return out

class Control:
    def __init__(self, enlace, nombre="Prueba"):
        k, q = leer_enlace(enlace); self.x = Sello(k); self.nombre = nombre
        self.c, self.s, self.n, self.last, self.quien = b64(os.urandom(9)), "", 0, 0, {}
        self.est, self.lineas, self.resp, self.hola, self.via = {}, [], {}, threading.Event(), None
        self.rel = conectar([q["b"]] if q.get("b") else RELEVOS, [self.x.tema + "/c"], self.recibe)
        for _ in range(8):
            self.q = b64(os.urandom(9))
            for m in self.rel: self.pub({"op": "hola", "c": self.c, "q": self.q, "name": nombre, "l": 0}, m)
            if self.hola.wait(4): break
        threading.Thread(target=self.vive, daemon=True).start()
    def pub(self, o, m=None): (m or self.via).publica(self.x.tema + "/h", self.x.cerrar(True, o))
    def vive(self):
        while True: time.sleep(10); self.manda("vivo")
    def recibe(self, m, tema, d):
        o = self.x.abrir(False, d)
        if not o: return
        if o["op"] == "hola" and o.get("q") == self.q:
            if not self.hola.is_set(): self.via = m; self.s = o["s"]; self.quien = o; self.hola.set()
        elif o.get("s") != self.s: return
        elif o["op"] == "est": self.est = o
        elif o["op"] == "log":
            for i, n, l, t in o["ls"]:
                if i > self.last: self.last = i; self.lineas.append(t)
        elif o["op"] == "ok": self.resp[o["r"]] = o
    def manda(self, op, **a):
        self.n += 1; self.pub({"op": op, "c": self.c, "s": self.s, "n": self.n, "l": self.last, **a}); return self.n
    def pide(self, op, t=15, **a):
        n = self.manda(op, **a); end = time.time() + t
        while time.time() < end:
            if n in self.resp: return self.resp[n]
            time.sleep(0.05)
        return None

class Servidor:
    """Un servidor de mentiras, para probar la app que controla."""
    def __init__(self, nombre="Teléfono de casa", full=True):
        self.k = os.urandom(32); self.x = Sello(self.k); self.s, self.n = b64(os.urandom(9)), 0
        self.enlace = f"cubehost://control?v=1&k={b64(self.k)}&n={urllib.parse.quote(nombre)}&r={'full' if full else 'view'}"
        self.nombre, self.st, self.lineas, self.vistos, self.ordenes, self.via, self.enviado = nombre, "off", [], set(), [], None, 0
        self.di("[14:00:00 INFO]: Servidor de prueba"); self.rel = conectar(RELEVOS, [self.x.tema + "/h"], self.recibe)
        threading.Thread(target=self.ciclo, daemon=True).start()
    def di(self, t, l="info"): self.lineas.append([len(self.lineas) + 1, len(self.lineas) + 1, l, t])
    def pub(self, o, m=None):
        self.n += 1; (m or self.via).publica(self.x.tema + "/c", self.x.cerrar(False, {**o, "s": self.s, "n": self.n}))
    def recibe(self, m, tema, d):
        o = self.x.abrir(True, d)
        if not o: return
        if o["op"] == "hola":
            self.via = m; self.enviado = o.get("l", 0); self.pub({"op": "hola", "q": o["q"], "name": self.nombre, "full": True, "app": "1.1.0", "plat": "Prueba"}, m); self.estado(); return
        if o.get("s") != self.s: self.pub({"op": "nuevo", "c": o.get("c")}, m); return
        k = (o["c"], o["n"])
        if k in self.vistos: return
        self.vistos.add(k); self.via = m
        if o["op"] == "vivo": return
        self.ordenes.append((o["op"], o.get("cmd", ""))); print("ORDEN", o["op"], o.get("cmd", ""), flush=True); out = []
        if o["op"] == "enc": self.st = "starting"; self.di("[14:01:00 INFO]: Starting minecraft server version 26.3"); threading.Timer(4, self.listo).start()
        if o["op"] == "apa": self.st = "off"; self.di("Servidor apagado", "system")
        if o["op"] == "cmd":
            out = ["There are 2 of a max of 10 players online: .LaloCF, Steve"] if o["cmd"] == "list" else [f"Hecho: {o['cmd']}"]
            self.di("> " + o["cmd"], "cmd"); [self.di("[14:02:00 INFO]: " + x) for x in out]
        self.pub({"op": "ok", "r": o["n"], "ok": True, "out": out}); self.estado()
    def listo(self): self.st = "on"; self.di('[14:01:30 INFO]: Done (30.1s)! For help, type "help"'); self.estado()
    def estado(self):
        on = self.st == "on"
        self.pub({"op": "est", "st": self.st, "stage": "Abriendo el mundo" if self.st == "starting" else "", "tps": 19.8 if on else None, "ram": 1450 if on else 0, "heap": 3072, "tot": 7400, "cpu": 23 if on else 0,
                  "up": 3725 if on else 0, "max": 10, "pl": [[".LaloCF", 600], ["Steve", 90]] if on else [], "bd": on, "ver": "26.3", "bat": 84, "chg": True, "tmp": "34.5 °C", "addr": "192.168.1.70", "port": 19132})
    def ciclo(self):
        while True:
            time.sleep(1)
            if not self.via: continue
            ls = [x for x in self.lineas if x[0] > self.enviado][:80]
            try:
                if ls: self.enviado = ls[-1][0]; self.pub({"op": "log", "ls": ls})
                if int(time.time()) % 5 == 0: self.estado()
            except Exception as e: print("servir:", repr(e)[:100])

def modem(ip, seg):
    """Un módem de mentiras: contesta la búsqueda y anota los puertos que le piden abrir y cerrar."""
    import http.server, re, urllib.request
    # Una dirección de verdad: Geyser no enciende con una inventada
    fuera = urllib.request.urlopen("https://api.ipify.org", timeout=15).read().decode().strip(); print("MODEM fuera", fuera, flush=True)
    T = "urn:schemas-upnp-org:service:WANIPConnection:1"; abiertos = {}
    class H(http.server.BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        def log_message(self, *a): pass
        def di(self, code, x):
            d = x.encode(); self.send_response(code); self.send_header("Content-Type", "text/xml"); self.send_header("Content-Length", str(len(d))); self.end_headers(); self.wfile.write(d)
        def do_GET(self): self.di(200, f"<?xml version='1.0'?><root><device><deviceList><device><serviceList><service>\n<serviceType>urn:otra:cosa:1</serviceType><controlURL>/no</controlURL></service><service><serviceType>{T}</serviceType><serviceId>x</serviceId><controlURL>/ctl</controlURL></service></serviceList></device></deviceList></device></root>")
        def do_POST(self):
            b = self.rfile.read(int(self.headers["Content-Length"])).decode(); a = self.headers["SOAPAction"].strip('"').split("#")[1]
            v = lambda t: (re.search(f"<{t}>(.*?)</{t}>", b) or [0, ""])[1]; r = ""
            if self.path != "/ctl": return self.di(404, "")
            # Como muchos módems reales: no acepta renta por tiempo, solo "para siempre"
            if a == "AddPortMapping" and v("NewLeaseDuration") != "0": print("MODEM rechaza la renta por una hora", flush=True); return self.di(500, "<s:Envelope><errorCode>725</errorCode><errorDescription>OnlyPermanentLeasesSupported</errorDescription></s:Envelope>")
            if a == "AddPortMapping": abiertos[v("NewExternalPort"), v("NewProtocol")] = v("NewInternalClient"); print("MODEM abre", v("NewProtocol"), v("NewExternalPort"), "hacia", v("NewInternalClient"), flush=True)
            if a == "DeletePortMapping": abiertos.pop((v("NewExternalPort"), v("NewProtocol")), None); print("MODEM cierra", v("NewProtocol"), v("NewExternalPort"), flush=True)
            if a == "GetExternalIPAddress": r = f"<NewExternalIPAddress>{fuera}</NewExternalIPAddress>"
            self.di(200, f"<s:Envelope><s:Body><u:{a}Response>{r}</u:{a}Response></s:Body></s:Envelope>")
    w = http.server.ThreadingHTTPServer(("0.0.0.0", 0), H); threading.Thread(target=w.serve_forever, daemon=True).start()
    u = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); u.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); u.bind(("0.0.0.0", 1900)); u.settimeout(1); print("MODEM listo", flush=True); end = time.time() + seg
    while time.time() < end:
        try: d, q = u.recvfrom(2048)
        except socket.timeout: continue
        if b"M-SEARCH" in d: u.sendto(f"HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=120\r\nST: upnp:rootdevice\r\nLOCATION: http://{ip}:{w.server_port}/d.xml\r\n\r\n".encode(), q)

if __name__ == "__main__":
    if sys.argv[1] == "relevos":
        for r in RELEVOS:
            q, t = queue.Queue(), "cubehost/1/" + os.urandom(16).hex()
            try:
                t0 = time.time(); a = Mqtt(r, [t], lambda m, x, d: q.put(d)); t1 = time.time(); b = Mqtt(r, [], None) if False else a; ms = []
                for i in range(12): z = time.time(); d = os.urandom(20000); b.publica(t, d); assert q.get(timeout=8) == d; ms.append(int((time.time() - z) * 1000))
                print(f"OK {r} conecta en {int((t1-t0)*1000)} ms, ida y vuelta {sorted(ms)[6]} ms", flush=True)
            except Exception as e: print("FALLA", r, repr(e)[:200], flush=True)
    elif sys.argv[1] == "probar":
        ok = lambda b, t: print("OK   " if b else "FALLA", t, flush=True)
        def espera(st, seg):
            end = time.time() + seg
            while time.time() < end and c.est.get("st") not in st: time.sleep(0.5)
            return c.est.get("st") in st
        c = Control(sys.argv[2], "Aparato de prueba"); ok(c.hola.is_set(), f"el control a distancia encuentra al servidor {c.quien}")
        espera(("on", "off", "failed", "starting"), 15); print("estado", c.est, flush=True)
        if c.est.get("st") != "on": r = c.pide("enc"); ok(r and r.get("ok"), f"acepta la orden de encender {r}")
        t = time.time(); ok(espera(("on",), 900), f"se encendió a distancia ({int(time.time() - t)} s)"); time.sleep(3)
        r = c.pide("cmd", cmd="list"); ok(r and any("players online" in x for x in r.get("out", [])), f"contesta comandos {r}"); ok(r and not any("System chat" in x for x in r.get("out", [])), "los mensajes salen limpios")
        r = c.pide("cmd", cmd="gamerule keep_inventory", e=False); ok(r and any("rule" in x.lower() for x in r.get("out", [])), f"contesta reglas {r}")
        r = c.pide("listas"); ok(r and "visits" in r.get("data", {}) and r["data"]["wl"] is False, f"manda las listas y pueden entrar todos {str(r)[:200]}")
        time.sleep(3); ok(any("Done (" in x for x in c.lineas), f"llegó la consola ({len(c.lineas)} líneas)"); print("estado", c.est)
        n = c.n; v = len(c.lineas); c.pub({"op": "cmd", "cmd": "say repetido", "c": c.c, "s": c.s, "n": n, "l": c.last}); time.sleep(3); ok(not any("repetido" in x for x in c.lineas[v:]), "una orden copiada no se repite")
        r = c.pide("copia", t=120); ok(r and r.get("ok"), f"hace un respaldo {r}")
        r = c.pide("apa"); ok(r and r.get("ok"), f"acepta la orden de apagar {r}"); ok(espera(("off",), 120), "se apagó a distancia")
    elif sys.argv[1] == "modem": modem(sys.argv[2], float(sys.argv[3]))
    elif sys.argv[1] == "servir":
        s = Servidor(); print("ENLACE", s.enlace, flush=True); time.sleep(float(sys.argv[2])); print("ORDENES", s.ordenes)
    else:
        c = Control(sys.argv[2]); print("HOLA", c.quien, flush=True)
        for o in sys.argv[3:]: print(o, c.pide(*((o,) if o in ("enc", "apa", "rei") else ("cmd",)), **({} if o in ("enc", "apa", "rei") else {"cmd": o})), flush=True)
        time.sleep(6); print("ESTADO", c.est); print("\n".join(c.lineas[-15:]))
